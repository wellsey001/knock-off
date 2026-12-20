package com.wellsey.knockoff

import android.Manifest
import android.annotation.SuppressLint
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

private const val CHANNEL = "updates"

class KnockOffApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        Look.init(this)
        Problems.init(this)
        Backups.init(this)
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "New versions", NotificationManager.IMPORTANCE_DEFAULT))
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "check", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<CheckWorker>(6, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build(),
        )
        // Asks every hour, but only does anything once a night
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "night", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<NightWorker>(1, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).setRequiresCharging(true).build())
                .build(),
        )
    }
}

/** Backs everything up, then installs updates, while the phone is charging on Wi-Fi and nobody's using it. */
class NightWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.Main) {
        val ctx = applicationContext
        if (java.time.LocalTime.now().hour !in 1..6 || System.currentTimeMillis() - Store.nightAt() < 18 * 3600_000L) return@withContext Result.success()
        if (inUse(ctx)) return@withContext Result.success()
        // Backed up before updating, so there's always a copy from the versions you had
        var said = ""
        if (Store.nightBackups.value && Backups.place.value != null) {
            val ok = Backups.save()
            said = if (ok) "Backed up" else "Couldn't back up"
            if (!ok) warn(ctx)
        }
        if (Store.nightUpdates.value && Store.refresh(force = false)) {
            val done = mutableListOf<String>()
            for (app in Store.updates().filterNot(Store::held).sortedBy { it.repo == OWN_REPO }) {
                if (inUse(ctx)) break
                // Updating Knock-Off closes it, so note the night's work first
                if (app.repo == OWN_REPO) Store.nightDone(sum(said, done + app.name))
                if (Store.installQuietly(app)) done += app.name
            }
            said = sum(said, done)
        }
        if (said.isNotEmpty()) Store.nightDone(said)
        Result.success()
    }

    private fun sum(backup: String, updated: List<String>) =
        listOfNotNull(backup.ifEmpty { null }, if (updated.isEmpty()) null else "updated " + updated.joinToString()).joinToString(", ")
            .replaceFirstChar { it.uppercase() }

    /** The screen's on, music's playing or you're on a call. An update would close the app you're using. */
    private fun inUse(ctx: Context): Boolean {
        val audio = ctx.getSystemService(android.media.AudioManager::class.java)
        return ctx.getSystemService(android.os.PowerManager::class.java).isInteractive || audio.isMusicActive || audio.mode != android.media.AudioManager.MODE_NORMAL
    }

    /** One missed night is nothing (the server might be off). Three is worth knowing about. */
    private fun warn(ctx: Context) {
        val last = Backups.lastSaved.value
        if (last > 0 && System.currentTimeMillis() - last > 3 * 86_400_000L) tell(ctx, 2, "Backups have stopped working", Backups.outcome.value ?: "Tap to see why", "backup")
    }
}

/** Looks for new versions every six hours or so. */
class CheckWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.Main) {
        Problems.refresh()
        val broken = Problems.fresh()
        if (broken.isNotEmpty()) {
            val names = broken.map { it.app.name }.distinct()
            tell(applicationContext, 3, if (names.size == 1) "${names[0]} had a problem" else "${names.size} apps had problems", "Tap to see what happened", "problems")
        }
        if (!Store.notify.value) return@withContext Result.success()
        // If GitHub can't be reached, the next check will pick it up
        if (Store.refresh(force = false)) {
            val fresh = Store.unannounced()
            if (fresh.isNotEmpty()) announce(applicationContext, fresh)
        }
        Result.success()
    }
}

private fun announce(ctx: Context, fresh: List<StoreApp>) = tell(
    ctx, 1,
    if (fresh.size == 1) "${fresh[0].name} ${fresh[0].latest.version} is out" else "${fresh.size} apps have updates",
    if (fresh.size == 1) "Tap to update" else fresh.joinToString { it.name }, null,
)

/** Shows a notification that opens Knock-Off, at one of its tools if [tool] is given. */
@SuppressLint("MissingPermission") // checked on the first line
private fun tell(ctx: Context, id: Int, title: String, text: String, tool: String?) {
    if (Build.VERSION.SDK_INT >= 33 &&
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) return
    val open = PendingIntent.getActivity(
        ctx, id, Intent(ctx, MainActivity::class.java).putExtra("tool", tool), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
    NotificationManagerCompat.from(ctx).notify(
        id,
        NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_stat).setContentTitle(title).setContentText(text)
            .setContentIntent(open).setAutoCancel(true).build(),
    )
}
