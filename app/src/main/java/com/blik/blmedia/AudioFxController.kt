package com.blik.blmedia

import android.content.Context
import android.content.Intent
import android.media.audiofx.AudioEffect
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer

class AudioFxController {
    private var eq: Equalizer? = null
    private var boost: LoudnessEnhancer? = null
    private var sessionId = 0
    var boostPct = 0
        private set

    fun attach(sid: Int) {
        if (sid <= 0 || sid == sessionId) return
        release(); sessionId = sid
        runCatching { boost = LoudnessEnhancer(sid).apply { enabled = boostPct > 0; setTargetGain(boostPct * 12) } }
        runCatching { eq = Equalizer(0, sid).apply { enabled = true } }
    }

    fun setBoost(pct: Int) {
        boostPct = pct.coerceIn(0, 100)
        runCatching { boost?.apply { setTargetGain(boostPct * 12); enabled = boostPct > 0 } }
    }

    fun bandCount(): Int = runCatching { eq?.numberOfBands?.toInt() ?: 0 }.getOrDefault(0)
    fun bandRange(): Pair<Short, Short> = runCatching { eq?.bandLevelRange?.let { it[0] to it[1] } ?: ((-1500).toShort() to 1500.toShort()) }.getOrDefault((-1500).toShort() to 1500.toShort())
    fun bandFreqHz(b: Int): Int = runCatching { (eq?.getCenterFreq(b.toShort()) ?: 0) / 1000 }.getOrDefault(0)
    fun getBandLevel(b: Int): Short = runCatching { eq?.getBandLevel(b.toShort()) ?: 0 }.getOrDefault(0)
    fun setBandLevel(b: Int, lvl: Short) = runCatching { eq?.setBandLevel(b.toShort(), lvl) }
    fun presets(): List<String> = runCatching { (0 until (eq?.numberOfPresets ?: 0)).map { eq!!.getPresetName(it.toShort()) } }.getOrDefault(emptyList())
    fun usePreset(idx: Int) = runCatching { eq?.usePreset(idx.toShort()) }

    fun openSystemEq(ctx: Context) {
        runCatching {
            val i = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).apply {
                putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
                putExtra(AudioEffect.EXTRA_PACKAGE_NAME, ctx.packageName)
                putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MOVIE)
            }
            ctx.startActivity(i)
        }
    }

    fun release() {
        runCatching { boost?.release() }; runCatching { eq?.release() }
        boost = null; eq = null; sessionId = 0
    }
}
