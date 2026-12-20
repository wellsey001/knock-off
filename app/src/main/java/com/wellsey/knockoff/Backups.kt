package com.wellsey.knockoff

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** One app inside a backup. */
data class Packed(val pkg: String, val name: String, val version: String, val signer: String)

/** A backup that's been fetched and opened, ready to choose from. */
data class Opened(val name: String, val phone: String, val made: Long, val apps: List<Packed>)

/** Saves every app's settings to your server, locked with your passphrase, and puts them back. */
@SuppressLint("StaticFieldLeak") // holds the application context only
object Backups {
    private lateinit var ctx: Context
    private lateinit var places: PlaceStore
    private val prefs get() = ctx.getSharedPreferences("backups", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val busy = Mutex()

    val place = MutableStateFlow<Place?>(null)
    /** What it's doing right now, or null. */
    val doing = MutableStateFlow<String?>(null)
    /** How the last thing went. */
    val outcome = MutableStateFlow<String?>(null)
    val failed = MutableStateFlow(false)
    val lastSaved = MutableStateFlow(0L)
    val list = MutableStateFlow<List<SavedFile>?>(null)
    val opened = MutableStateFlow<Opened?>(null)

    private val work get() = File(ctx.noBackupFilesDir, "backup-work")

    fun init(context: Context) {
        ctx = context.applicationContext
        places = PlaceStore(ctx)
        place.value = places.load()
        lastSaved.value = prefs.getLong("saved", 0)
        outcome.value = prefs.getString("outcome", null)
        failed.value = prefs.getBoolean("failed", false)
        // Anything left from being closed halfway holds your settings unlocked
        scope.launch(Dispatchers.IO) { if (busy.tryLock()) try { work.deleteRecursively() } finally { busy.unlock() } }
    }

    private fun say(text: String, bad: Boolean) {
        outcome.value = text
        failed.value = bad
        prefs.edit().putString("outcome", text).putBoolean("failed", bad).apply()
    }

    private suspend fun <T> alone(first: String, block: suspend () -> T): T? {
        if (!busy.tryLock()) return null
        doing.value = first
        outcome.value = null
        return try {
            withContext(Dispatchers.IO) { work.deleteRecursively(); work.mkdirs() }
            block()
        } catch (e: IOException) {
            say(e.message ?: "Something went wrong. Try again.", true)
            null
        } catch (e: RuntimeException) {
            say("Something went wrong. Try again. (${e.message ?: e.javaClass.simpleName})", true)
            null
        } finally {
            withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) { work.deleteRecursively() }
            doing.value = null
            busy.unlock()
        }
    }

    /** Checks the details work before keeping them. */
    fun setPlace(p: Place, then: (Boolean) -> Unit) {
        scope.launch {
            val ok = alone("Connecting to your server") {
                list.value = withContext(Dispatchers.IO) { Server(p).list() }
                places.save(p)
                place.value = p
                true
            } == true
            then(ok)
        }
    }

    fun forgetPlace() {
        places.forget()
        place.value = null
        list.value = null
        opened.value = null
        outcome.value = null
    }

    fun refreshList() {
        val p = place.value ?: return
        scope.launch {
            val found = withContext(Dispatchers.IO) { runCatching { Server(p).list() }.getOrNull() }
            if (found != null) list.value = found
        }
    }

    fun saveNow() { scope.launch { save() } }

    /** Saves every app that can be reached. True if a backup was made. */
    suspend fun save(): Boolean = alone("Saving your apps") {
        val p = place.value ?: throw IOException("Add your server first.")
        Store.rescan()
        val installed = Store.installed.value
        val apps = Store.apps.value.filter { a -> a.packageName != null && a.repo != OWN_REPO && a.packageName in installed && Link.has(ctx, a.packageName) }
        if (apps.isEmpty()) throw IOException("None of your apps can be backed up yet. Update them first.")
        val missed = mutableListOf<String>()
        val packed = mutableListOf<Pair<Packed, File>>()
        for (a in apps) {
            doing.value = "Saving ${a.name}"
            val f = File(work, "${a.packageName}.zip")
            try {
                withContext(Dispatchers.IO) { Link.save(ctx, a.packageName!!, f) }
                packed += Packed(a.packageName!!, a.name, installed[a.packageName].orEmpty(), Link.signer(ctx, a.packageName).orEmpty()) to f
            } catch (e: Exception) {
                missed += a.name
            }
        }
        if (packed.isEmpty()) throw IOException("None of your apps answered. Open each of them once, then try again.")
        doing.value = "Sending it to your server"
        withContext(Dispatchers.IO) {
            val sealed = File(work, "out.knockoff")
            ZipOutputStream(Sealed.write(sealed.outputStream().buffered(), p.passphrase)).use { zip ->
                zip.setLevel(0)
                zip.putNextEntry(ZipEntry("backup.json"))
                zip.write(
                    JSONObject().put("made", System.currentTimeMillis()).put("phone", Build.MODEL).put(
                        "apps", JSONArray(packed.map { (a, _) -> JSONObject().put("package", a.pkg).put("name", a.name).put("version", a.version).put("signer", a.signer) }),
                    ).toString().toByteArray(),
                )
                zip.closeEntry()
                for ((a, f) in packed) {
                    zip.putNextEntry(ZipEntry("apps/${a.pkg}.zip"))
                    f.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                    f.delete()
                }
            }
            val name = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HHmm")) + " ${Build.MODEL.replace(Regex("[^A-Za-z0-9 -]"), "")}.knockoff"
            val server = Server(p)
            server.put(sealed, name, KEEP)
            list.value = server.list()
        }
        lastSaved.value = System.currentTimeMillis()
        prefs.edit().putLong("saved", lastSaved.value).apply()
        say(
            "Saved ${packed.size} ${if (packed.size == 1) "app" else "apps"}." +
                if (missed.isEmpty()) "" else " Couldn't reach ${missed.joinToString()}. Open ${if (missed.size == 1) "it" else "them"} once, then try again.",
            missed.isNotEmpty(),
        )
        true
    } == true

    fun open(file: SavedFile) {
        scope.launch {
            alone("Fetching the backup") {
                val p = place.value ?: throw IOException("Add your server first.")
                opened.value = withContext(Dispatchers.IO) {
                    val sealed = File(work, "in.knockoff")
                    Server(p).get(file.name, sealed)
                    ZipInputStream(Sealed.read(sealed.inputStream(), p.passphrase)).use { zip ->
                        if (zip.nextEntry?.name != "backup.json") throw IOException("This backup is damaged.")
                        val o = JSONObject(zip.readBytes().decodeToString())
                        val apps = o.getJSONArray("apps")
                        Opened(
                            file.name, o.optString("phone"), o.optLong("made"),
                            (0 until apps.length()).map { apps.getJSONObject(it) }.map { Packed(it.getString("package"), it.getString("name"), it.optString("version"), it.optString("signer")) },
                        )
                    }
                }
            }
        }
    }

    /** Installs anything that's missing, then puts each app's settings back. */
    fun restore(from: Opened, chosen: Set<String>) {
        scope.launch {
            alone("Fetching the backup") {
                val p = place.value ?: throw IOException("Add your server first.")
                withContext(Dispatchers.IO) {
                    val sealed = File(work, "in.knockoff")
                    Server(p).get(from.name, sealed)
                    // Read right to the end first: a damaged backup shouldn't be half put back
                    ZipInputStream(Sealed.read(sealed.inputStream(), p.passphrase)).use { zip ->
                        while (true) {
                            val e = zip.nextEntry ?: break
                            val pkg = e.name.removePrefix("apps/").removeSuffix(".zip")
                            if (e.name.startsWith("apps/") && pkg in chosen && PACKAGE.matches(pkg)) File(work, "$pkg.zip").outputStream().use { zip.copyTo(it) }
                        }
                    }
                    sealed.delete()
                }
                val done = mutableListOf<String>()
                val missed = mutableListOf<String>()
                for (a in from.apps.filter { it.pkg in chosen }) {
                    val file = File(work, "${a.pkg}.zip")
                    try {
                        val app = Store.apps.value.firstOrNull { it.packageName == a.pkg }
                        if (a.pkg !in Store.installed.value) {
                            doing.value = "Installing ${a.name}"
                            if (app == null || !Store.installAndWait(app)) throw IOException("not installed")
                        }
                        doing.value = "Putting ${a.name} back"
                        if (!Link.has(ctx, a.pkg)) throw IOException("needs an update first")
                        // The backup holds sign-ins, so it only goes to the same app, signed with the same key
                        if (a.signer.isEmpty() || Link.signer(ctx, a.pkg) != a.signer) throw IOException("signed with a different key")
                        Link.putBack(ctx, a.pkg, file)
                        done += a.name
                    } catch (e: IOException) {
                        missed += "${a.name} (${e.message.orEmpty().replaceFirstChar { it.lowercase() }})"
                    }
                }
                Look.push()
                opened.value = null
                say(
                    (if (done.isEmpty()) "Nothing was put back." else "Put back ${done.joinToString()}.") +
                        if (missed.isEmpty()) "" else " Not done: ${missed.joinToString()}.",
                    missed.isNotEmpty(),
                )
            }
        }
    }

    private const val KEEP = 14
    private val PACKAGE = Regex("""[A-Za-z0-9_.]+""")
}
