package com.example.kameratv

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** DVR = kayıt cihazının bir kanalı, OKAM = Wi-Fi kamera, CUSTOM = elle girilen RTSP adresi */
enum class Kind { DVR, OKAM, CUSTOM }

data class Camera(
    val id: Long,
    val name: String,
    val kind: Kind,
    val channel: Int = 1,
    val mainUrl: String = "",
    val subUrl: String = ""
)

/** Şifreler yalnızca TV'de, uygulamanın kendi deposunda tutulur; koda yazılmaz. */
data class Settings(
    val dvrIp: String = "192.168.1.35",
    val dvrPort: Int = 554,
    val dvrUser: String = "",
    val dvrPass: String = "",
    val dvrChannels: Int = 4,
    val okamEnabled: Boolean = true,
    val okamIp: String = "192.168.1.34",
    val okamUser: String = "admin",
    val okamPass: String = ""
)

object CameraStore {
    private const val PREFS = "kameratv2"
    private const val KEY_LIST = "list"
    private const val KEY_SETTINGS = "settings"
    private const val OKAM_ID = 100L

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun hasSettings(ctx: Context) = prefs(ctx).contains(KEY_SETTINGS)

    fun loadSettings(ctx: Context): Settings {
        val raw = prefs(ctx).getString(KEY_SETTINGS, null) ?: return Settings()
        return runCatching {
            val o = JSONObject(raw)
            val d = Settings()
            Settings(
                dvrIp = o.optString("dvrIp", d.dvrIp),
                dvrPort = o.optInt("dvrPort", d.dvrPort),
                dvrUser = o.optString("dvrUser", d.dvrUser),
                dvrPass = o.optString("dvrPass", d.dvrPass),
                dvrChannels = o.optInt("dvrChannels", d.dvrChannels),
                okamEnabled = o.optBoolean("okamEnabled", d.okamEnabled),
                okamIp = o.optString("okamIp", d.okamIp),
                okamUser = o.optString("okamUser", d.okamUser),
                okamPass = o.optString("okamPass", d.okamPass)
            )
        }.getOrElse { Settings() }
    }

    fun saveSettings(ctx: Context, s: Settings) {
        val o = JSONObject()
            .put("dvrIp", s.dvrIp).put("dvrPort", s.dvrPort)
            .put("dvrUser", s.dvrUser).put("dvrPass", s.dvrPass)
            .put("dvrChannels", s.dvrChannels)
            .put("okamEnabled", s.okamEnabled)
            .put("okamIp", s.okamIp).put("okamUser", s.okamUser).put("okamPass", s.okamPass)
        prefs(ctx).edit().putString(KEY_SETTINGS, o.toString()).apply()
    }

    fun load(ctx: Context, s: Settings): List<Camera> {
        val raw = prefs(ctx).getString(KEY_LIST, null) ?: return sync(emptyList(), s)
        val list = runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                Camera(
                    id = o.getLong("id"),
                    name = o.getString("name"),
                    kind = runCatching { Kind.valueOf(o.getString("kind")) }.getOrDefault(Kind.CUSTOM),
                    channel = o.optInt("channel", 1),
                    mainUrl = o.optString("main", ""),
                    subUrl = o.optString("sub", "")
                )
            }
        }.getOrElse { emptyList() }
        return sync(list, s)
    }

    fun save(ctx: Context, list: List<Camera>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(
                JSONObject().put("id", it.id).put("name", it.name).put("kind", it.kind.name)
                    .put("channel", it.channel).put("main", it.mainUrl).put("sub", it.subUrl)
            )
        }
        prefs(ctx).edit().putString(KEY_LIST, arr.toString()).apply()
    }

    /** DVR kanal sayısına ve Okam açık/kapalı ayarına göre listeyi tamamlar; verilen adları korur. */
    fun sync(list: List<Camera>, s: Settings): List<Camera> {
        val n = s.dvrChannels.coerceIn(0, 32)
        val dvr = (1..n).map { ch ->
            list.find { it.kind == Kind.DVR && it.channel == ch }
                ?: Camera(ch.toLong(), "Kamera $ch", Kind.DVR, channel = ch)
        }
        val okam = if (s.okamEnabled) {
            listOf(list.find { it.kind == Kind.OKAM } ?: Camera(OKAM_ID, "Okam", Kind.OKAM))
        } else emptyList()
        val custom = list.filter { it.kind == Kind.CUSTOM }
        return dvr + okam + custom
    }

    // Her kamera için çalışan adres sırası hatırlanır; bir sonraki açılışta doğrudan o denenir.
    fun workingIndex(ctx: Context, camId: Long): Int = prefs(ctx).getInt("work_$camId", 0)
    fun setWorkingIndex(ctx: Context, camId: Long, i: Int) {
        if (workingIndex(ctx, camId) != i) prefs(ctx).edit().putInt("work_$camId", i).apply()
    }
}
