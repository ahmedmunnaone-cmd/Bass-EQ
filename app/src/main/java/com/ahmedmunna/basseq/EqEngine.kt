package com.ahmedmunna.basseq

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

data class AppEntry(val pkg: String, val label: String, val active: Boolean, val allowed: Boolean)

/**
 * Keeps one [EffectChain] per audio session that should be equalized.
 * Sessions come from (a) player broadcasts and (b) the session scanner (global mode).
 * [reconcile] makes the live chains match: allowed apps get effects, switched-off apps don't.
 */
object EqEngine {
    private const val MAX_SESSIONS = 24
    private const val DISCOVERED_TTL_MS = 90_000L
    private const val RETRY_MS = 10_000L

    private class Info(var pkg: String?, var fromBroadcast: Boolean, var lastSeen: Long) {
        var retryAt: Long = 0L
    }

    private val lock = Any()
    private val chains = LinkedHashMap<Int, EffectChain>()
    private val announced = LinkedHashMap<Int, Info>()
    private val labelCache = HashMap<String, String>()
    private var appCtx: Context? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var started = false

    val sessionCount = MutableStateFlow(0)
    val globalActive = MutableStateFlow(false)
    val virtualizerOk = MutableStateFlow<Boolean?>(null)
    val scannedCount = MutableStateFlow(0)
    val apps = MutableStateFlow<List<AppEntry>>(emptyList())

    fun start(context: Context) {
        synchronized(lock) {
            if (started) return
            started = true
            appCtx = context.applicationContext
        }
        EqRepository.init(context.applicationContext)
        synchronized(lock) { publish() }
        scope.launch {
            EqRepository.settings.collect { s ->
                synchronized(lock) { chains.values.forEach { it.apply(s) } }
            }
        }
        scope.launch {
            combine(EqRepository.allApps, EqRepository.rules, EqRepository.seenApps) { _, _, _ -> }
                .collect { synchronized(lock) { reconcile() } }
        }
    }

    /** A player announced its session by broadcast. */
    fun openSession(context: Context, sessionId: Int, pkg: String?) {
        start(context)
        if (sessionId <= 0 || pkg == context.packageName) return
        synchronized(lock) {
            val now = System.currentTimeMillis()
            val info = announced.getOrPut(sessionId) { Info(pkg, true, now) }
            info.fromBroadcast = true
            if (pkg != null) info.pkg = pkg
            info.lastSeen = now
            if (pkg != null) EqRepository.addSeen(pkg)
            reconcile()
        }
    }

    fun closeSession(sessionId: Int) {
        synchronized(lock) {
            announced.remove(sessionId)
            chains.remove(sessionId)?.release()
            publish()
        }
    }

    /** Result of a session scan (global mode). */
    fun onScan(found: List<SessionScanner.Found>) {
        synchronized(lock) {
            val now = System.currentTimeMillis()
            for (f in found) {
                val info = announced.getOrPut(f.sessionId) { Info(f.pkg, false, now) }
                info.lastSeen = now
                if (info.pkg == null && f.pkg != null) info.pkg = f.pkg
                f.pkg?.let { EqRepository.addSeen(it) }
            }
            // Forget scanner-only sessions that have not been seen for a while.
            val iter = announced.entries.iterator()
            while (iter.hasNext()) {
                val e = iter.next()
                if (!e.value.fromBroadcast && now - e.value.lastSeen > DISCOVERED_TTL_MS) {
                    chains.remove(e.key)?.release()
                    iter.remove()
                }
            }
            scannedCount.value = found.size
            reconcile()
        }
    }

    /** Recreates effects that were lost (another app took control, or a session was reset). */
    fun watchdog() {
        synchronized(lock) {
            var changed = false
            val iter = chains.entries.iterator()
            while (iter.hasNext()) {
                val e = iter.next()
                if (!e.value.healthy()) {
                    e.value.release()
                    iter.remove()
                    announced[e.key]?.retryAt = 0L
                    changed = true
                }
            }
            if (changed) reconcile()
        }
    }

    /** Session 0 = global output mix. Works on some devices/Android versions only. */
    fun enableGlobal(context: Context) {
        start(context)
        synchronized(lock) {
            if (chains.containsKey(0)) return
            val chain = EffectChain(0)
            if (!chain.isAlive) {
                chain.release()
                return
            }
            chain.apply(EqRepository.settings.value)
            chains[0] = chain
            publish()
        }
    }

    fun releaseAll() {
        synchronized(lock) {
            chains.values.forEach { it.release() }
            chains.clear()
            publish()
        }
    }

    // ---- must be called with [lock] held ----

    private fun reconcile() {
        val settings = EqRepository.settings.value
        val now = System.currentTimeMillis()

        val iter = chains.entries.iterator()
        while (iter.hasNext()) {
            val e = iter.next()
            if (e.key == 0) continue
            val info = announced[e.key]
            if (info == null || !EqRepository.isAllowed(info.pkg)) {
                e.value.release()
                iter.remove()
            }
        }

        for ((id, info) in announced) {
            if (chains.containsKey(id) || !EqRepository.isAllowed(info.pkg)) continue
            if (now < info.retryAt) continue
            val chain = EffectChain(id)
            if (!chain.isAlive) {
                chain.release()
                info.retryAt = now + RETRY_MS
                continue
            }
            chain.apply(settings)
            chains[id] = chain
        }

        while (chains.size > MAX_SESSIONS) {
            val oldest = chains.keys.firstOrNull { it != 0 } ?: break
            chains.remove(oldest)?.release()
            announced.remove(oldest)
        }
        publish()
    }

    private fun labelOf(pkg: String): String = labelCache.getOrPut(pkg) {
        try {
            val pm = appCtx!!.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        } catch (t: Throwable) {
            pkg
        }
    }

    private fun publish() {
        sessionCount.value = chains.keys.count { it != 0 }
        globalActive.value = chains.containsKey(0)
        virtualizerOk.value = if (chains.isEmpty()) null else chains.values.any { it.vzSupported }

        val activePkgs = HashSet<String>()
        for ((id, info) in announced) {
            if (chains.containsKey(id)) info.pkg?.let { activePkgs += it }
        }
        val all = LinkedHashSet<String>()
        all += EqRepository.seenApps.value
        all += EqRepository.rules.value.keys
        announced.values.mapNotNullTo(all) { it.pkg }

        apps.value = all
            .filter { it != appCtx?.packageName }
            .map { AppEntry(it, labelOf(it), it in activePkgs, EqRepository.isAllowed(it)) }
            .sortedWith(compareByDescending<AppEntry> { it.active }.thenBy { it.label.lowercase() })
    }
}
