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
    data class Note(val text: String) : Step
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
    /** Update and back up overnight, while charging on Wi-Fi. */
    val nightUpdates = MutableStateFlow(true)
    val nightBackups = MutableStateFlow(true)
    val lastNight = MutableStateFlow<String?>(null)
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
        nightUpdates.value = prefs.getBoolean("nightUpdates", true)
        nightBackups.value = prefs.getBoolean("nightBackups", true)
        lastNight.value = prefs.getString("lastNight", null)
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
    fun updateAll() = updates().filterNot(::held).sortedBy { it.repo == OWN_REPO }.forEach { install(it) }

    /** True if you went back to an older version on purpose, and nothing newer has come out since. */
    fun held(app: StoreApp): Boolean = prefs.getString("hold:${app.packageName}", null) == app.latest.version

    /** Installs and waits for it to finish. True if the app's on the phone afterwards. */
    suspend fun installAndWait(app: StoreApp): Boolean {
        install(app)
        running[app.repo]?.join()
        rescan()
        return app.packageName in installed.value
    }

    /**
     * An update nobody's there to see. It only goes ahead if Android doesn't need to ask.
     * True if it worked.
     */
    suspend fun installQuietly(app: StoreApp): Boolean {
        val pkg = app.packageName ?: return false
        if (running[app.repo]?.isActive == true || !Installer.isOurs(ctx, pkg) || !ctx.packageManager.canRequestPackageInstalls()) return false
        return installing.withLock {
            var asked = false
            val error = try {
                val file = Installer.download(ctx, app, app.latest) {}
                try {
                    Installer.check(ctx, app, file)
                    Installer.install(ctx, pkg, file, quiet = true) { asked = true }
                } finally {
                    file.delete()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.message ?: "failed"
            }
            if (error == null && !asked) remember(pkg, app.latest.version)
            rescan()
            error == null && !asked
        }
    }

    /** Something to decide before going back a version. Answer it to carry on or stop. */
    class Question(val title: String, val text: String, val yes: String, val answer: kotlinx.coroutines.CompletableDeferred<Boolean>)

    val question = MutableStateFlow<Question?>(null)

    private fun stash(pkg: String) = java.io.File(ctx.noBackupFilesDir, "going-back/$pkg.zip")

    /**
     * Swaps an app for an older version and keeps its data. Android won't install an older version over a
     * newer one, so this saves the data, removes the app, installs the old one and puts the data back.
     */
    fun goBack(app: StoreApp, release: Release) {
        val pkg = app.packageName ?: return
        if (running[app.repo]?.isActive == true) return
        step(app, Step.Queued)
        running[app.repo] = scope.launch {
            try {
                installing.withLock {
                    // Fetched and checked first, so you're never left with nothing to install
                    step(app, Step.Downloading(0f))
                    val file = Installer.download(ctx, app, release) { step(app, Step.Downloading(it)) }
                    try {
                        Installer.check(ctx, app, file, goingBack = true)
                        val linked = Link.has(ctx, pkg)
                        val takesItBack = Installer.hasLink(ctx, file)
                        val keep = stash(pkg)
                        if (linked) {
                            step(app, Step.Note("Saving its data"))
                            withContext(Dispatchers.IO) {
                                keep.parentFile?.mkdirs()
                                try {
                                    Link.save(ctx, pkg, keep)
                                } catch (e: Exception) {
                                    keep.delete()
                                    throw ShopException("Couldn't save ${app.name}'s data, so nothing was changed. Open ${app.name} once, then try again.")
                                }
                            }
                        }
                        val text = when {
                            linked && takesItBack -> "${app.name}'s data is saved. Android will ask you to remove the app, then to install ${release.version}. Its data goes back straight after. You'll need to allow its permissions again."
                            linked -> "${release.version} is from before Knock-Off could put data back, so ${app.name} will open empty. Its data is saved, and goes back when you next update it."
                            else -> "This copy of ${app.name} is from before Knock-Off could save data, so going back deletes its data for good. Updating it first lets Knock-Off save it."
                        }
                        val q = Question("Go back to ${release.version}?", text, if (linked) "Go back" else "Delete its data and go back", kotlinx.coroutines.CompletableDeferred())
                        question.value = q
                        val yes = try { q.answer.await() } finally { question.value = null }
                        if (!yes) {
                            keep.delete()
                            clear(app)
                            return@withLock
                        }
                        step(app, Step.Note("Removing ${installed.value[pkg].orEmpty()}"))
                        val removed = Installer.uninstall(ctx, pkg) { screen -> step(app, Step.Confirm(screen)); confirm.value = screen }
                        if (removed != null) {
                            keep.delete()
                            if (removed == "Cancelled.") clear(app) else step(app, Step.Failed(removed))
                            return@withLock
                        }
                        prefs.edit().putString("hold:$pkg", app.latest.version).apply()
                        step(app, Step.Installing)
                        val error = Installer.install(ctx, pkg, file) { screen -> step(app, Step.Confirm(screen)); confirm.value = screen }
                        if (error != null) {
                            step(app, Step.Failed(if (linked) "It wasn't installed. ${app.name}'s data is still saved, and goes back when you install it." else error))
                            return@withLock
                        }
                        remember(pkg, release.version)
                        clear(app)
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
                step(app, Step.Failed("That didn't work. ${e.message.orEmpty()}".trim()))
            }
            rescan()
            returnData()
        }
    }

    private val returning = Mutex()

    /** Puts back data saved while going back a version, as soon as there's an app that can take it. */
    suspend fun returnData() {
        if (!returning.tryLock()) return
        try {
            for (app in apps.value) {
                val pkg = app.packageName ?: continue
                val file = stash(pkg)
                // Only into a fresh install: if the app was never removed, its own data is newer
                if (!file.exists() || pkg !in installed.value || steps.value[app.repo] is Step.Confirm || !Link.has(ctx, pkg)) continue
                val fresh = runCatching { ctx.packageManager.getPackageInfo(pkg, 0).firstInstallTime > file.lastModified() }.getOrDefault(false)
                if (!fresh) {
                    if (running[app.repo]?.isActive != true) file.delete()
                    continue
                }
                step(app, Step.Note("Putting its data back"))
                try {
                    Link.putBack(ctx, pkg, file)
                    file.delete()
                    clear(app)
                } catch (e: Exception) {
                    step(app, Step.Failed("Its data is saved but couldn't be put back yet. Open ${app.name} once, then come back here."))
                }
            }
        } finally {
            returning.unlock()
        }
    }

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
            if (release == app.latest && app.packageName in installed.value) prefs.edit().remove("hold:${app.packageName}").apply()
            returnData()
            Look.push()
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

    fun setNight(updates: Boolean = nightUpdates.value, backups: Boolean = nightBackups.value) {
        nightUpdates.value = updates
        nightBackups.value = backups
        prefs.edit().putBoolean("nightUpdates", updates).putBoolean("nightBackups", backups).apply()
    }

    fun nightDone(text: String) {
        lastNight.value = text
        prefs.edit().putString("lastNight", text).putLong("nightAt", System.currentTimeMillis()).commit()
    }

    fun nightAt(): Long = prefs.getLong("nightAt", 0)

    /** Updates you haven't been told about yet. Each version is only announced once. */
    fun unannounced(): List<StoreApp> {
        val told = prefs.getStringSet("told", emptySet()).orEmpty()
        val now = updates()
        prefs.edit().putStringSet("told", now.map { "${it.repo} ${it.latest.version}" }.toSet()).apply()
        return now.filter { "${it.repo} ${it.latest.version}" !in told && !held(it) }
    }
}
