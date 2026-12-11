package com.example.kameratv

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket

/** Kameraların olası RTSP adresleri. Uygulama sırayla dener, çalışanı hatırlar. */
object Streams {

    private fun auth(user: String, pass: String): String =
        if (user.isBlank()) "" else Uri.encode(user) + (if (pass.isEmpty()) "" else ":" + Uri.encode(pass)) + "@"

    fun candidates(c: Camera, s: Settings, sub: Boolean): List<String> = when (c.kind) {
        Kind.DVR -> dvr(s, c.channel, sub)
        Kind.OKAM -> okam(s, sub)
        Kind.CUSTOM -> listOf(if (sub) c.subUrl.ifBlank { c.mainUrl } else c.mainUrl).filter { it.isNotBlank() }
    }

    private fun dvr(s: Settings, ch: Int, sub: Boolean): List<String> {
        val st = if (sub) 1 else 0
        val ip = s.dvrIp.trim()
        val p = s.dvrPort
        val a = auth(s.dvrUser, s.dvrPass)
        return listOf(
            // XMeye / Sofia tabanlı DVR'lar (Media Port 34567 olanlar) bu biçimi kullanır
            "rtsp://$ip:$p/user=${s.dvrUser}&password=${s.dvrPass}&channel=$ch&stream=$st.sdp?real_stream",
            "rtsp://$ip:$p/user=${s.dvrUser}&password=${s.dvrPass}&channel=$ch&stream=$st.sdp",
            "rtsp://$a$ip:$p/cam/realmonitor?channel=$ch&subtype=$st",
            "rtsp://$a$ip:$p/Streaming/Channels/$ch${if (sub) "02" else "01"}",
            "rtsp://$a$ip:$p/ch${ch}_$st.264"
        )
    }

    private fun okam(s: Settings, sub: Boolean): List<String> {
        val st = if (sub) 1 else 0
        val ip = s.okamIp.trim()
        val a = auth(s.okamUser, s.okamPass)
        return listOf(
            "rtsp://$a$ip:10554/tcp/av0_$st",
            "rtsp://$a$ip:554/tcp/av0_$st",
            "rtsp://$a$ip:554/live/ch00_$st",
            "rtsp://$a$ip:554/stream${st + 1}",
            "rtsp://$a$ip:554/${if (sub) 12 else 11}",
            "rtsp://$a$ip:554/onvif1",
            "rtsp://$ip:554/user=${s.okamUser}&password=${s.okamPass}&channel=1&stream=$st.sdp?real_stream",
            "rtsp://$a$ip:554/Streaming/Channels/10${st + 1}",
            "rtsp://$a$ip:554/cam/realmonitor?channel=1&subtype=$st",
            "rtsp://$a$ip:554/h264Preview_01_${if (sub) "sub" else "main"}",
            "rtsp://$a$ip:554/live",
            "rtsp://$a$ip:8554/live",
            "rtsp://$a$ip:554/"
        )
    }

    /** Adresten host ve port çıkarır (port yoksa RTSP varsayılanı 554). */
    fun hostPort(url: String): Pair<String, Int>? = runCatching {
        val u = Uri.parse(url)
        val h = u.host ?: return null
        h to (if (u.port > 0) u.port else 554)
    }.getOrNull()
}

object Net {
    suspend fun portOpen(host: String, port: Int, timeoutMs: Int = 1500): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            Socket().use { it.connect(InetSocketAddress(host, port), timeoutMs) }
            true
        }.getOrDefault(false)
    }

    /** TV'nin yerel ağdaki IPv4 adresi (ör. 192.168.1.20) */
    fun localIp(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { it.isSiteLocalAddress }?.hostAddress
    }.getOrNull()

    data class Found(val ip: String, val ports: List<Int>) {
        /** 34567 açıksa büyük ihtimalle XMeye tipi DVR'dır */
        val looksLikeDvr get() = 34567 in ports
    }

    /** Aynı ağdaki (x.y.z.1-254) cihazlarda kamera portlarını tarar. */
    suspend fun scan(ports: List<Int> = listOf(34567, 554, 10554, 8554)): List<Found> {
        val me = localIp() ?: return emptyList()
        val prefix = me.substringBeforeLast('.')
        val gate = Semaphore(64)
        return coroutineScope {
            (1..254).map { "$prefix.$it" }.filter { it != me }.map { ip ->
                async {
                    gate.withPermit {
                        val open = ports.filter { portOpen(ip, it, 400) }
                        if (open.isEmpty()) null else Found(ip, open)
                    }
                }
            }.awaitAll().filterNotNull()
        }
    }

    /** DVR adresi değiştiyse ağda 34567 portu açık tek cihazı bulup yeni adresi döndürür. */
    suspend fun findMovedDvr(s: Settings): String? {
        if (portOpen(s.dvrIp, s.dvrPort) || portOpen(s.dvrIp, 34567)) return null
        val dvrs = scan(listOf(34567)).map { it.ip }
        return dvrs.singleOrNull()
    }
}
