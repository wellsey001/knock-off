package com.wellsey.knockoff

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.text.DateFormat
import java.time.Instant
import java.util.Date

const val OWNER = "wellsey001"
const val OWN_REPO = "knock-off"

/** Details for apps we already know. Anything else is worked out from its repo. */
private data class Known(val name: String, val packageName: String, val description: String, val icon: String?, val category: String)

private val known = mapOf(
    OWN_REPO to Known("Knock-Off", "com.wellsey.knockoff", "This app: installs and updates all the others.", "docs/icon.png", "Tools"),
    "Adios" to Known("Ad-iós", "com.wellsey.adios", "An ad-free, privacy-focused YouTube app.", null, "Video"),
    "are-we-still-on" to Known("Are We Still On?", "com.wellsey.stillon", "Picks the plans out of your group chats.", "docs/icon.png", "Social"),
    "bants-android" to Known("Bants", "com.wellsey.bants", "Messaging and servers, run from your own box.", "docs/icon.png", "Social"),
    "Burrow" to Known("Burrow", "com.wellsey.burrow", "File manager with network shares and a clean-up tool.", "docs/icon.png", "Tools"),
    "dead-letter" to Known("Dead Letter", "com.wellsey.deadletter", "Unsubscribes you from Gmail newsletters and bins the lot.", "docs/icon.png", "Email"),
    "gig-calendar" to Known("Earshot", "io.github.wellsey001.earshot", "Shows when the artists you listen to are playing nearby.", "icon-512.png", "Music"),
    "Folio-For-Android" to Known("Folio", "com.wellsey.folio", "Read, sign, fill in and rearrange PDFs.", "docs/icon.png", "Documents"),
    "member-berries" to Known("'Member Berries", "com.wellsey.memberberries", "Your day, month or year from Immich, cut into a video by Snippy.", "docs/icon.png", "Photos"),
    "Glimpse" to Known("Glimpse", "com.wellsey.glimpse", "A fast, private photo gallery.", "docs/icon.png", "Photos"),
    "Natter" to Known("Natter", "com.wellsey.natter", "Phone, contacts and texts.", null, "Social"),
    "PocketTool" to Known("PocketTool", "com.wellsey.pockettool", "Everyday tools for images, PDFs, video and more.", "docs/logo.png", "Tools"),
    "Rudder" to Known("Rudder", "com.wellsey.rudder", "Steer your self-hosted media stack.", null, "Media server"),
    "snippy" to Known("Snippy", "com.wellsey001.snippy", "Playful video editor with no watermark or account.", "mobile/res/icon-512.png", "Video"),
    "Sundial" to Known("Sundial", "com.wellsey.sundial", "A clean calendar for the accounts already on your phone.", "docs/icon.png", "Calendar"),
    "Tinto---Photo-Image-Editor" to Known("Tinto", "com.tinto.photoeditor", "Photo editor with filters, text, stickers and collages.", "docs/icon.png", "Photos"),
)

/** What kind of app it is. Null if there's nothing to go on. */
fun categoryOf(app: StoreApp): String? = known[app.repo]?.category ?: Shelf.guessCategory("${app.name} ${app.description}")

/** What we last saw in one repo. [app] is null when it doesn't publish an Android app. */
data class RepoEntry(val repo: String, val pushedAt: String, val fetchedAt: Long, val app: StoreApp?)

/** A problem worth showing to the person as it is. */
class ShopException(message: String) : IOException(message)

/** Reads repos and releases from GitHub's public API. Blocking: call it off the main thread. */
object Catalogue {
    private const val API = "https://api.github.com"

    /** An optional GitHub token: lifts the limit from 60 checks an hour to 5,000. */
    @Volatile var token: String? = null

    /** Where GitHub's last answers are kept, so unchanged ones can be re-used. */
    @Volatile var cacheDir: java.io.File? = null

    /** What GitHub said about the limit on its last answer: checks left, the hour's total, and when it resets. */
    @Volatile var remaining: Int? = null
    @Volatile var limit: Int? = null
    @Volatile var resetAt: Long? = null
    private const val RAW = "https://raw.githubusercontent.com"

    // GitHub builds take a few minutes, so a release can turn up well after the push it came from
    private const val SETTLE_MS = 2 * 60 * 60 * 1000L

    /**
     * Returns an up-to-date list. GitHub allows 60 requests an hour, so repos that haven't changed
     * are left alone, unless [force] is set and they hold an app.
     */
    fun refresh(old: List<RepoEntry>, force: Boolean): List<RepoEntry> {
        val before = old.associateBy { it.repo }
        val repos = JSONArray(get("$API/users/$OWNER/repos?per_page=100&sort=pushed"))
        val now = System.currentTimeMillis()
        return repos.objects().mapNotNull { r ->
            val repo = r.getString("name")
            val had = before[repo]
            if (r.optBoolean("archived") || r.optBoolean("fork")) return@mapNotNull null
            val pushed = r.optString("pushed_at")
            val settled = had != null && had.pushedAt == pushed && had.fetchedAt > millis(pushed) + SETTLE_MS
            // A repo that's still settling (its build may not be out yet) is asked about again, but not more
            // than every ten minutes unless you pull to refresh.
            val recent = had != null && had.pushedAt == pushed && now - had.fetchedAt < 10 * 60_000L
            if (had != null && (settled || recent) && !(force && had.app != null)) return@mapNotNull had
            val description = if (r.isNull("description")) "" else r.optString("description")
            RepoEntry(repo, pushed, now, readApp(repo, description, had?.app))
        }
    }

    private fun readApp(repo: String, description: String, old: StoreApp?): StoreApp? {
        val releases = JSONArray(get("$API/repos/$OWNER/$repo/releases?per_page=30")).objects()
            .filterNot { it.optBoolean("draft") || it.optBoolean("prerelease") }
            .mapNotNull(::readRelease)
            .sortedWith { a, b -> Shelf.compare(b.version, a.version) }
            .distinctBy { it.version }
            .take(10)
        if (releases.isEmpty()) return null
        known[repo]?.let { k ->
            return StoreApp(repo, k.name, k.packageName, k.description, k.icon?.let { "$RAW/$OWNER/$repo/HEAD/$it" }, releases)
        }
        // A repo we've not met: find its package name and icon from its files
        val base = "$RAW/$OWNER/$repo/HEAD/"
        val packageName = old?.packageName
            ?: listOf("app/build.gradle.kts", "app/build.gradle", "android/app/build.gradle.kts", "android/app/build.gradle")
                .firstNotNullOfOrNull { f -> getOrNull(base + f)?.let(Shelf::packageFrom) }
        val readme = getOrNull(base + "README.md").orEmpty()
        return StoreApp(
            repo,
            Shelf.titleFrom(readme) ?: old?.name ?: repo.replace('-', ' ').replace('_', ' ').replaceFirstChar { it.uppercase() },
            packageName,
            description.ifEmpty { Shelf.taglineFrom(readme) ?: old?.description.orEmpty() },
            Shelf.iconFrom(readme, base) ?: old?.iconUrl,
            releases,
        )
    }

    private fun readRelease(o: JSONObject): Release? {
        val tag = o.optString("tag_name")
        val version = Shelf.versionOf(tag) ?: return null
        val apk = Shelf.pickApk(
            (o.optJSONArray("assets") ?: JSONArray()).objects()
                .filter { it.optString("state", "uploaded") == "uploaded" }
                .map {
                    Asset(
                        it.getString("name"), it.getString("browser_download_url"), it.optLong("size"),
                        if (it.isNull("digest")) "" else it.optString("digest"),
                    )
                },
        ) ?: return null
        val notes = if (o.isNull("body")) "" else Shelf.cleanNotes(o.optString("body"))
        return Release(tag, version, o.optString("published_at"), notes, apk.url, apk.size, apk.digest)
    }

    /** What went into the repo between two releases, newest first. */
    fun changes(repo: String, from: String, to: String): List<String> {
        val o = JSONObject(get("$API/repos/$OWNER/$repo/compare/$from...$to"))
        return Shelf.changes((o.optJSONArray("commits") ?: JSONArray()).objects().map { it.getJSONObject("commit").getString("message") })
    }

    private fun getOrNull(url: String): String? = try {
        get(url)
    } catch (e: IOException) {
        null
    }

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 20_000
        c.useCaches = false
        c.setRequestProperty("User-Agent", "Knock-Off")
        val api = url.startsWith(API)
        // Ask "has this changed since last time?": an unchanged answer comes back empty, and with a
        // token it doesn't count towards the hourly limit at all.
        val kept = if (api) cached(url) else null
        if (api) {
            c.setRequestProperty("Accept", "application/vnd.github+json")
            token?.let { c.setRequestProperty("Authorization", "Bearer $it") }
            kept?.let { c.setRequestProperty("If-None-Match", it.first) }
        }
        try {
            val code = c.responseCode
            if (api) {
                c.getHeaderField("X-RateLimit-Remaining")?.toIntOrNull()?.let { remaining = it }
                c.getHeaderField("X-RateLimit-Limit")?.toIntOrNull()?.let { limit = it }
                c.getHeaderField("X-RateLimit-Reset")?.toLongOrNull()?.let { resetAt = it * 1000 }
            }
            if (code == 304 && kept != null) return kept.second
            if (code in 200..299) {
                val body = c.inputStream.bufferedReader().use { it.readText() }
                if (api) c.getHeaderField("ETag")?.let { keep(url, it, body) }
                return body
            }
            if (code == 401 && token != null) throw ShopException("GitHub didn't accept your token. Check it in Settings, or remove it.")
            if (code == 429 || (code == 403 && c.getHeaderField("X-RateLimit-Remaining") == "0")) {
                val reset = c.getHeaderField("X-RateLimit-Reset")?.toLongOrNull()
                val time = reset?.let { DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it * 1000)) }
                val tip = if (token == null) " Adding a GitHub token in Settings lifts the limit." else ""
                throw ShopException("GitHub's hourly limit is used up. Try again ${if (time != null) "after $time" else "in an hour"}.$tip")
            }
            throw ShopException("GitHub answered with an error ($code). Try again in a bit.")
        } finally {
            c.disconnect()
        }
    }

    private fun cacheFile(url: String): java.io.File? = cacheDir?.let { java.io.File(it, "gh-" + Integer.toHexString(url.hashCode()) + "-" + url.length) }

    private fun cached(url: String): Pair<String, String>? = try {
        cacheFile(url)?.takeIf { it.exists() }?.readText()?.let { t ->
            val nl = t.indexOf('\n')
            val head = t.substring(0, nl).split('\t')
            if (head.size == 2 && head[1] == url) head[0] to t.substring(nl + 1) else null
        }
    } catch (e: Exception) {
        null
    }

    private fun keep(url: String, etag: String, body: String) {
        try {
            cacheFile(url)?.let { f -> f.parentFile?.mkdirs(); f.writeText("$etag\t$url\n$body") }
        } catch (e: Exception) {
        }
    }

    // Saving the list, so the app opens straight away and works offline

    fun save(entries: List<RepoEntry>): String = JSONArray().apply {
        entries.forEach { e ->
            val o = JSONObject().put("repo", e.repo).put("pushed", e.pushedAt).put("fetched", e.fetchedAt)
            e.app?.let { a ->
                val releases = JSONArray()
                a.releases.forEach { r ->
                    releases.put(
                        JSONObject().put("tag", r.tag).put("version", r.version).put("published", r.published).put("notes", r.notes)
                            .put("url", r.apkUrl).put("size", r.apkSize).put("digest", r.digest),
                    )
                }
                o.put(
                    "app",
                    JSONObject().put("name", a.name).putOpt("package", a.packageName).put("description", a.description)
                        .putOpt("icon", a.iconUrl).put("releases", releases),
                )
            }
            put(o)
        }
    }.toString()

    fun load(text: String): List<RepoEntry> = JSONArray(text).objects().map { o ->
        val repo = o.getString("repo")
        val app = o.optJSONObject("app")?.let { a ->
            val k = known[repo]
            StoreApp(
                repo, k?.name ?: a.getString("name"), k?.packageName ?: a.optString("package").ifEmpty { null },
                k?.description ?: a.optString("description"),
                k?.icon?.let { "$RAW/$OWNER/$repo/HEAD/$it" } ?: a.optString("icon").ifEmpty { null },
                a.getJSONArray("releases").objects().map { r ->
                    Release(
                        r.getString("tag"), r.getString("version"), r.optString("published"), r.optString("notes"),
                        r.getString("url"), r.optLong("size"), r.optString("digest"),
                    )
                },
            )
        }
        RepoEntry(repo, o.optString("pushed"), o.optLong("fetched"), app)
    }

    fun millis(iso: String): Long = try {
        Instant.parse(iso).toEpochMilli()
    } catch (e: Exception) {
        0L
    }

    private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }
}
