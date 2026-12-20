package com.wellsey.knockoff

import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** One thing an app found for a search. */
data class Found(val title: String, val detail: String, val time: Long, val open: PendingIntent)

/** Talks to the other apps. Each has a small piece of code that answers Knock-Off and nobody else. */
object Link {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** True if the copy of the app on the phone can be backed up, themed and searched. */
    fun has(ctx: Context, pkg: String): Boolean = ctx.packageManager.resolveContentProvider("$pkg.suite", 0)?.packageName == pkg

    /** The fingerprint of the key an app is signed with. */
    fun signer(ctx: Context, pkg: String): String? = try {
        val info = ctx.packageManager.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)
        info.signingInfo?.apkContentsSigners?.map { s ->
            MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
        }?.sorted()?.joinToString(",")
    } catch (e: PackageManager.NameNotFoundException) {
        null
    }

    /**
     * Asks an app something. Null if it doesn't answer in time (some phones stop apps starting each other).
     * "Unstable" matters: without it, Android closes Knock-Off too if the other app stops.
     */
    suspend fun ask(ctx: Context, pkg: String, what: String, arg: String? = null, extras: Bundle? = null, wait: Long = 15_000): Bundle? {
        val job = scope.async {
            try {
                ctx.contentResolver.acquireUnstableContentProviderClient("$pkg.suite")?.use { it.call(what, arg, extras) }
            } catch (e: Exception) {
                null
            }
        }
        return withTimeoutOrNull(wait) { job.await() }
    }

    /** Saves an app's data to [to]. The caller runs this off the main thread. */
    fun save(ctx: Context, pkg: String, to: File) {
        val client = ctx.contentResolver.acquireUnstableContentProviderClient("$pkg.suite") ?: throw IOException("It didn't answer")
        client.use { c ->
            val fd = c.openFile(Uri.parse("content://$pkg.suite/backup"), "r") ?: throw IOException("It didn't answer")
            ParcelFileDescriptor.AutoCloseInputStream(fd).use { input -> to.outputStream().use { input.copyTo(it) } }
        }
        if (to.length() == 0L) throw IOException("It sent nothing back")
    }

    /** Puts saved data back into an app, which then restarts itself. */
    suspend fun putBack(ctx: Context, pkg: String, from: File) {
        val sent = scope.async {
            val client = ctx.contentResolver.acquireUnstableContentProviderClient("$pkg.suite") ?: throw IOException("It didn't answer")
            client.use { c ->
                val fd = c.openFile(Uri.parse("content://$pkg.suite/restore"), "w") ?: throw IOException("It didn't answer")
                ParcelFileDescriptor.AutoCloseOutputStream(fd).use { out -> from.inputStream().use { it.copyTo(out) } }
                c.call("restore", null, null)
            }
        }
        val answer = withTimeoutOrNull(3 * 60_000L) { sent.await() } ?: throw IOException("It didn't answer")
        answer.getString("error")?.let { throw IOException(it) }
        if (!answer.getBoolean("ok")) throw IOException("It couldn't read the backup")
    }

    @Suppress("DEPRECATION")
    suspend fun search(ctx: Context, pkg: String, text: String): List<Found> =
        ask(ctx, pkg, "search", text, wait = 6_000)?.getParcelableArrayList<Bundle>("hits").orEmpty().mapNotNull { b ->
            Found(
                b.getString("title").orEmpty().ifBlank { return@mapNotNull null }, b.getString("detail").orEmpty(), b.getLong("when"),
                b.getParcelable("open") ?: return@mapNotNull null,
            )
        }
}
