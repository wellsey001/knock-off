package com.wellsey.knockoff

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.text.DateFormat
import java.util.Date

data class Problem(val app: StoreApp, val time: Long, val what: String, val summary: String, val version: String, val trace: String) {
    /** Everything worth pasting into a chat to get it fixed. */
    val report: String get() = buildString {
        append("${app.name} ${version.ifEmpty { "" }}".trim()).append(": $what\n")
        append(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(time)))
        append("\n${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}\n\n$summary\n\n$trace")
    }
}

/** Crashes and freezes in any of the apps. They stay on the phone unless you copy one. */
@SuppressLint("StaticFieldLeak") // holds the application context only
object Problems {
    private lateinit var ctx: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val all = MutableStateFlow<List<Problem>>(emptyList())
    val looking = MutableStateFlow(false)

    fun init(context: Context) { ctx = context.applicationContext }

    fun look() { scope.launch { refresh() } }

    suspend fun refresh() {
        if (looking.value) return
        looking.value = true
        all.value = Store.apps.value.filter { it.packageName != null && it.packageName in Store.installed.value && Link.has(ctx, it.packageName) }
            .map { app ->
                scope.async {
                    val text = Link.ask(ctx, app.packageName!!, "crashes")?.getString("crashes") ?: return@async emptyList()
                    val a = runCatching { JSONArray(text) }.getOrNull() ?: return@async emptyList()
                    (0 until a.length()).map { a.getJSONObject(it) }.map {
                        Problem(app, it.optLong("when"), it.optString("what"), it.optString("summary"), it.optString("version"), it.optString("trace"))
                    }
                }
            }.awaitAll().flatten().sortedByDescending { it.time }
        looking.value = false
    }

    fun clear() {
        val apps = all.value.mapNotNull { it.app.packageName }.distinct()
        all.value = emptyList()
        scope.launch { apps.forEach { Link.ask(ctx, it, "clearCrashes") } }
    }

    /** Problems since you were last told, for the notification. */
    fun fresh(): List<Problem> {
        val prefs = ctx.getSharedPreferences("store", Context.MODE_PRIVATE)
        val told = prefs.getLong("problemsTold", 0)
        val new = all.value.filter { it.time > told }
        all.value.maxOfOrNull { it.time }?.let { if (it > told) prefs.edit().putLong("problemsTold", it).apply() }
        return if (told == 0L && new.isEmpty()) emptyList() else new
    }
}
