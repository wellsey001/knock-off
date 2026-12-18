package com.wellsey.knockoff

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

/** Downloads an APK, checks it, and hands it to Android. */
object Installer {
    private class Waiting(val result: CompletableDeferred<String?>, val onConfirm: (Intent) -> Unit)

    private val waiting = ConcurrentHashMap<Int, Waiting>()

    suspend fun download(ctx: Context, app: StoreApp, release: Release, progress: (Float) -> Unit): File =
        withContext(Dispatchers.IO) {
            val dir = File(ctx.cacheDir, "apks").apply { mkdirs() }
            val file = File(dir, "${app.repo}.apk")
            val hash = MessageDigest.getInstance("SHA-256")
            val c = URL(release.apkUrl).openConnection() as HttpURLConnection
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.setRequestProperty("User-Agent", "Knock-Off")
            try {
                if (c.responseCode !in 200..299) throw ShopException("Couldn't download ${app.name} (error ${c.responseCode}).")
                val total = c.contentLengthLong.takeIf { it > 0 } ?: release.apkSize
                var done = 0L
                var shown = -1
                c.inputStream.use { input ->
                    file.outputStream().use { out ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = input.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                            hash.update(buffer, 0, n)
                            done += n
                            val percent = if (total > 0) (done * 100 / total).toInt() else 0
                            if (percent != shown) {
                                shown = percent
                                progress(percent / 100f)
                            }
                        }
                    }
                }
                if (total > 0 && done < total) throw ShopException("The download was cut short. Try again.")
            } finally {
                c.disconnect()
            }
            val sha = hash.digest().joinToString("") { "%02x".format(it) }
            if (release.digest.startsWith("sha256:") && release.digest.removePrefix("sha256:") != sha) {
                file.delete()
                throw ShopException("The download doesn't match the file on GitHub, so it wasn't installed. Try again.")
            }
            file
        }

    /** Looks inside the APK before installing. Returns its package name, or throws with the reason it can't go on. */
    suspend fun check(ctx: Context, app: StoreApp, file: File): String = withContext(Dispatchers.IO) {
        val pm = ctx.packageManager
        val apk = pm.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNING_CERTIFICATES)
            ?: throw ShopException("This APK is damaged, or needs a newer version of Android.")
        if (app.packageName != null && app.packageName != apk.packageName) {
            throw ShopException("This APK is for a different app (${apk.packageName}), so it wasn't installed.")
        }
        val installed = try {
            pm.getPackageInfo(apk.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        } catch (e: PackageManager.NameNotFoundException) {
            null
        }
        if (installed != null) {
            val a = signers(installed)
            val b = signers(apk)
            if (a.isNotEmpty() && b.isNotEmpty() && a != b) {
                throw ShopException(
                    "The ${app.name} on your phone was signed with a different key, so Android won't update it. " +
                        "You'd have to uninstall it first, which deletes its data.",
                )
            }
            if (apk.longVersionCode < installed.longVersionCode) {
                throw ShopException("This is older than the version on your phone. Android needs you to uninstall ${app.name} first, which deletes its data.")
            }
        }
        apk.packageName
    }

    private fun signers(info: PackageInfo): Set<String> =
        info.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet().orEmpty()

    /** Installs [file]. Returns null when it worked, or what went wrong. [onConfirm] gets Android's own "Update this app?" screen. */
    suspend fun install(ctx: Context, packageName: String, file: File, onConfirm: (Intent) -> Unit): String? {
        val installer = ctx.packageManager.packageInstaller
        val result = CompletableDeferred<String?>()
        val id = withContext(Dispatchers.IO) {
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(packageName)
                setSize(file.length())
                // Once Knock-Off has installed an app, Android can let later updates through without asking
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
            val id = installer.createSession(params)
            waiting[id] = Waiting(result, onConfirm)
            try {
                installer.openSession(id).use { session ->
                    session.openWrite("base.apk", 0, file.length()).use { out ->
                        file.inputStream().use { it.copyTo(out) }
                        session.fsync(out)
                    }
                    val reply = PendingIntent.getBroadcast(
                        ctx, id, Intent(ctx, InstallReceiver::class.java),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                    )
                    session.commit(reply.intentSender)
                }
            } catch (e: Exception) {
                waiting.remove(id)
                runCatching { installer.abandonSession(id) }
                throw e
            }
            id
        }
        val outcome = withTimeoutOrNull(5 * 60 * 1000L) { result.await() ?: "" }
        waiting.remove(id)
        if (outcome == null) {
            runCatching { installer.abandonSession(id) }
            return "Android didn't finish installing it. Try again."
        }
        return outcome.ifEmpty { null }
    }

    fun onReply(intent: Intent) {
        val w = waiting[intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)] ?: return
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                if (confirm != null) w.onConfirm(confirm) else w.result.complete("Android didn't show its install screen. Try again.")
            }
            PackageInstaller.STATUS_SUCCESS -> w.result.complete(null)
            PackageInstaller.STATUS_FAILURE_ABORTED -> w.result.complete("Cancelled.")
            PackageInstaller.STATUS_FAILURE_STORAGE -> w.result.complete("There isn't enough free space.")
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> w.result.complete("This app doesn't work on your phone.")
            PackageInstaller.STATUS_FAILURE_BLOCKED -> w.result.complete("Your phone blocked the install.")
            PackageInstaller.STATUS_FAILURE_CONFLICT ->
                w.result.complete("It clashes with the copy on your phone. Uninstalling that first would fix it, but deletes its data.")
            else -> w.result.complete("Android couldn't install it. ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()}".trim())
        }
    }
}

class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Installer.onReply(intent)
}
