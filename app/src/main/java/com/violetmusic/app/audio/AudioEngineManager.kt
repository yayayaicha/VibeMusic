package com.violetmusic.app.audio

import android.content.Context
import android.media.audiofx.Equalizer
import com.violetmusic.app.model.EqBandState
import com.violetmusic.app.model.EqPreset
import kotlin.math.abs

class AudioEngineManager(context: Context) {
    private val prefs = context.getSharedPreferences("violet_music_eq", Context.MODE_PRIVATE)
    private var legacyEqualizer: Equalizer? = null
    private var currentSessionId: Int = 0

    var eqEnabled: Boolean = prefs.getBoolean("eq_enabled", true)
        private set

    var activePresetId: String = prefs.getString("eq_preset", "clean") ?: "clean"
        private set

    private val frequencies = intArrayOf(60, 150, 400, 1000, 2400, 15000)
    private val labels = arrayOf("60 Гц", "150 Гц", "400 Гц", "1 кГц", "2.4 кГц", "15 кГц")

    private val defaultGains = floatArrayOf(-2.5f, -3.5f, -3.0f, -0.5f, 0.0f, 0.0f)
    private val currentGains = FloatArray(frequencies.size) { i ->
        prefs.getFloat("eq_band_$i", defaultGains[i])
    }

    val presets = listOf(
        EqPreset("clean", "Чистый (без клиппинга)", listOf(-2.5f, -3.5f, -3.0f, -0.5f, 0.0f, 0.0f)),
        EqPreset("flat", "Flat (Без EQ)", listOf(0f, 0f, 0f, 0f, 0f, 0f)),
        EqPreset("vocal", "Вокал и детали", listOf(-2.0f, -2.5f, -2.0f, 0.0f, 0.0f, 0.0f)),
        EqPreset("warm", "Мягкий бас", listOf(-1.0f, -2.5f, -2.5f, -0.5f, 0.0f, 0.0f))
    )

    private fun saveState() {
        prefs.edit().apply {
            putBoolean("eq_enabled", eqEnabled)
            putString("eq_preset", activePresetId)
            currentGains.forEachIndexed { idx, v -> putFloat("eq_band_$idx", v) }
            apply()
        }
    }

    fun attachToSession(audioSessionId: Int) {
        if (audioSessionId == 0) return
        if (!eqEnabled) {
            release()
            currentSessionId = audioSessionId
            return
        }
        if (audioSessionId == currentSessionId && legacyEqualizer != null) {
            applySettings()
            return
        }
        forceAttachToSession(audioSessionId)
    }

    /** Always tears down any prior Equalizer bound to a recycled AudioSessionId before re-attaching. */
    fun forceAttachToSession(audioSessionId: Int) {
        if (audioSessionId == 0) return
        release()
        currentSessionId = audioSessionId
        if (!eqEnabled) return

        // Use standard Equalizer rather than DynamicsProcessing to avoid Android HAL cold-start mute bugs
        try {
            val eq = Equalizer(0, audioSessionId)
            eq.enabled = true
            legacyEqualizer = eq
            applySettings()
        } catch (_: Throwable) {
            release()
        }
    }

    fun setEnabled(enabled: Boolean) {
        eqEnabled = enabled
        saveState()
        if (!enabled) {
            val savedSession = currentSessionId
            release()
            currentSessionId = savedSession
        } else if (currentSessionId != 0) {
            attachToSession(currentSessionId)
        }
    }

    fun setBandGain(index: Int, gainDb: Float) {
        if (index !in currentGains.indices) return
        currentGains[index] = gainDb.coerceIn(-12f, 6f)
        activePresetId = "custom"
        saveState()
        if (eqEnabled) applySettings()
    }

    fun applyPreset(preset: EqPreset) {
        preset.gainsDb.forEachIndexed { i, v ->
            if (i < currentGains.size) currentGains[i] = v
        }
        activePresetId = preset.id
        saveState()
        if (eqEnabled) applySettings()
    }

    fun getBands(): List<EqBandState> = frequencies.indices.map { i ->
        EqBandState(frequencies[i], labels[i], currentGains[i])
    }

    private fun applySettings() {
        val maxBoost = currentGains.maxOrNull()?.coerceAtLeast(0f) ?: 0f
        val preampDb = if (maxBoost > 0f) -maxBoost else 0f

        legacyEqualizer?.let { eq ->
            try {
                val numBands = eq.numberOfBands.toInt()
                val range = eq.bandLevelRange
                val minMb = range[0].toInt()
                val maxMb = range[1].toInt()
                for (b in 0 until numBands) {
                    val centerHz = eq.getCenterFreq(b.toShort()) / 1000
                    val nearestIdx = frequencies.indices.minByOrNull { abs(frequencies[it] - centerHz) } ?: 0
                    val targetMb = ((currentGains[nearestIdx] + preampDb) * 100f).toInt().coerceIn(minMb, maxMb)
                    eq.setBandLevel(b.toShort(), targetMb.toShort())
                }
                eq.enabled = eqEnabled
            } catch (_: Throwable) {}
        }
    }

    fun release() {
        try { legacyEqualizer?.enabled = false } catch (_: Throwable) {}
        try { legacyEqualizer?.release() } catch (_: Throwable) {}
        legacyEqualizer = null
        currentSessionId = 0
    }
}
