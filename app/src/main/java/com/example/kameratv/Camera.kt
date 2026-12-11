package com.example.kameratv

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class Camera(val id: Long, val name: String, val mainUrl: String, val subUrl: String)

object CameraStore {
    private const val PREFS = "cams"
    private const val KEY = "list"

    fun load(ctx: Context): List<Camera> {
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            ?: return defaults()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                Camera(o.getLong("id"), o.getString("name"), o.getString("main"), o.getString("sub"))
            }
        }.getOrElse { defaults() }
    }

    fun save(ctx: Context, list: List<Camera>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("id", it.id).put("name", it.name).put("main", it.mainUrl).put("sub", it.subUrl))
        }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }

    // İlk açılışta örnek liste. SIFRE, DVR_IP ve XX yerlerini uygulamada düzenle.
    private fun defaults(): List<Camera> {
        val dvr = (1..4).map { ch ->
            fun u(s: Int) = "rtsp://DVR_IP:554/user=admin&password=SIFRE&channel=$ch&stream=$s.sdp?real_stream"
            Camera(ch.toLong(), "DVR $ch", u(0), u(1))
        }
        fun okam(id: Long, ip: String, port: Int) = Camera(
            id, "Okam ${id - 4}",
            "rtsp://admin:SIFRE@$ip:$port/tcp/av0_0",
            "rtsp://admin:SIFRE@$ip:$port/tcp/av0_1"
        )
        return dvr + listOf(
            okam(5, "192.168.1.34", 10554),
            okam(6, "192.168.1.34", 10555),
            okam(7, "192.168.1.XX", 10554)
        )
    }
}
