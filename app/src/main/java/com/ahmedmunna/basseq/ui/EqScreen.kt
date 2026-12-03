package com.ahmedmunna.basseq.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ahmedmunna.basseq.BAND_FREQS
import com.ahmedmunna.basseq.BAND_LABELS
import com.ahmedmunna.basseq.EqEngine
import com.ahmedmunna.basseq.EqRepository
import com.ahmedmunna.basseq.EqService
import com.ahmedmunna.basseq.EqSettings
import com.ahmedmunna.basseq.PRESETS
import com.ahmedmunna.basseq.SessionScanner
import java.util.Locale
import kotlin.math.ln
import kotlin.math.pow

private const val GRANT_CMD = "adb shell pm grant com.ahmedmunna.basseq android.permission.DUMP"

private fun fmtDb(v: Float): String =
    if (v == 0f) "0" else String.format(Locale.US, "%+.1f", v)

@Composable
fun EqScreen() {
    val ctx = LocalContext.current
    val s by EqRepository.settings.collectAsState()
    val sessionCount by EqEngine.sessionCount.collectAsState()
    val globalActive by EqEngine.globalActive.collectAsState()
    val running by EqService.running.collectAsState()
    val autoStart by EqRepository.autoStart.collectAsState()
    val tick by EqRepository.resumeTick.collectAsState()

    val batteryOk = remember(tick) {
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
        pm.isIgnoringBatteryOptimizations(ctx.packageName)
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Bg)
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // ---------- Header ----------
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "BASS EQ", color = Color.White, fontSize = 22.sp,
                    fontWeight = FontWeight.Bold, letterSpacing = 3.sp
                )
                val status = when {
                    !s.enabled -> "Bypassed"
                    else -> "Active · $sessionCount app session(s)" + if (globalActive) " · global" else ""
                }
                Text(status, color = TextDim, fontSize = 12.sp)
            }
            Switch(
                checked = s.enabled,
                onCheckedChange = { v -> EqRepository.update { it.copy(enabled = v) } },
                colors = accentSwitchColors()
            )
        }

        // ---------- Presets ----------
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(PRESETS) { p ->
                PresetChip(p.name, selected = s.preset == p.name) {
                    EqRepository.update {
                        it.copy(
                            bands = p.bands, bass = p.bass, clarity = p.clarity,
                            bassBoost = p.bassBoost, low = p.low, treble = p.treble,
                            vocal = p.vocal, detail = p.detail, surround = p.surround,
                            preampDb = 0f, preset = p.name
                        )
                    }
                }
            }
        }

        // ---------- Curve ----------
        Panel {
            EqCurve(s)
        }

        // ---------- Faders ----------
        Panel {
            SectionLabel("EQUALIZER")
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                FaderColumn(
                    top = fmtDb(s.preampDb), bottom = "PRE",
                    value = s.preampDb, min = -12f, max = 18f, highlight = true
                ) { v -> EqRepository.update { it.copy(preampDb = v, preset = "Custom") } }

                for (i in 0 until 10) {
                    FaderColumn(
                        top = fmtDb(s.bands[i]), bottom = BAND_LABELS[i],
                        value = s.bands[i], min = -15f, max = 15f
                    ) { v ->
                        EqRepository.update { st ->
                            st.copy(
                                bands = st.bands.toMutableList().also { l -> l[i] = v },
                                preset = "Custom"
                            )
                        }
                    }
                }
            }
        }

        // ---------- Bass ----------
        Panel {
            SectionLabel("BASS")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Knob("BASS", s.bass.toFloat(), 0f, 100f, "${s.bass}%") { v ->
                    EqRepository.update { it.copy(bass = v.toInt(), preset = "Custom") }
                }
                Knob("SUB BOOST", s.bassBoost.toFloat(), 0f, 100f, "${s.bassBoost}%") { v ->
                    EqRepository.update { it.copy(bassBoost = v.toInt(), preset = "Custom") }
                }
                Knob("CLARITY", s.clarity.toFloat(), 0f, 100f, "${s.clarity}%") { v ->
                    EqRepository.update { it.copy(clarity = v.toInt(), preset = "Custom") }
                }
                Knob("LOUDNESS", s.loudnessDb, 0f, 12f, String.format(Locale.US, "+%.1f dB", s.loudnessDb)) { v ->
                    EqRepository.update { it.copy(loudnessDb = (kotlin.math.round(v * 2f) / 2f), preset = "Custom") }
                }
            }
            Spacer(Modifier.height(10.dp))
            LabeledSlider(
                title = "LOW 10–100 Hz",
                valueText = String.format(Locale.US, "%+.1f dB", s.low * 0.12f),
                value = s.low.toFloat(),
                range = -100f..100f
            ) { v -> EqRepository.update { it.copy(low = v.toInt(), preset = "Custom") } }
            Text(
                "LOW is a dedicated deep-bass slider for 10–100 Hz (up to ±12 dB, on top of BASS). BASS lifts 20–250 Hz by up to +18 dB. CLARITY trims the muddy 250–500 Hz. Keep Auto headroom on when using high bass.",
                color = TextDim, fontSize = 11.sp
            )
        }

        // ---------- Tone & instruments ----------
        Panel {
            SectionLabel("TONE & INSTRUMENTS")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Knob("TREBLE", s.treble.toFloat(), -100f, 100f, String.format(Locale.US, "%+d", s.treble), bipolar = true) { v ->
                    EqRepository.update { it.copy(treble = v.toInt(), preset = "Custom") }
                }
                Knob("VOCAL", s.vocal.toFloat(), -100f, 100f, String.format(Locale.US, "%+d", s.vocal), bipolar = true) { v ->
                    EqRepository.update { it.copy(vocal = v.toInt(), preset = "Custom") }
                }
                Knob("DETAIL", s.detail.toFloat(), 0f, 100f, "${s.detail}%") { v ->
                    EqRepository.update { it.copy(detail = v.toInt(), preset = "Custom") }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "TREBLE shapes 2–16 kHz (cymbals, air). VOCAL lifts or lowers voices (0.5–4 kHz). DETAIL sharpens guitars, piano, strings and hi-hats.",
                color = TextDim, fontSize = 11.sp
            )
        }

        // ---------- Sound stage ----------
        SoundStagePanel(s)

        // ---------- Protection ----------
        Panel {
            SectionLabel("PROTECTION")
            ToggleRow(
                "Auto headroom",
                "Lowers the input level automatically when you boost, so bass stays clean (no clipping).",
                s.autoHeadroom
            ) { v -> EqRepository.update { it.copy(autoHeadroom = v) } }
            ToggleRow(
                "Limiter",
                "Soft limiter at the output (Android 9+).",
                s.limiter
            ) { v -> EqRepository.update { it.copy(limiter = v) } }
        }

        // ---------- Apps ----------
        AppsPanel()

        // ---------- Global mode ----------
        GlobalModePanel(tick)

        // ---------- Output / Bluetooth ----------
        OutputPanel()

        // ---------- Background ----------
        Panel {
            SectionLabel("BACKGROUND")
            Text(
                if (running) "Service is running." else "Service is stopped — effects are off.",
                color = Color.White, fontSize = 14.sp
            )
            Spacer(Modifier.height(8.dp))
            ToggleRow("Start on boot", "Start the equalizer automatically after reboot.", autoStart) {
                EqRepository.setAutoStart(it)
            }
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (running) {
                    OutlinedButton(onClick = { EqService.stop(ctx) }) { Text("Stop service", color = Color.White) }
                } else {
                    Button(
                        onClick = { EqService.start(ctx) },
                        colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.Black)
                    ) { Text("Start service") }
                }
                if (!batteryOk) {
                    Button(
                        onClick = {
                            runCatching {
                                ctx.startActivity(
                                    Intent(
                                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                        Uri.parse("package:${ctx.packageName}")
                                    )
                                )
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.Black)
                    ) { Text("Disable battery limit") }
                }
            }
            Spacer(Modifier.height(6.dp))
            if (batteryOk) {
                Text("Battery optimization: unrestricted ✓", color = TextDim, fontSize = 11.sp)
            } else {
                Text(
                    "Tip: allow “Unrestricted” battery use so the system never kills the equalizer. On Xiaomi/Oppo/Vivo/Samsung also enable Autostart / “Never sleeping apps”.",
                    color = TextDim, fontSize = 11.sp
                )
            }
        }

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun LabeledSlider(
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(valueText, color = Accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
    Slider(
        value = value,
        onValueChange = onChange,
        valueRange = range,
        colors = SliderDefaults.colors(
            thumbColor = Accent,
            activeTrackColor = Accent,
            inactiveTrackColor = Surface2
        )
    )
}

@Composable
private fun SoundStagePanel(s: EqSettings) {
    val vzOk by EqEngine.virtualizerOk.collectAsState()
    Panel {
        SectionLabel("SOUND STAGE")
        LabeledSlider(
            title = "STAGE WIDTH",
            valueText = "${s.surround}%",
            value = s.surround.toFloat(),
            range = 0f..100f
        ) { v -> EqRepository.update { it.copy(surround = v.toInt(), preset = "Custom") } }
        val note = when (vzOk) {
            null -> "Start playing music to check whether this device supports stereo widening."
            true -> "Stereo widening (Virtualizer) is available on this device."
            false -> "This device/player does not support stereo widening, so this slider will have no effect here."
        }
        Text(note, color = TextDim, fontSize = 11.sp)
    }
}

@Composable
private fun AppsPanel() {
    val apps by EqEngine.apps.collectAsState()
    val allApps by EqRepository.allApps.collectAsState()
    var showAdd by remember { mutableStateOf(false) }

    Panel {
        SectionLabel("ACTIVE APPS")
        ToggleRow(
            "Equalize all apps",
            if (allApps) "Every app that plays audio is equalized. Switch a single app off below."
            else "Only the apps switched on below are equalized.",
            allApps
        ) { EqRepository.setAllApps(it) }

        Spacer(Modifier.height(6.dp))
        if (apps.isEmpty()) {
            Text("No apps detected yet. Play music in any app.", color = TextDim, fontSize = 12.sp)
        }
        apps.forEach { a ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(a.label, color = Color.White, fontSize = 14.sp, maxLines = 1)
                    val st = when {
                        !a.allowed -> "Off"
                        a.active -> "Equalizing now"
                        else -> "Idle"
                    }
                    Text(
                        st,
                        color = if (a.active && a.allowed) Accent else TextDim,
                        fontSize = 11.sp
                    )
                }
                if (!a.active) {
                    TextButton(onClick = { EqRepository.forgetApp(a.pkg) }) {
                        Text("✕", color = TextDim)
                    }
                }
                Switch(
                    checked = a.allowed,
                    onCheckedChange = { EqRepository.setRule(a.pkg, it) },
                    colors = accentSwitchColors()
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        OutlinedButton(onClick = { showAdd = true }) { Text("+ Add app", color = Color.White) }
    }

    if (showAdd) AddAppDialog { showAdd = false }
}

@Composable
private fun AddAppDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val list = remember {
        val pm = ctx.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        pm.queryIntentActivities(intent, 0)
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .filter { it.first != ctx.packageName }
            .distinctBy { it.first }
            .sortedBy { it.second.lowercase() }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface1,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close", color = Accent) } },
        title = { Text("Add app", color = Color.White) },
        text = {
            LazyColumn(Modifier.height(360.dp)) {
                items(list) { (pkg, label) ->
                    Text(
                        label,
                        color = Color.White,
                        fontSize = 15.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                EqRepository.setRule(pkg, true)
                                onDismiss()
                            }
                            .padding(vertical = 10.dp)
                    )
                }
            }
        }
    )
}

@Composable
private fun GlobalModePanel(tick: Int) {
    val ctx = LocalContext.current
    val dump = remember(tick) { SessionScanner.hasDump(ctx) }
    val scanned by EqEngine.scannedCount.collectAsState()

    Panel {
        SectionLabel("GLOBAL MODE")
        if (dump) {
            Text(
                "Full global mode is ON — the audio session of any app that plays sound is found automatically and kept equalized.",
                color = Color.White, fontSize = 14.sp
            )
            Spacer(Modifier.height(4.dp))
            Text("Detected right now: $scanned session(s)", color = TextDim, fontSize = 11.sp)
        } else {
            Text(
                "Basic mode — only apps that announce their audio session are equalized. For every app, turn on full global mode (one-time setup):",
                color = Color.White, fontSize = 14.sp
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "1. Settings → Developer options → enable USB debugging (or Wireless debugging).\n" +
                    "2. From a PC (or Shizuku / LADB on the phone) run this command:",
                color = TextDim, fontSize = 11.sp
            )
            Spacer(Modifier.height(6.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Surface2)
                    .padding(10.dp)
            ) {
                Text(GRANT_CMD, color = Accent, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            }
            Spacer(Modifier.height(6.dp))
            Text("3. Force-stop and reopen Bass EQ. The permission stays after that.", color = TextDim, fontSize = 11.sp)
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("command", GRANT_CMD))
            }) { Text("Copy command", color = Color.White, fontSize = 12.sp) }
        }
    }
}

@Composable
private fun FaderColumn(
    top: String,
    bottom: String,
    value: Float,
    min: Float,
    max: Float,
    highlight: Boolean = false,
    onChange: (Float) -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(top, color = if (highlight) Accent else Color.White, fontSize = 9.sp, maxLines = 1)
        VerticalSlider(value, min, max, onChange, Modifier.height(190.dp))
        Text(
            bottom, color = if (highlight) Accent else TextDim,
            fontSize = 10.sp, fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun EqCurve(s: EqSettings) {
    val eff = s.effectiveBands()
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(110.dp)
    ) {
        val w = size.width
        val h = size.height
        val mid = h / 2f
        val amp = mid - 6.dp.toPx()
        fun yOf(db: Float) = mid - db / 30f * amp
        fun xOf(hz: Float) = ln(hz / 20f) / ln(1000f) * w

        val grid = Color(0xFF2A2C33)
        drawLine(Color(0xFF3A3D46), Offset(0f, mid), Offset(w, mid), 1.dp.toPx())
        BAND_FREQS.forEach { f ->
            val x = xOf(f)
            drawLine(grid, Offset(x, 0f), Offset(x, h), 1f)
        }

        val line = Path()
        val fill = Path()
        val n = 160
        fill.moveTo(0f, mid)
        for (i in 0..n) {
            val t = i / n.toFloat()
            val hz = 20f * 1000f.pow(t)
            val x = t * w
            val y = yOf(s.responseDb(hz, eff))
            if (i == 0) line.moveTo(x, y) else line.lineTo(x, y)
            fill.lineTo(x, y)
        }
        fill.lineTo(w, mid)
        fill.close()
        drawPath(fill, Accent.copy(alpha = 0.18f))
        drawPath(line, Accent, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

private fun readOutput(ctx: Context): Pair<String, String> {
    val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    val rate = am.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE) ?: "?"
    val bt = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull {
        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
            (Build.VERSION.SDK_INT >= 31 &&
                (it.type == AudioDeviceInfo.TYPE_BLE_HEADSET || it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER))
    }
    val name = if (bt != null) "Bluetooth · ${bt.productName}" else "Speaker / wired / none"
    return name to "System mixer: $rate Hz"
}

@Composable
private fun OutputPanel() {
    val ctx = LocalContext.current
    var info by remember { mutableStateOf(readOutput(ctx)) }

    DisposableEffect(Unit) {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val cb = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                info = readOutput(ctx)
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                info = readOutput(ctx)
            }
        }
        am.registerAudioDeviceCallback(cb, null)
        onDispose { am.unregisterAudioDeviceCallback(cb) }
    }

    Panel {
        SectionLabel("OUTPUT")
        Text(info.first, color = Color.White, fontSize = 14.sp)
        Text(info.second, color = TextDim, fontSize = 11.sp)
        Spacer(Modifier.height(8.dp))
        Text(
            "Hi-Res over Bluetooth: the codec (LDAC / aptX HD / LC3) and its sample rate are chosen by Android, not by apps. " +
                "Set Developer options → Bluetooth audio codec = LDAC, sample rate = 96 kHz, bits per sample = 24 bit, LDAC quality = best quality. " +
                "The equalizer itself runs in floating point and does not reduce quality.",
            color = TextDim, fontSize = 11.sp
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
            }) { Text("Developer options", color = Color.White, fontSize = 12.sp) }
            OutlinedButton(onClick = {
                runCatching { ctx.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
            }) { Text("Bluetooth", color = Color.White, fontSize = 12.sp) }
        }
    }
}
