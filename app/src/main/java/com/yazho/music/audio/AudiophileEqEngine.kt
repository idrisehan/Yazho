package com.yazho.music.audio

import android.content.Context
import android.content.SharedPreferences
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.util.Locale
import java.util.Random
import java.util.UUID
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

enum class EqFilterType(val apoCode: String, val label: String) {
    PEAKING("PK", "Peak"),
    LOW_SHELF("LSC", "Low Shelf"),
    HIGH_SHELF("HSC", "High Shelf")
}

data class EqBand(
    val id: String = UUID.randomUUID().toString(),
    val enabled: Boolean = true,
    val type: EqFilterType = EqFilterType.PEAKING,
    val frequencyHz: Float,
    val gainDb: Float = 0f,
    val qFactor: Float = 1.41f
)

data class EqPreset(
    val name: String,
    val preampDb: Float = 0f,
    val bands: List<EqBand>
)

data class EqProfileState(
    val enabled: Boolean = false,
    val presetName: String = "Flat",
    val preampDb: Float = 0f,
    val autoPreamp: Boolean = false,
    val limiterEnabled: Boolean = true,
    val forceMono: Boolean = false,
    val balance: Float = 0f,
    val crossfeedEnabled: Boolean = false,
    val crossfeedStrength: Float = 0.35f,
    val replayGainEnabled: Boolean = true,
    val ditherEnabled: Boolean = true,
    val btAntiClipHeadroomEnabled: Boolean = true,
    val perDeviceEnabled: Boolean = true,
    val activeDeviceRoute: String = "Phone Speaker",
    val bands: List<EqBand> = AudiophileEqEngine.defaultTenBands()
)

class AudiophileEqEngine(context: Context) {
    companion object {
        private const val PREFS_NAME = "Yazho_audiophile_eq_v1"
        private const val KEY_PER_DEVICE = "per_device_enabled"
        private const val KEY_GLOBAL_PROFILE = "profile_global"

        @androidx.annotation.OptIn(UnstableApi::class)
        private val activeProcessors = CopyOnWriteArraySet<AudiophileEqAudioProcessor>()

        @Volatile
        private var latestProfile: EqProfileState? = null

        @Volatile
        private var latestBluetoothActive: Boolean = false

        @Volatile
        private var latestBitPerfectBypass: Boolean = false

        @Volatile
        private var latestReplayGain: ReplayGainMetadata = ReplayGainMetadata()

        val TEN_BAND_FREQUENCIES = listOf(
            31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f
        )

        fun defaultTenBands(gains: List<Float> = List(10) { 0f }): List<EqBand> {
            return TEN_BAND_FREQUENCIES.mapIndexed { idx, freq ->
                EqBand(
                    id = "iso_$idx",
                    enabled = true,
                    type = when (idx) {
                        0 -> EqFilterType.LOW_SHELF
                        9 -> EqFilterType.HIGH_SHELF
                        else -> EqFilterType.PEAKING
                    },
                    frequencyHz = freq,
                    gainDb = gains.getOrElse(idx) { 0f },
                    qFactor = if (idx == 0 || idx == 9) 0.71f else 1.41f
                )
            }
        }

        val BUILTIN_PRESETS: List<EqPreset> = listOf(
            EqPreset("Flat", 0f, defaultTenBands()),
            EqPreset(
                "Harman Over-Ear",
                0f,
                listOf(
                    EqBand("h0", true, EqFilterType.LOW_SHELF, 105f, 5.5f, 0.71f),
                    EqBand("h1", true, EqFilterType.PEAKING, 220f, -1.8f, 1.0f),
                    EqBand("h2", true, EqFilterType.PEAKING, 1000f, 0.0f, 1.2f),
                    EqBand("h3", true, EqFilterType.PEAKING, 2800f, 3.2f, 1.4f),
                    EqBand("h4", true, EqFilterType.PEAKING, 5500f, -1.2f, 2.2f),
                    EqBand("h5", true, EqFilterType.HIGH_SHELF, 10000f, 2.2f, 0.71f)
                )
            ),
            EqPreset(
                "Harman IEM Target",
                0f,
                listOf(
                    EqBand("hi0", true, EqFilterType.LOW_SHELF, 100f, 6.5f, 0.71f),
                    EqBand("hi1", true, EqFilterType.PEAKING, 240f, -2.0f, 1.1f),
                    EqBand("hi2", true, EqFilterType.PEAKING, 3000f, 3.8f, 1.5f),
                    EqBand("hi3", true, EqFilterType.PEAKING, 6500f, -1.8f, 2.4f),
                    EqBand("hi4", true, EqFilterType.HIGH_SHELF, 11000f, 2.5f, 0.71f)
                )
            ),
            EqPreset(
                "Studio Reference",
                0f,
                defaultTenBands(listOf(1.2f, 1.5f, 0.6f, -0.5f, 0f, 0.5f, 1.4f, 1.8f, 1.2f, 0.8f))
            ),
            EqPreset(
                "Acoustic & Classical",
                0f,
                defaultTenBands(listOf(2.2f, 1.8f, 0.5f, -0.8f, 0f, 0.8f, 2.0f, 2.8f, 3.4f, 3.0f))
            ),
            EqPreset(
                "Deep Sub-Bass",
                0f,
                defaultTenBands(listOf(8.5f, 7.5f, 5.0f, 1.5f, -1.0f, -0.5f, 1.0f, 1.8f, 1.5f, 0.8f))
            ),
            EqPreset(
                "Vocal Clarity",
                0f,
                defaultTenBands(listOf(-2.5f, -1.5f, -0.5f, 1.2f, 3.5f, 5.0f, 4.5f, 3.0f, 1.0f, 0.5f))
            ),
            EqPreset(
                "Late Night",
                0f,
                defaultTenBands(listOf(4.5f, 4.0f, 2.0f, 0f, -1.0f, -1.0f, 0.8f, 1.8f, 3.0f, 3.5f))
            )
        )

        private val PREAMP_REGEX = Regex("^\\s*Preamp\\s*:\\s*([+-]?\\d+(?:\\.\\d+)?)\\s*(?:dB)?", RegexOption.IGNORE_CASE)
        private val APO_FILTER_REGEX = Regex(
            "^\\s*Filter\\s*\\d*\\s*:\\s*(ON|OFF)\\s+(PK|PEQ|LSC|LSQ|LS|HSC|HSQ|HS)\\s+Fc\\s+(\\d+(?:\\.\\d+)?)\\s*(?:Hz)?\\s+Gain\\s+([+-]?\\d+(?:\\.\\d+)?)\\s*(?:dB)?(?:\\s+Q\\s+(\\d+(?:\\.\\d+)?))?",
            RegexOption.IGNORE_CASE
        )

        fun computeBiquad(band: EqBand, sampleRate: Double): DoubleArray {
            if (!band.enabled || abs(band.gainDb) < 0.01f) {
                return doubleArrayOf(1.0, 0.0, 0.0, 0.0, 0.0)
            }
            val f0 = band.frequencyHz.toDouble().coerceIn(10.0, sampleRate * 0.485)
            val q = band.qFactor.toDouble().coerceIn(0.1, 20.0)
            val gain = band.gainDb.toDouble().coerceIn(-24.0, 24.0)

            val a = 10.0.pow(gain / 40.0)
            val w0 = 2.0 * PI * f0 / sampleRate
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)
            val alpha = sinW0 / (2.0 * q)

            val b0: Double; val b1: Double; val b2: Double
            val a0: Double; val a1: Double; val a2: Double

            when (band.type) {
                EqFilterType.PEAKING -> {
                    b0 = 1.0 + alpha * a; b1 = -2.0 * cosW0; b2 = 1.0 - alpha * a
                    a0 = 1.0 + alpha / a; a1 = -2.0 * cosW0; a2 = 1.0 - alpha / a
                }
                EqFilterType.LOW_SHELF -> {
                    val t = 2.0 * sqrt(a) * alpha
                    b0 = a * ((a + 1.0) - (a - 1.0) * cosW0 + t)
                    b1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cosW0)
                    b2 = a * ((a + 1.0) - (a - 1.0) * cosW0 - t)
                    a0 = (a + 1.0) + (a - 1.0) * cosW0 + t
                    a1 = -2.0 * ((a - 1.0) + (a + 1.0) * cosW0)
                    a2 = (a + 1.0) + (a - 1.0) * cosW0 - t
                }
                EqFilterType.HIGH_SHELF -> {
                    val t = 2.0 * sqrt(a) * alpha
                    b0 = a * ((a + 1.0) + (a - 1.0) * cosW0 + t)
                    b1 = -2.0 * a * ((a - 1.0) + (a + 1.0) * cosW0)
                    b2 = a * ((a + 1.0) + (a - 1.0) * cosW0 - t)
                    a0 = (a + 1.0) - (a - 1.0) * cosW0 + t
                    a1 = 2.0 * ((a - 1.0) - (a + 1.0) * cosW0)
                    a2 = (a + 1.0) - (a - 1.0) * cosW0 - t
                }
            }
            return doubleArrayOf(b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)
        }

        fun evaluateMagnitudeDb(bands: List<EqBand>, freqHz: Double, sampleRate: Double = 48_000.0): Float {
            val w = 2.0 * PI * freqHz / sampleRate
            val cos1 = cos(w); val sin1 = sin(w)
            val cos2 = cos(2.0 * w); val sin2 = sin(2.0 * w)
            var totalDb = 0.0

            for (band in bands) {
                if (!band.enabled || abs(band.gainDb) < 0.01f) continue
                val c = computeBiquad(band, sampleRate)
                val numR = c[0] + c[1] * cos1 + c[2] * cos2
                val numI = -c[1] * sin1 - c[2] * sin2
                val denR = 1.0 + c[3] * cos1 + c[4] * cos2
                val denI = -c[3] * sin1 - c[4] * sin2
                val magSq = (numR * numR + numI * numI) / (denR * denR + denI * denI).coerceAtLeast(1e-18)
                totalDb += 10.0 * log10(magSq.coerceAtLeast(1e-12))
            }
            return totalDb.toFloat()
        }

        fun computeAutoHeadroomDb(bands: List<EqBand>): Float {
            var maxPeak = 0f
            val steps = 80
            val minLog = log10(20.0)
            val maxLog = log10(20_000.0)
            for (i in 0..steps) {
                val freq = 10.0.pow(minLog + (maxLog - minLog) * (i.toDouble() / steps))
                val db = evaluateMagnitudeDb(bands, freq)
                if (db > maxPeak) maxPeak = db
            }
            return if (maxPeak > 0.1f) -maxPeak else 0f
        }

        fun effectivePreampDb(state: EqProfileState): Float {
            val headroom = if (state.autoPreamp) computeAutoHeadroomDb(state.bands) else 0f
            return (state.preampDb + headroom).coerceIn(-24f, 15f)
        }
    }

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @UnstableApi
    val audioProcessor = AudiophileEqAudioProcessor()

    private val _state = MutableStateFlow(loadProfileForRoute("Phone Speaker"))
    val state: StateFlow<EqProfileState> = _state.asStateFlow()

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, changedKey ->
        val route = _state.value.activeDeviceRoute
        val expectedKey = storageKeyFor(route, _state.value.perDeviceEnabled)
        if (changedKey == expectedKey || changedKey == KEY_GLOBAL_PROFILE || changedKey == KEY_PER_DEVICE) {
            val reloaded = loadProfileForRoute(route)
            if (reloaded != _state.value) {
                _state.value = reloaded
                pushToProcessor(reloaded)
            }
        }
    }

    init {
        activeProcessors.add(audioProcessor)
        audioProcessor.setBluetoothRouteActive(latestBluetoothActive)
        audioProcessor.setBitPerfectBypass(latestBitPerfectBypass)
        audioProcessor.updateReplayGain(latestReplayGain.gainDb, latestReplayGain.peakLinear, latestReplayGain.hasTag)

        val initial = latestProfile ?: _state.value
        _state.value = initial
        pushToProcessor(initial)
        prefs.registerOnSharedPreferenceChangeListener(prefsListener)
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    fun getSummary(): String {
        if (audioProcessor.bitPerfectBypass || activeProcessors.any { it.bitPerfectBypass }) {
            return "Bit-Perfect Bypass"
        }
        val s = _state.value
        val parts = mutableListOf<String>()
        if (s.enabled) parts.add("EQ (${s.presetName})")
        if (s.crossfeedEnabled) parts.add("Crossfeed")
        if (s.forceMono) parts.add("Mono")
        if (abs(s.balance) >= 0.03f) parts.add("Bal ${if (s.balance < 0) "L" else "R"}")
        if (s.enabled && s.limiterEnabled) parts.add("Limiter")
        val base = if (parts.isEmpty()) "Direct Bypass" else parts.joinToString(" • ")
        val isLive = audioProcessor.hasProcessedAudio || activeProcessors.any { it.hasProcessedAudio }
        return if (isLive) "$base • Live" else base
    }

    fun onOutputDeviceChanged(routeLabel: String) {
        val cleanRoute = routeLabel.ifBlank { "Phone Speaker" }
        val current = _state.value
        if (current.activeDeviceRoute.equals(cleanRoute, ignoreCase = true)) return

        if (current.perDeviceEnabled) {
            val loaded = loadProfileForRoute(cleanRoute)
            _state.value = loaded
            pushToProcessor(loaded)
        } else {
            val updated = current.copy(activeDeviceRoute = cleanRoute)
            _state.value = updated
            pushToProcessor(updated)
        }
    }

    fun setEnabled(enabled: Boolean) = updateAndPersist { copy(enabled = enabled) }
    fun setPreampDb(db: Float) = updateAndPersist { copy(preampDb = db.coerceIn(-15f, 15f), presetName = "Custom") }
    fun setAutoPreamp(enabled: Boolean) = updateAndPersist { copy(autoPreamp = enabled) }
    fun setLimiterEnabled(enabled: Boolean) = updateAndPersist { copy(limiterEnabled = enabled) }
    fun setForceMono(enabled: Boolean) = updateAndPersist { copy(forceMono = enabled) }
    fun setBalance(balance: Float) = updateAndPersist { copy(balance = balance.coerceIn(-1f, 1f)) }
    fun setCrossfeedEnabled(enabled: Boolean) = updateAndPersist { copy(crossfeedEnabled = enabled) }
    fun setCrossfeedStrength(strength: Float) = updateAndPersist { copy(crossfeedStrength = strength.coerceIn(0.1f, 0.75f)) }
    fun setReplayGainEnabled(enabled: Boolean) = updateAndPersist { copy(replayGainEnabled = enabled) }
    fun setDitherEnabled(enabled: Boolean) = updateAndPersist { copy(ditherEnabled = enabled) }
    fun setBluetoothAntiClipEnabled(enabled: Boolean) = updateAndPersist { copy(btAntiClipHeadroomEnabled = enabled) }

    @androidx.annotation.OptIn(UnstableApi::class)
    fun setBluetoothRouteActive(active: Boolean) {
        latestBluetoothActive = active
        audioProcessor.setBluetoothRouteActive(active)
        activeProcessors.forEach { it.setBluetoothRouteActive(active) }
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    fun setTrackReplayGain(metadata: ReplayGainMetadata) {
        latestReplayGain = metadata
        audioProcessor.updateReplayGain(metadata.gainDb, metadata.peakLinear, metadata.hasTag)
        activeProcessors.forEach { it.updateReplayGain(metadata.gainDb, metadata.peakLinear, metadata.hasTag) }
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    fun setBitPerfectBypass(bypass: Boolean) {
        latestBitPerfectBypass = bypass
        audioProcessor.setBitPerfectBypass(bypass)
        activeProcessors.forEach { it.setBitPerfectBypass(bypass) }
    }

    fun setPerDeviceEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_PER_DEVICE, enabled).apply()
        val route = _state.value.activeDeviceRoute
        val updated = if (enabled) {
            loadProfileForRoute(route).copy(perDeviceEnabled = true, activeDeviceRoute = route)
        } else {
            _state.value.copy(perDeviceEnabled = false)
        }
        _state.value = updated
        saveProfile(updated)
        pushToProcessor(updated)
    }

    fun applyPreset(preset: EqPreset) = updateAndPersist {
        copy(
            enabled = true,
            presetName = preset.name,
            preampDb = preset.preampDb,
            autoPreamp = false,
            bands = preset.bands.map { it.copy() }
        )
    }

    fun resetToFlat() = updateAndPersist {
        copy(presetName = "Flat", preampDb = 0f, balance = 0f, forceMono = false, crossfeedEnabled = false, bands = defaultTenBands())
    }

    fun updateBandGain(bandId: String, gainDb: Float) = updateAndPersist {
        copy(
            enabled = true,
            presetName = "Custom",
            autoPreamp = false,
            bands = bands.map { if (it.id == bandId) it.copy(gainDb = gainDb.coerceIn(-15f, 15f)) else it }
        )
    }

    fun updateBand(updatedBand: EqBand) = updateAndPersist {
        copy(enabled = true, presetName = "Custom", bands = bands.map { if (it.id == updatedBand.id) updatedBand else it })
    }

    fun addParametricBand() = updateAndPersist {
        if (bands.size >= 20) return@updateAndPersist this
        val nextBand = EqBand(
            id = UUID.randomUUID().toString(),
            enabled = true,
            type = EqFilterType.PEAKING,
            frequencyHz = 1000f,
            gainDb = 0f,
            qFactor = 1.41f
        )
        copy(enabled = true, presetName = "Custom", bands = bands + nextBand)
    }

    fun removeBand(bandId: String) = updateAndPersist {
        if (bands.size <= 1) return@updateAndPersist this
        copy(presetName = "Custom", bands = bands.filterNot { it.id == bandId })
    }

    fun switchToTenBandLayout() = updateAndPersist {
        val mapped = TEN_BAND_FREQUENCIES.mapIndexed { idx, targetFreq ->
            val currentDb = evaluateMagnitudeDb(bands, targetFreq.toDouble()).coerceIn(-15f, 15f)
            EqBand(
                id = "iso_$idx",
                enabled = true,
                type = when (idx) {
                    0 -> EqFilterType.LOW_SHELF
                    9 -> EqFilterType.HIGH_SHELF
                    else -> EqFilterType.PEAKING
                },
                frequencyHz = targetFreq,
                gainDb = (currentDb * 10f).roundToInt() / 10f,
                qFactor = if (idx == 0 || idx == 9) 0.71f else 1.41f
            )
        }
        copy(bands = mapped)
    }

    fun importFromText(rawText: String, fileName: String): Result<String> {
        val cleanName = fileName.substringAfterLast('/').substringBeforeLast('.').trim().ifBlank { "Imported EQ" }

        val graphicLine = rawText.lines().firstOrNull { it.trim().startsWith("GraphicEQ:", ignoreCase = true) }
        if (graphicLine != null) {
            val pairs = graphicLine.substringAfter(":").trim().split(";").mapNotNull { token ->
                val parts = token.trim().split(Regex("\\s+"))
                if (parts.size >= 2) {
                    val f = parts[0].toFloatOrNull(); val g = parts[1].toFloatOrNull()
                    if (f != null && g != null) f to g else null
                } else null
            }.sortedBy { it.first }

            if (pairs.isNotEmpty()) {
                val resampled = TEN_BAND_FREQUENCIES.mapIndexed { idx, targetFreq ->
                    val gain = interpolateLogFreq(pairs, targetFreq).coerceIn(-15f, 15f)
                    EqBand(
                        id = "imp_g_$idx",
                        enabled = true,
                        type = when (idx) {
                            0 -> EqFilterType.LOW_SHELF
                            9 -> EqFilterType.HIGH_SHELF
                            else -> EqFilterType.PEAKING
                        },
                        frequencyHz = targetFreq,
                        gainDb = (gain * 10f).roundToInt() / 10f,
                        qFactor = if (idx == 0 || idx == 9) 0.71f else 1.41f
                    )
                }
                updateAndPersist { copy(enabled = true, presetName = cleanName, preampDb = 0f, autoPreamp = true, bands = resampled) }
                return Result.success("Loaded GraphicEQ \"$cleanName\" (10 bands)")
            }
        }

        var parsedPreamp = 0f
        val parsedBands = ArrayList<EqBand>()
        rawText.lines().forEachIndexed { idx, line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) return@forEachIndexed
            PREAMP_REGEX.find(trimmed)?.let { m ->
                parsedPreamp = m.groupValues[1].toFloatOrNull()?.coerceIn(-15f, 15f) ?: parsedPreamp
                return@forEachIndexed
            }
            APO_FILTER_REGEX.find(trimmed)?.let { m ->
                val isOn = m.groupValues[1].equals("ON", ignoreCase = true)
                val typeCode = m.groupValues[2].uppercase(Locale.US)
                val filterType = when {
                    typeCode.startsWith("LS") -> EqFilterType.LOW_SHELF
                    typeCode.startsWith("HS") -> EqFilterType.HIGH_SHELF
                    else -> EqFilterType.PEAKING
                }
                val freq = m.groupValues[3].toFloatOrNull()?.coerceIn(20f, 20_000f) ?: return@forEachIndexed
                val gain = m.groupValues[4].toFloatOrNull()?.coerceIn(-15f, 15f) ?: return@forEachIndexed
                val q = m.groupValues[5].toFloatOrNull()?.coerceIn(0.1f, 20f)
                    ?: if (filterType == EqFilterType.PEAKING) 1.41f else 0.71f
                parsedBands.add(EqBand("apo_${idx}_${UUID.randomUUID().toString().take(4)}", isOn, filterType, freq, gain, q))
            }
        }

        if (parsedBands.isEmpty()) {
            return Result.failure(IllegalArgumentException("No valid Equalizer APO or AutoEQ filters found in file"))
        }
        val capped = parsedBands.take(20)
        updateAndPersist { copy(enabled = true, presetName = cleanName, preampDb = parsedPreamp, bands = capped) }
        return Result.success("Loaded \"$cleanName\" (${capped.size} filters)")
    }

    fun exportToApoText(): String {
        val current = _state.value
        val sb = StringBuilder()
        sb.appendLine("# Yazho Audiophile EQ Profile: ${current.presetName}")
        sb.appendLine(String.format(Locale.US, "Preamp: %.1f dB", effectivePreampDb(current)))
        current.bands.forEachIndexed { idx, band ->
            sb.appendLine(
                String.format(
                    Locale.US,
                    "Filter %d: %s %s Fc %.0f Hz Gain %.1f dB Q %.2f",
                    idx + 1, if (band.enabled) "ON" else "OFF", band.type.apoCode,
                    band.frequencyHz, band.gainDb, band.qFactor
                )
            )
        }
        return sb.toString()
    }

    private fun interpolateLogFreq(points: List<Pair<Float, Float>>, targetFreq: Float): Float {
        if (targetFreq <= points.first().first) return points.first().second
        if (targetFreq >= points.last().first) return points.last().second
        for (i in 0 until points.lastIndex) {
            val (f1, g1) = points[i]
            val (f2, g2) = points[i + 1]
            if (targetFreq in f1..f2) {
                val t = (log10(targetFreq.toDouble()) - log10(f1.toDouble())) /
                        (log10(f2.toDouble()) - log10(f1.toDouble())).coerceAtLeast(1e-6)
                return (g1 + (g2 - g1) * t.toFloat())
            }
        }
        return 0f
    }

    private fun updateAndPersist(transform: EqProfileState.() -> EqProfileState) {
        val next = _state.value.transform()
        _state.value = next
        saveProfile(next)
        pushToProcessor(next)
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    private fun pushToProcessor(profile: EqProfileState) {
        latestProfile = profile
        audioProcessor.updateProfile(profile)
        activeProcessors.forEach { it.updateProfile(profile) }
    }

    private fun storageKeyFor(route: String, perDevice: Boolean): String =
        if (perDevice) "profile_${route.lowercase(Locale.US).replace(" ", "_")}" else KEY_GLOBAL_PROFILE

    private fun saveProfile(profile: EqProfileState) {
        val json = JSONObject().apply {
            put("enabled", profile.enabled)
            put("presetName", profile.presetName)
            put("preampDb", profile.preampDb.toDouble())
            put("autoPreamp", profile.autoPreamp)
            put("limiterEnabled", profile.limiterEnabled)
            put("forceMono", profile.forceMono)
            put("balance", profile.balance.toDouble())
            put("crossfeedEnabled", profile.crossfeedEnabled)
            put("crossfeedStrength", profile.crossfeedStrength.toDouble())
            put("replayGainEnabled", profile.replayGainEnabled)
            put("ditherEnabled", profile.ditherEnabled)
            put("btAntiClipHeadroomEnabled", profile.btAntiClipHeadroomEnabled)
            val arr = JSONArray()
            profile.bands.forEach { b ->
                arr.put(JSONObject().apply {
                    put("id", b.id); put("enabled", b.enabled); put("type", b.type.name)
                    put("freq", b.frequencyHz.toDouble()); put("gain", b.gainDb.toDouble()); put("q", b.qFactor.toDouble())
                })
            }
            put("bands", arr)
        }
        val key = storageKeyFor(profile.activeDeviceRoute, profile.perDeviceEnabled)
        prefs.edit().putBoolean(KEY_PER_DEVICE, profile.perDeviceEnabled).putString(key, json.toString()).apply()
    }

    private fun loadProfileForRoute(routeLabel: String): EqProfileState {
        val perDevice = prefs.getBoolean(KEY_PER_DEVICE, true)
        val key = storageKeyFor(routeLabel, perDevice)
        val raw = prefs.getString(key, null) ?: prefs.getString(KEY_GLOBAL_PROFILE, null)
        if (raw.isNullOrBlank()) return EqProfileState(perDeviceEnabled = perDevice, activeDeviceRoute = routeLabel)
        return runCatching {
            val obj = JSONObject(raw)
            val bandsArr = obj.optJSONArray("bands")
            val parsedBands = ArrayList<EqBand>()
            if (bandsArr != null) {
                for (i in 0 until bandsArr.length()) {
                    val b = bandsArr.optJSONObject(i) ?: continue
                    val type = runCatching { EqFilterType.valueOf(b.optString("type", "PEAKING")) }.getOrDefault(EqFilterType.PEAKING)
                    parsedBands.add(
                        EqBand(
                            id = b.optString("id", "b_$i"),
                            enabled = b.optBoolean("enabled", true),
                            type = type,
                            frequencyHz = b.optDouble("freq", 1000.0).toFloat(),
                            gainDb = b.optDouble("gain", 0.0).toFloat(),
                            qFactor = b.optDouble("q", 1.41).toFloat()
                        )
                    )
                }
            }
            EqProfileState(
                enabled = obj.optBoolean("enabled", false),
                presetName = obj.optString("presetName", "Flat"),
                preampDb = obj.optDouble("preampDb", 0.0).toFloat(),
                autoPreamp = obj.optBoolean("autoPreamp", false),
                limiterEnabled = obj.optBoolean("limiterEnabled", true),
                forceMono = obj.optBoolean("forceMono", false),
                balance = obj.optDouble("balance", 0.0).toFloat(),
                crossfeedEnabled = obj.optBoolean("crossfeedEnabled", false),
                crossfeedStrength = obj.optDouble("crossfeedStrength", 0.35).toFloat(),
                replayGainEnabled = obj.optBoolean("replayGainEnabled", true),
                ditherEnabled = obj.optBoolean("ditherEnabled", true),
                btAntiClipHeadroomEnabled = obj.optBoolean("btAntiClipHeadroomEnabled", true),
                perDeviceEnabled = perDevice,
                activeDeviceRoute = routeLabel,
                bands = parsedBands.ifEmpty { defaultTenBands() }
            )
        }.getOrDefault(EqProfileState(perDeviceEnabled = perDevice, activeDeviceRoute = routeLabel))
    }
}

@UnstableApi
class AudiophileEqAudioProcessor : BaseAudioProcessor() {

    @Volatile
    var hasProcessedAudio: Boolean = false

    @Volatile
    var bitPerfectBypass: Boolean = false
        private set

    @Volatile
    var isBluetoothRouteActive: Boolean = false
        private set

    @Volatile
    private var pendingProfile: EqProfileState = EqProfileState()
    private val pendingVersion = AtomicLong(0L)

    @Volatile
    private var trackRgGainDb: Float = 0f

    @Volatile
    private var trackRgPeak: Float = 1f

    @Volatile
    private var trackHasRg: Boolean = false

    private var appliedVersion = -1L
    private var sampleRate = 48_000
    private var channelCount = 2
    private var encoding = C.ENCODING_PCM_16BIT

    private var activeEnabled = false
    private var activeLimiter = true
    private var activeForceMono = false
    private var activeCrossfeed = false
    private var activeReplayGain = true
    private var activeDither = true
    private var preampLinear = 1.0
    private var leftGain = 1.0
    private var rightGain = 1.0

    // Bauer / Meier acoustic headphone crossfeed state (frequency-shaped + 300 us ITD delay)
    private var crossfeedFeed = 0.0
    private var crossfeedDirect = 1.0
    private var crossfeedLpAlpha = 0.1
    private var cfLpL = 0.0
    private var cfLpR = 0.0
    private var cfDelayBufL = DoubleArray(64)
    private var cfDelayBufR = DoubleArray(64)
    private var cfDelaySamples = 14
    private var cfDelayPos = 0

    private var coeffs = DoubleArray(0)
    private var bandCount = 0
    private var z1 = DoubleArray(0)
    private var z2 = DoubleArray(0)
    private var frameScratch = DoubleArray(8)
    private val ditherRng = Random()

    fun updateProfile(profile: EqProfileState) {
        pendingProfile = profile
        pendingVersion.incrementAndGet()
    }

    fun updateReplayGain(gainDb: Float, peakLinear: Float, hasTag: Boolean) {
        trackRgGainDb = gainDb
        trackRgPeak = peakLinear
        trackHasRg = hasTag
        pendingVersion.incrementAndGet()
    }

    fun setBitPerfectBypass(bypass: Boolean) {
        if (bitPerfectBypass != bypass) {
            bitPerfectBypass = bypass
            pendingVersion.incrementAndGet()
        }
    }

    fun setBluetoothRouteActive(active: Boolean) {
        if (isBluetoothRouteActive != active) {
            isBluetoothRouteActive = active
            pendingVersion.incrementAndGet()
        }
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val supported = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT ||
                inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT ||
                inputAudioFormat.encoding == C.ENCODING_PCM_24BIT ||
                inputAudioFormat.encoding == C.ENCODING_PCM_32BIT
        if (!supported || inputAudioFormat.sampleRate <= 0 || inputAudioFormat.channelCount !in 1..8) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        sampleRate = inputAudioFormat.sampleRate
        channelCount = inputAudioFormat.channelCount
        encoding = inputAudioFormat.encoding
        if (frameScratch.size < channelCount) frameScratch = DoubleArray(channelCount)

        // Configure 300 us interaural delay + 700 Hz head-shadow low-pass filter for crossfeed
        cfDelaySamples = ((sampleRate * 0.0003).roundToInt()).coerceIn(4, 256)
        if (cfDelayBufL.size < cfDelaySamples + 1) {
            cfDelayBufL = DoubleArray(cfDelaySamples + 1)
            cfDelayBufR = DoubleArray(cfDelaySamples + 1)
        }
        cfDelayPos = 0
        cfLpL = 0.0
        cfLpR = 0.0
        val rc = 1.0 / (2.0 * PI * 700.0)
        val dt = 1.0 / sampleRate.toDouble()
        crossfeedLpAlpha = (dt / (rc + dt)).coerceIn(0.01, 0.99)

        appliedVersion = -1L
        z1 = DoubleArray(0)
        z2 = DoubleArray(0)
        return inputAudioFormat
    }

    private fun syncIfNeeded() {
        val targetVer = pendingVersion.get()
        if (appliedVersion == targetVer) return
        appliedVersion = targetVer

        val profile = pendingProfile
        activeEnabled = profile.enabled
        activeLimiter = profile.limiterEnabled
        activeForceMono = profile.forceMono
        activeCrossfeed = profile.crossfeedEnabled && channelCount >= 2
        activeReplayGain = profile.replayGainEnabled && trackHasRg
        activeDither = profile.ditherEnabled

        val btSafeHeadroomDb = if (isBluetoothRouteActive && profile.btAntiClipHeadroomEnabled) -1.5f else 0f
        val effPreampDb = (if (activeEnabled) AudiophileEqEngine.effectivePreampDb(profile) else 0f) + btSafeHeadroomDb
        var rgDb = if (activeReplayGain) trackRgGainDb else 0f
        if (activeReplayGain && trackRgPeak > 0f) {
            val maxSafeGainDb = (-20.0 * log10(trackRgPeak.toDouble())).toFloat()
            if (rgDb > maxSafeGainDb) rgDb = maxSafeGainDb
        }
        preampLinear = 10.0.pow((effPreampDb + rgDb).toDouble() / 20.0)

        val bal = profile.balance.toDouble().coerceIn(-1.0, 1.0)
        leftGain = if (bal > 0.0) 1.0 - bal else 1.0
        rightGain = if (bal < 0.0) 1.0 + bal else 1.0

        val feed = profile.crossfeedStrength.toDouble().coerceIn(0.1, 0.75)
        crossfeedFeed = feed
        crossfeedDirect = 1.0 - (feed * 0.45)

        val activeBands = profile.bands.filter { it.enabled && abs(it.gainDb) >= 0.01f }
        val newCount = activeBands.size
        val newCoeffs = DoubleArray(newCount * 5)
        for (i in 0 until newCount) {
            val c = AudiophileEqEngine.computeBiquad(activeBands[i], sampleRate.toDouble())
            val off = i * 5
            newCoeffs[off] = c[0]; newCoeffs[off + 1] = c[1]; newCoeffs[off + 2] = c[2]
            newCoeffs[off + 3] = c[3]; newCoeffs[off + 4] = c[4]
        }

        coeffs = newCoeffs
        if (newCount != bandCount || z1.size != channelCount * newCount) {
            bandCount = newCount
            z1 = DoubleArray(channelCount * newCount)
            z2 = DoubleArray(channelCount * newCount)
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        hasProcessedAudio = true

        syncIfNeeded()

        val out = replaceOutputBuffer(remaining)
        val hasBalance = leftGain != 1.0 || rightGain != 1.0

        val hasBtHeadroom = isBluetoothRouteActive && pendingProfile.btAntiClipHeadroomEnabled
        // True zero-modification bit-exact pass-through when Bit-Perfect USB mode is locked or all DSP is flat
        if (bitPerfectBypass || (!activeEnabled && !activeForceMono && !hasBalance && !activeCrossfeed && !activeReplayGain && !hasBtHeadroom)) {
            out.put(inputBuffer)
            out.flip()
            return
        }

        val bytesPerSample = when (encoding) {
            C.ENCODING_PCM_16BIT -> 2
            C.ENCODING_PCM_24BIT -> 3
            else -> 4
        }
        val frameBytes = bytesPerSample * channelCount
        val frames = remaining / frameBytes

        for (frame in 0 until frames) {
            for (ch in 0 until channelCount) {
                frameScratch[ch] = when (encoding) {
                    C.ENCODING_PCM_16BIT -> inputBuffer.short.toDouble() / 32768.0
                    C.ENCODING_PCM_24BIT -> {
                        val b0 = inputBuffer.get().toInt() and 0xFF
                        val b1 = inputBuffer.get().toInt() and 0xFF
                        val b2 = inputBuffer.get().toInt()
                        ((b2 shl 16) or (b1 shl 8) or b0) / 8388608.0
                    }
                    C.ENCODING_PCM_32BIT -> inputBuffer.int.toDouble() / 2147483648.0
                    else -> inputBuffer.float.toDouble()
                }
            }

            if (activeForceMono && channelCount >= 2) {
                val mono = (frameScratch[0] + frameScratch[1]) * 0.5
                frameScratch[0] = mono
                frameScratch[1] = mono
            } else if (activeCrossfeed && channelCount >= 2) {
                val inL = frameScratch[0]
                val inR = frameScratch[1]
                cfDelayBufL[cfDelayPos] = inL
                cfDelayBufR[cfDelayPos] = inR
                val readIdx = (cfDelayPos + 1) % (cfDelaySamples + 1)
                val delayedL = cfDelayBufL[readIdx]
                val delayedR = cfDelayBufR[readIdx]
                cfDelayPos = readIdx

                cfLpL += crossfeedLpAlpha * (delayedL - cfLpL)
                cfLpR += crossfeedLpAlpha * (delayedR - cfLpR)

                frameScratch[0] = inL * crossfeedDirect + cfLpR * crossfeedFeed
                frameScratch[1] = inR * crossfeedDirect + cfLpL * crossfeedFeed
            }

            for (ch in 0 until channelCount) {
                var x = frameScratch[ch]
                val chGain = when (ch) { 0 -> leftGain; 1 -> rightGain; else -> 1.0 }
                x *= preampLinear * chGain

                if (activeEnabled && bandCount > 0) {
                    val stateBase = ch * bandCount
                    for (b in 0 until bandCount) {
                        val cOff = b * 5
                        val sOff = stateBase + b
                        val y = coeffs[cOff] * x + z1[sOff]
                        var nextZ1 = coeffs[cOff + 1] * x - coeffs[cOff + 3] * y + z2[sOff]
                        var nextZ2 = coeffs[cOff + 2] * x - coeffs[cOff + 4] * y
                        if (abs(nextZ1) < 1e-20) nextZ1 = 0.0
                        if (abs(nextZ2) < 1e-20) nextZ2 = 0.0
                        z1[sOff] = nextZ1
                        z2[sOff] = nextZ2
                        x = y
                    }
                }

                if (activeLimiter) {
                    val ax = abs(x)
                    if (ax > 0.95) {
                        val limited = 0.95 + 0.05 * tanh((ax - 0.95) / 0.05)
                        x = if (x >= 0.0) limited else -limited
                    }
                } else {
                    x = x.coerceIn(-1.0, 1.0)
                }

                // Triangular Probability Density Function (TPDF) Dither for 16-bit & 24-bit integer output
                val tpdfLsb = if (activeDither && (encoding == C.ENCODING_PCM_16BIT || encoding == C.ENCODING_PCM_24BIT)) {
                    (ditherRng.nextDouble() - ditherRng.nextDouble())
                } else {
                    0.0
                }

                when (encoding) {
                    C.ENCODING_PCM_16BIT -> {
                        val quantized = (x * 32767.0 + tpdfLsb).roundToInt().coerceIn(-32768, 32767)
                        out.putShort(quantized.toShort())
                    }
                    C.ENCODING_PCM_24BIT -> {
                        val v = (x * 8388607.0 + tpdfLsb).roundToInt().coerceIn(-8388608, 8388607)
                        out.put((v and 0xFF).toByte())
                        out.put(((v ushr 8) and 0xFF).toByte())
                        out.put(((v ushr 16) and 0xFF).toByte())
                    }
                    C.ENCODING_PCM_32BIT -> {
                        val v = (x * 2147483647.0).toLong().coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
                        out.putInt(v)
                    }
                    else -> out.putFloat(x.toFloat())
                }
            }
        }
        out.flip()
    }

    override fun onFlush() {
        z1.fill(0.0)
        z2.fill(0.0)
        cfDelayBufL.fill(0.0)
        cfDelayBufR.fill(0.0)
        cfLpL = 0.0
        cfLpR = 0.0
    }

    override fun onReset() {
        z1 = DoubleArray(0)
        z2 = DoubleArray(0)
        cfDelayBufL = DoubleArray(64)
        cfDelayBufR = DoubleArray(64)
        appliedVersion = -1L
    }
}