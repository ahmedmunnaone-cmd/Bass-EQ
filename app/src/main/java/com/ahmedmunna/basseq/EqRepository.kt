package com.ahmedmunna.basseq

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

object EqRepository {
    private var prefs: SharedPreferences? = null
    private val _settings = MutableStateFlow(EqSettings())
    val settings: StateFlow<EqSettings> = _settings.asStateFlow()

    /** Incremented every time the activity resumes (used to refresh system-state cards). */
    val resumeTick = MutableStateFlow(0)

    val autoStart = MutableStateFlow(true)

    /** true = every app is equalized unless switched off; false = only apps switched on. */
    val allApps = MutableStateFlow(true)

    /** Per-app switch: package -> equalize (true) / skip (false). */
    val rules = MutableStateFlow<Map<String, Boolean>>(emptyMap())

    /** Apps seen playing audio (kept so the list survives restarts). */
    val seenApps = MutableStateFlow<Set<String>>(emptySet())

    fun isAllowed(pkg: String?): Boolean =
        if (pkg == null) allApps.value else (rules.value[pkg] ?: allApps.value)

    private var inited = false

    @Synchronized
    fun init(context: Context) {
        if (inited) return
        val p = context.applicationContext.getSharedPreferences("eq", Context.MODE_PRIVATE)
        prefs = p
        _settings.value = load(p)
        autoStart.value = p.getBoolean("autoStart", true)
        allApps.value = p.getBoolean("allApps", true)
        seenApps.value = p.getStringSet("seen", emptySet())?.toSet() ?: emptySet()
        rules.value = (p.getStringSet("rules", emptySet()) ?: emptySet()).mapNotNull {
            val i = it.lastIndexOf('|')
            if (i < 0) null else it.substring(0, i) to (it.substring(i + 1) == "1")
        }.toMap()
        inited = true
    }

    private fun load(p: SharedPreferences): EqSettings {
        val saved = p.getString("bands", null)
        if (saved == null) {
            // First run: start with a bass-friendly preset.
            val pr = PRESETS[1]
            return EqSettings(
                bands = pr.bands, bass = pr.bass, clarity = pr.clarity, bassBoost = pr.bassBoost,
                low = pr.low, treble = pr.treble, vocal = pr.vocal, detail = pr.detail, surround = pr.surround,
                preset = pr.name
            )
        }
        val parsed = saved.split(",").mapNotNull { it.toFloatOrNull() }
        return EqSettings(
            enabled = p.getBoolean("enabled", true),
            preampDb = p.getFloat("preamp", 0f),
            bands = if (parsed.size == 10) parsed else List(10) { 0f },
            bass = p.getInt("bass", 0),
            clarity = p.getInt("clarity", 0),
            bassBoost = p.getInt("bassBoost", 0),
            loudnessDb = p.getFloat("loudness", 0f),
            autoHeadroom = p.getBoolean("autoHeadroom", true),
            limiter = p.getBoolean("limiter", true),
            treble = p.getInt("treble", 0),
            vocal = p.getInt("vocal", 0),
            detail = p.getInt("detail", 0),
            surround = p.getInt("surround", 0),
            low = p.getInt("low", 0),
            preset = p.getString("preset", "Custom") ?: "Custom",
        )
    }

    fun update(transform: (EqSettings) -> EqSettings) {
        _settings.update(transform)
        save(_settings.value)
    }

    private fun save(s: EqSettings) {
        prefs?.edit()
            ?.putBoolean("enabled", s.enabled)
            ?.putFloat("preamp", s.preampDb)
            ?.putString("bands", s.bands.joinToString(","))
            ?.putInt("bass", s.bass)
            ?.putInt("clarity", s.clarity)
            ?.putInt("bassBoost", s.bassBoost)
            ?.putFloat("loudness", s.loudnessDb)
            ?.putBoolean("autoHeadroom", s.autoHeadroom)
            ?.putBoolean("limiter", s.limiter)
            ?.putInt("treble", s.treble)
            ?.putInt("vocal", s.vocal)
            ?.putInt("detail", s.detail)
            ?.putInt("surround", s.surround)
            ?.putInt("low", s.low)
            ?.putString("preset", s.preset)
            ?.apply()
    }

    fun setAllApps(value: Boolean) {
        allApps.value = value
        prefs?.edit()?.putBoolean("allApps", value)?.apply()
    }

    fun setRule(pkg: String, value: Boolean) {
        rules.update { it + (pkg to value) }
        saveRules()
        addSeen(pkg)
    }

    fun forgetApp(pkg: String) {
        rules.update { it - pkg }
        seenApps.update { it - pkg }
        saveRules()
        saveSeen()
    }

    fun addSeen(pkg: String) {
        if (pkg in seenApps.value) return
        seenApps.update { it + pkg }
        saveSeen()
    }

    private fun saveRules() {
        prefs?.edit()
            ?.putStringSet("rules", rules.value.map { "${it.key}|${if (it.value) 1 else 0}" }.toSet())
            ?.apply()
    }

    private fun saveSeen() {
        prefs?.edit()?.putStringSet("seen", seenApps.value.toSet())?.apply()
    }

    fun setAutoStart(value: Boolean) {
        autoStart.value = value
        prefs?.edit()?.putBoolean("autoStart", value)?.apply()
    }
}
