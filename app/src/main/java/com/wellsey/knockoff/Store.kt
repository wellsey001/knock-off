package com.wellsey.knockoff

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

/** Where an install has got to. */
sealed interface Step {
    data object Queued : Step
    data class Downloading(val progress: Float) : Step
    data object Installing : Step
    data class Confirm(val intent: Intent) : Step
    data class Failed(val reason: String) : Step
}

enum class Status { UPDATE, CURRENT, NOT_INSTALLED }

/** Everything the screens show, kept in one place for the life of the app. */
@SuppressLint("StaticFieldLeak") // holds the application context only
object Store {
    private lateinit var ctx: Context
    private lateinit var prefs: SharedPreferences
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val refreshing = Mutex()
    private val installing = Mutex()
    private val running = mutableMapOf<String, Job>()
    private var entries: List<RepoEntry> = emptyList()

    val apps = MutableStateFlow<List<StoreApp>>(emptyList())
    /** Package name to installed version. */
    val installed = MutableStateFlow<Map<String, String>>(emptyMap())
    val steps = MutableStateFlow<Map<String, Step>>(emptyMap())
    val checking = MutableStateFlow(false)
    val problem = MutableStateFlow<String?>(null)
    val lastChecked = MutableStateFlow(0L)
    val notify = MutableStateFlow(true)
    /** The GitHub token, if you've added one. */
    val token = MutableStateFlow<String?>(null)
    /** "4,980 of 5,000 left this hour", from GitHub's last answer. */
    val allowance = MutableStateFlow<String?>(null)
    private var lastForced = 0L
    /** Android's "Update this app?" screen, waiting to be opened. */
    val confirm = MutableStateFlow<Intent?>(null)

    fun init(context: Context) {
        ctx = context.applicationContext
        prefs = ctx.getSharedPreferences("store", Context.MODE_PRIVATE)
        notify.value = prefs.getBoolean("notify", true)
        token.value = prefs.getString("token", null)?.takeIf { it.isNotBlank() }
        Catalogue.token = token.value
        Catalogue.cacheDir = java.io.File(ctx.cacheDir, "github")
        lastChecked.value = prefs.getLong("checked", 0)
        entries = prefs.getString("entries", null)?.let { runCatching { Catalogue.load(it) }.getOrNull() }.orEmpty()
        show()
    }

    private fun show() {
        apps.value = entries.mapNotNull { it.app }.sortedBy { it.name.lowercase() }
        rescan()
    }

    /** Looks at which apps are on the phone, and which version. */
    fun rescan() {
        installed.value = apps.value.mapNotNull { a ->
            val pkg = a.packageName ?: return@mapNotNull null
            try {
                val info = ctx.packageManager.getPackageInfo(pkg, 0)
                pkg to Shelf.installedVersion(
                    info.versionName, info.longVersionCode, prefs.getString("version:$pkg", null), a.releases.map { it.version },
                )
            } catch (e: PackageManager.NameNotFoundException) {
                null
            }
        }.toMap()
    }

    fun status(app: StoreApp, installed: Map<String, String>): Status {
        val have = app.packageName?.let { installed[it] } ?: return Status.NOT_INSTALLED
        return if (Shelf.isNewer(app.latest.version, have)) Status.UPDATE else Status.CURRENT
    }

    fun updates(): List<StoreApp> = apps.value.filter { status(it, installed.value) == Status.UPDATE }

    fun check(force: Boolean) {
        // A second pull within a few minutes only looks for repos that changed, which is nearly free.
        val now = System.currentTimeMillis()
        val really = force && now - lastForced > 5 * 60_000L
        if (really) lastForced = now
        scope.launch { refresh(really) }
    }

    fun setToken(t: String?) {
        val clean = t?.trim()?.takeIf { it.isNotEmpty() }
        token.value = clean
        Catalogue.token = clean
        prefs.edit().apply { if (clean == null) remove("token") else putString("token", clean) }.apply()
        allowance.value = null
        check(force = false)
    }

    private fun noteAllowance() {
        val left = Catalogue.remaining ?: return
        val of = Catalogue.limit ?: return
        val f = java.text.NumberFormat.getIntegerInstance()
        allowance.value = "${f.format(left)} of ${f.format(of)} GitHub checks left this hour"
    }

    /** True if GitHub could be reached. */
    suspend fun refresh(force: Boolean): Boolean {
        if (!refreshing.tryLock()) return true
        checking.value = true
        try {
            val before = entries
            entries = withContext(Dispatchers.IO) { Catalogue.refresh(before, force) }
            lastChecked.value = System.currentTimeMillis()
            prefs.edit().putString("entries", Catalogue.save(entries)).putLong("checked", lastChecked.value).apply()
            problem.value = null
            show()
            return true
        } catch (e: ShopException) {
            problem.value = e.message
        } catch (e: IOException) {
            problem.value = "Couldn't reach GitHub. Check your connection, then pull down to try again."
        } catch (e: org.json.JSONException) {
            problem.value = "GitHub sent something unexpected. Try again in a bit."
        } finally {
            noteAllowance()
            checking.value = false
            refreshing.unlock()
        }
        return false
    }

    /** The release to compare with: the one you have, or the one before the newest. */
    private fun before(app: StoreApp): Release? {
        val have = app.packageName?.let { installed.value[it] }
        return app.releases.firstOrNull { it.version == have && it != app.latest } ?: app.releases.getOrNull(1)
    }

    /** What's changed since your version. Kept on the phone, so each update only asks GitHub once. */
    suspend fun changes(app: StoreApp): List<String> {
        val from = before(app) ?: return emptyList()
        val key = "${from.tag}..${app.latest.tag}"
        val kept = prefs.getString("changes:${app.repo}", null)?.lines()
        if (kept != null && kept.first() == key) return kept.drop(1)
        val fresh = withContext(Dispatchers.IO) {
            try {
                Catalogue.changes(app.repo, from.tag, app.latest.tag)
            } catch (e: IOException) {
                null
            } catch (e: org.json.JSONException) {
                null
            }
        } ?: return emptyList()
        prefs.edit().putString("changes:${app.repo}", (listOf(key) + fresh).joinToString("\n")).apply()
        return fresh
    }

    /** Runs each update in turn. Knock-Off goes last, because updating it closes the app. */
    fun updateAll() = updates().sortedBy { it.repo == OWN_REPO }.forEach { install(it) }

    fun install(app: StoreApp, release: Release = app.latest) {
        if (running[app.repo]?.isActive == true) return
        step(app, Step.Queued)
        running[app.repo] = scope.launch {
            try {
                // One at a time, so Android's confirmation screens don't pile up
                installing.withLock {
                    step(app, Step.Downloading(0f))
                    val file = Installer.download(ctx, app, release) { step(app, Step.Downloading(it)) }
                    try {
                        val pkg = Installer.check(ctx, app, file)
                        step(app, Step.Installing)
                        val error = Installer.install(ctx, pkg, file) { screen ->
                            step(app, Step.Confirm(screen))
                            confirm.value = screen
                        }
                        if (error == null) remember(pkg, release.version)
                        if (app.packageName == null) learnPackage(app.repo, pkg)
                        if (error == null || error == "Cancelled.") clear(app) else step(app, Step.Failed(error))
                    } finally {
                        file.delete()
                    }
                }
            } catch (e: CancellationException) {
                clear(app)
                throw e
            } catch (e: ShopException) {
                step(app, Step.Failed(e.message.orEmpty()))
            } catch (e: IOException) {
                step(app, Step.Failed("The download failed. Check your connection and free space, then try again."))
            } catch (e: Exception) {
                step(app, Step.Failed("Android couldn't install it. ${e.message.orEmpty()}".trim()))
            }
            rescan()
        }
    }

    fun cancel(app: StoreApp) {
        running[app.repo]?.cancel()
    }

    /** Notes which release a build number belongs to, for apps that don't say. */
    private fun remember(pkg: String, version: String) {
        val code = runCatching { ctx.packageManager.getPackageInfo(pkg, 0).longVersionCode }.getOrNull() ?: return
        prefs.edit().putString("version:$pkg", "$code|$version").apply()
    }

    private fun learnPackage(repo: String, pkg: String) {
        entries = entries.map { e -> if (e.repo == repo) e.copy(app = e.app?.copy(packageName = pkg)) else e }
        prefs.edit().putString("entries", Catalogue.save(entries)).apply()
        show()
    }

    private fun step(app: StoreApp, s: Step) = steps.update { it + (app.repo to s) }

    fun clear(app: StoreApp) = steps.update { it - app.repo }

    fun setNotify(on: Boolean) {
        notify.value = on
        prefs.edit().putBoolean("notify", on).apply()
    }

    /** Updates you haven't been told about yet. Each version is only announced once. */
    fun unannounced(): List<StoreApp> {
        val told = prefs.getStringSet("told", emptySet()).orEmpty()
        val now = updates()
        prefs.edit().putStringSet("told", now.map { "${it.repo} ${it.latest.version}" }.toSet()).apply()
        return now.filter { "${it.repo} ${it.latest.version}" !in told }
    }
}
