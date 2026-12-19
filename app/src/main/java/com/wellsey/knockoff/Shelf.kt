package com.wellsey.knockoff

/** One published APK. */
data class Release(
    val tag: String,
    val version: String,
    val published: String,
    val notes: String,
    val apkUrl: String,
    val apkSize: Long,
    /** "sha256:…" when GitHub gives one, otherwise empty. */
    val digest: String,
)

/** One app on the shelf. [releases] is newest first and never empty. */
data class StoreApp(
    val repo: String,
    val name: String,
    val packageName: String?,
    val description: String,
    val iconUrl: String?,
    val releases: List<Release>,
) {
    val latest: Release get() = releases.first()
}

/** A file attached to a GitHub release. */
data class Asset(val name: String, val url: String, val size: Long, val digest: String)

/** Versions, APK picking and tidying text. No Android code, so it can be tested on its own. */
object Shelf {
    private val number = Regex("""\d+(?:\.\d+)+""")

    /** "android-v1.0.12" -> "1.0.12". Null for tags without a version, such as "android-latest". */
    fun versionOf(tag: String): String? = number.find(tag)?.value

    /** Above zero if [a] is newer than [b]: "0.1.10" is newer than "0.1.9". */
    fun compare(a: String, b: String): Int {
        val x = parts(a)
        val y = parts(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0L }.compareTo(y.getOrElse(i) { 0L })
            if (d != 0) return d
        }
        return 0
    }

    private fun parts(v: String): List<Long> =
        (number.find(v)?.value ?: v).split('.').map { p -> p.takeWhile { it.isDigit() }.toLongOrNull() ?: 0L }

    /**
     * The version on the phone. Some builds leave the name blank (Earshot does), so fall back to what
     * Knock-Off remembers installing, then to the release whose last number matches the build number.
     * "0" when there's no way to tell.
     */
    fun installedVersion(name: String?, code: Long, remembered: String?, releases: List<String>): String =
        name?.takeIf { versionOf(it) != null }
            ?: remembered?.takeIf { it.substringBefore('|') == code.toString() }?.substringAfter('|')
            ?: releases.firstOrNull { it.substringAfterLast('.') == code.toString() }
            ?: "0"

    fun isNewer(a: String, b: String) = compare(a, b) > 0

    /** The APK to install: never a test build, and the phone's own chip type if there are several. */
    fun pickApk(assets: List<Asset>): Asset? {
        val apks = assets.filter { it.name.endsWith(".apk", ignoreCase = true) }
            .filterNot { val n = it.name.lowercase(); "-test" in n || "debug" in n || "unsigned" in n }
        return apks.firstOrNull { "arm64" in it.name.lowercase() }
            ?: apks.firstOrNull { "universal" in it.name.lowercase() }
            ?: apks.firstOrNull { a -> listOf("x86", "armeabi", "armv7").none { it in a.name.lowercase() } }
    }

    private val applicationId = Regex("""applicationId\s*=?\s*["']([\w.]+)["']""")

    fun packageFrom(gradle: String): String? = applicationId.find(gradle)?.groupValues?.get(1)

    private val boilerplate = listOf("built from", "download the .apk", "this always holds", "on your phone,", "**full changelog**")

    /** Drops the standard "Built from abc1234, tap X.apk below" text, which says nothing about the release. */
    fun cleanNotes(body: String): String = body.lines()
        .filterNot { l -> boilerplate.any { l.trim().lowercase().startsWith(it) } }
        .joinToString("\n").trim()

    /** First line of each commit, newest first, without merges or repeats. */
    fun changes(messages: List<String>): List<String> = messages
        .map { it.lineSequence().first().trim() }
        .filter { it.isNotEmpty() && !it.startsWith("Merge ") }
        .asReversed().distinct()

    private val image = Regex("""<img[^>]+src="([^"]+)"|!\[[^\]]*]\(([^)\s]+)""")

    /** Finds a likely icon in a README and returns its full address. */
    fun iconFrom(readme: String, rawBase: String): String? = image.findAll(readme)
        .map { m -> m.groupValues[1].ifEmpty { m.groupValues[2] } }
        .firstOrNull { p ->
            val f = p.substringAfterLast('/').lowercase()
            !p.startsWith("http") && f.endsWith(".png") && ("icon" in f || "logo" in f)
        }
        ?.let { rawBase + it.removePrefix("./").removePrefix("/") }

    private val heading = Regex("""<h1[^>]*>(.*?)</h1>|^# +([^\n]+)$""", setOf(RegexOption.MULTILINE, RegexOption.DOT_MATCHES_ALL))
    private val tag = Regex("<[^>]+>")

    private fun plain(html: String) = html.replace(tag, "").replace("&amp;", "&").replace("**", "").replace(Regex("""\s+"""), " ").trim()

    /** The app's name, from the heading at the top of its README. */
    fun titleFrom(readme: String): String? = heading.find(readme)
        ?.let { plain(it.groupValues[1].ifEmpty { it.groupValues[2] }) }
        ?.takeIf { it.isNotEmpty() && it.length <= 40 }

    /** The first line of real text under that heading. */
    fun taglineFrom(readme: String): String? {
        val top = heading.find(readme) ?: return null
        val after = readme.substring(top.range.last + 1)
        return after.split(Regex("""\n\s*\n"""))
            .filterNot { p -> listOf("#", "-", "|", "```", "!", ">").any { p.trim().startsWith(it) } }
            .map { plain(it.replace(Regex("""!?\[([^\]]*)]\([^)]*\)"""), "$1")) }
            .firstOrNull { it.length > 10 }
    }

    // First match wins, so the more telling words come first
    private val categories = listOf(
        "Email" to listOf("gmail", "email", "inbox", "newsletter"),
        "Games" to listOf("game", "puzzle", "quiz"),
        "Calendar" to listOf("calendar", "agenda"),
        "Documents" to listOf("pdf", "document", "notes", "scanner"),
        "Media server" to listOf("jellyfin", "plex", "sonarr", "radarr", "media server", "media stack"),
        "Video" to listOf("video", "youtube", "film", "movie"),
        "Photos" to listOf("photo", "gallery", "image", "camera"),
        "Music" to listOf("music", "spotify", "podcast", "audio", "gig", "gigs"),
        "Social" to listOf("chat", "messaging", "message", "messages", "sms", "dialer", "contacts"),
        "Tools" to listOf("file", "files", "tool", "tools", "launcher", "keyboard", "widget", "utility"),
    )

    /** A category for an app we've not met, from the words used to describe it. */
    fun guessCategory(text: String): String? {
        val words = " " + text.lowercase().replace(Regex("[^a-z]+"), " ") + " "
        return categories.firstOrNull { (_, clues) -> clues.any { " $it " in words } }?.first
    }

    fun megabytes(bytes: Long): String {
        val tenths = Math.round(bytes / 100_000.0)
        return if (tenths >= 100) "${Math.round(tenths / 10.0)} MB" else "${tenths / 10}.${tenths % 10} MB"
    }
}
