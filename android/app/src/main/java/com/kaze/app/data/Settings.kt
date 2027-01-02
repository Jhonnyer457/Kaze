package com.kaze.app.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class Side { Tube, Music }

/** One saved switch or choice. Read [flow] in screens, write with [set]. */
class Setting<T>(private val key: String, private val fallback: T, private val prefs: () -> SharedPreferences, private val get: SharedPreferences.(String, T) -> T, private val put: SharedPreferences.Editor.(String, T) -> Unit) {
    private val now by lazy { MutableStateFlow(prefs().get(key, fallback)) }
    val flow: StateFlow<T> get() = now
    val value: T get() = now.value
    fun set(to: T) { now.value = to; prefs().edit().apply { put(key, to) }.apply() }
}

object Settings {
    private lateinit var prefs: SharedPreferences
    fun open(context: Context) { prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE) }

    private fun flag(key: String, on: Boolean) = Setting(key, on, { prefs }, { k, f -> getBoolean(k, f) }, { k, v -> putBoolean(k, v) })
    private fun number(key: String, n: Int) = Setting(key, n, { prefs }, { k, f -> getInt(k, f) }, { k, v -> putInt(k, v) })

    /** Shrink a playing video into picture-in-picture when leaving the app. */
    val pip = flag("pip", true)
    /** Keep a video's sound going when leaving without picture-in-picture, or with the screen off. */
    val videoInBackground = flag("video_background", true)
    val autoplay = flag("autoplay", true)
    val bloodEffects = flag("blood_effects", true)
    val waves = flag("waves", true)
    val tallest = number("tallest", 1080)
    val startOnMusic = flag("start_on_music", false)
}
