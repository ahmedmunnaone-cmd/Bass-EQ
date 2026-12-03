package com.ahmedmunna.basseq

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager

/**
 * Finds the audio sessions of apps that are playing right now, even when those apps
 * never announce their session (no broadcast). Two methods:
 *  1. `dumpsys audio` — needs the DUMP permission, granted once through adb (full global mode).
 *  2. Reflection on active playback configurations — works only on some Android versions.
 */
object SessionScanner {
    data class Found(val sessionId: Int, val pkg: String?)

    private val RE_STATE = Regex("state:(\\w+)")
    private val RE_SESSION = Regex("sessionId:(\\d+)")
    private val RE_UID = Regex("u/pid:(\\d+)/")

    fun hasDump(ctx: Context): Boolean =
        ctx.checkSelfPermission(Manifest.permission.DUMP) == PackageManager.PERMISSION_GRANTED

    fun scan(ctx: Context): List<Found> {
        val found = LinkedHashMap<Int, Found>()
        val pm = ctx.packageManager
        val myUid = android.os.Process.myUid()

        if (hasDump(ctx)) {
            try {
                val proc = ProcessBuilder("dumpsys", "audio").redirectErrorStream(true).start()
                proc.inputStream.bufferedReader().useLines { lines ->
                    for (line in lines) {
                        if (!line.contains("AudioPlaybackConfiguration")) continue
                        val state = RE_STATE.find(line)?.groupValues?.get(1)
                        if (state != null && state != "started") continue
                        val sid = RE_SESSION.find(line)?.groupValues?.get(1)?.toIntOrNull() ?: continue
                        if (sid <= 0) continue
                        val uid = RE_UID.find(line)?.groupValues?.get(1)?.toIntOrNull()
                        if (uid == myUid) continue
                        found[sid] = Found(sid, uid?.let { pkgForUid(pm, it) })
                    }
                }
                proc.destroy()
            } catch (t: Throwable) {
            }
        }

        try {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            for (c in am.activePlaybackConfigurations) {
                val sid = intCall(c, "getSessionId") ?: intCall(c, "getClientAudioSessionId") ?: continue
                if (sid <= 0 || found.containsKey(sid)) continue
                val uid = intCall(c, "getClientUid")
                if (uid == myUid) continue
                found[sid] = Found(sid, uid?.let { pkgForUid(pm, it) })
            }
        } catch (t: Throwable) {
        }

        return found.values.toList()
    }

    private fun pkgForUid(pm: PackageManager, uid: Int): String? =
        try { pm.getPackagesForUid(uid)?.firstOrNull() } catch (t: Throwable) { null }

    private fun intCall(o: Any, name: String): Int? =
        try { o.javaClass.getMethod(name).invoke(o) as? Int } catch (t: Throwable) { null }
}
