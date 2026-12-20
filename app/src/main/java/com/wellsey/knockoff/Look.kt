package com.wellsey.knockoff

import android.annotation.SuppressLint
import android.app.UiModeManager
import android.content.Context
import android.os.Bundle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** One look for every app: light or dark, and an accent colour. */
@SuppressLint("StaticFieldLeak") // holds the application context only
object Look {
    private lateinit var ctx: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefs get() = ctx.getSharedPreferences("look", Context.MODE_PRIVATE)

    val modes = listOf("Each app's own", "Match phone", "Light", "Dark")
    /** 0 is each app's own colour. */
    val accents = listOf(
        "Each app's own" to 0, "Mint" to 0xFF12B886.toInt(), "Blue" to 0xFF2F6BFF.toInt(), "Violet" to 0xFF7C5CFF.toInt(), "Pink" to 0xFFE0408A.toInt(),
        "Red" to 0xFFE03A3A.toInt(), "Orange" to 0xFFF2722B.toInt(), "Gold" to 0xFFD99A00.toInt(), "Teal" to 0xFF0C9AA6.toInt(),
    )

    val mode = MutableStateFlow(0)
    val accent = MutableStateFlow(0)
    /** Apps that didn't answer. They're told again next time. */
    val missed = MutableStateFlow<List<String>>(emptyList())

    fun init(context: Context) {
        ctx = context.applicationContext
        mode.value = prefs.getInt("mode", 0)
        accent.value = prefs.getInt("accent", 0)
    }

    fun set(m: Int = mode.value, a: Int = accent.value) {
        mode.value = m
        accent.value = a
        prefs.edit().putInt("mode", m).putInt("accent", a).apply()
        ctx.getSystemService(UiModeManager::class.java)?.setApplicationNightMode(
            when (m) { 2 -> UiModeManager.MODE_NIGHT_NO; 3 -> UiModeManager.MODE_NIGHT_YES; else -> UiModeManager.MODE_NIGHT_AUTO },
        )
        push()
    }

    /** Tells every app. Harmless to repeat: an app that already has this look does nothing. */
    fun push() {
        if (!prefs.contains("mode")) return
        val b = Bundle().apply { putInt("mode", mode.value); putInt("accent", accent.value) }
        scope.launch {
            missed.value = Store.apps.value.filter { a ->
                val pkg = a.packageName
                pkg != null && a.repo != OWN_REPO && pkg in Store.installed.value && Link.has(ctx, pkg) && Link.ask(ctx, pkg, "look", extras = b) == null
            }.map { it.name }
        }
    }
}
