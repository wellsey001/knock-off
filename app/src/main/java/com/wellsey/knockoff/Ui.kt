@file:OptIn(ExperimentalMaterial3Api::class)

package com.wellsey.knockoff

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

@Composable
fun KnockOffUi() {
    val apps by Store.apps.collectAsStateWithLifecycle()
    var openRepo by rememberSaveable { mutableStateOf<String?>(null) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var needsAllowing by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val listState = rememberLazyListState()

    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 && Store.notify.value &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    // Anything that installs goes through here, so the one-off Android permission is asked for first
    val allowed: (() -> Unit) -> Unit = { go -> if (ctx.packageManager.canRequestPackageInstalls()) go() else needsAllowing = true }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        val app = apps.firstOrNull { it.repo == openRepo }
        if (app != null) {
            BackHandler { openRepo = null }
            Details(app, allowed) { openRepo = null }
        } else {
            Home(apps, listState, allowed, onOpen = { openRepo = it.repo }, onSettings = { settings = true })
        }
    }

    if (settings) SettingsSheet { settings = false }
    if (needsAllowing) AlertDialog(
        onDismissRequest = { needsAllowing = false },
        title = { Text("Let Knock-Off install apps") },
        text = { Text("Android needs your say-so once. Switch on “Allow from this source”, then come back and tap install again.") },
        confirmButton = {
            TextButton(onClick = {
                needsAllowing = false
                ctx.startActivity(Intent(AndroidSettings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")))
            }) { Text("Open settings") }
        },
        dismissButton = { TextButton(onClick = { needsAllowing = false }) { Text("Not now") } },
    )
}

@Composable
private fun Home(
    apps: List<StoreApp>,
    listState: androidx.compose.foundation.lazy.LazyListState,
    allowed: (() -> Unit) -> Unit,
    onOpen: (StoreApp) -> Unit,
    onSettings: () -> Unit,
) {
    val installed by Store.installed.collectAsStateWithLifecycle()
    val steps by Store.steps.collectAsStateWithLifecycle()
    val checking by Store.checking.collectAsStateWithLifecycle()
    val problem by Store.problem.collectAsStateWithLifecycle()
    val lastChecked by Store.lastChecked.collectAsStateWithLifecycle()

    val groups = apps.groupBy { Store.status(it, installed) }
    val updates = groups[Status.UPDATE].orEmpty()
    val current = groups[Status.CURRENT].orEmpty()
    val available = groups[Status.NOT_INSTALLED].orEmpty()
    val insets = WindowInsets.safeDrawing.asPaddingValues()

    // When updates turn up, the list would otherwise stay put and leave them hidden above the screen
    LaunchedEffect(updates.size) {
        if (updates.isNotEmpty() && listState.firstVisibleItemIndex <= 3) listState.scrollToItem(0)
    }

    PullToRefreshBox(isRefreshing = checking, onRefresh = { Store.check(force = true) }, modifier = Modifier.fillMaxSize().padding(top = insets.calculateTopPadding())) {
        LazyColumn(
            Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(
                start = 20.dp, end = 20.dp,
                top = 12.dp, bottom = insets.calculateBottomPadding() + 24.dp,
            ),
        ) {
            item(key = "title") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Knock-Off", fontFamily = Marker, fontSize = 38.sp, lineHeight = 44.sp)
                        Text(
                            if (lastChecked == 0L) "Not checked yet"
                            else if (System.currentTimeMillis() - lastChecked < DateUtils.MINUTE_IN_MILLIS) "Checked just now"
                            else "Checked " + DateUtils.getRelativeTimeSpanString(lastChecked, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
                                .toString().replaceFirstChar { it.lowercase() },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, contentDescription = "Settings") }
                }
                Spacer(Modifier.height(16.dp))
            }
            problem?.let { p ->
                item(key = "problem") {
                    Text(p, Modifier.padding(bottom = 16.dp), color = MaterialTheme.colorScheme.error)
                }
            }
            if (apps.isEmpty()) item(key = "empty") {
                Text(
                    if (checking) "Setting out the stall…" else "Nothing on the stall yet. Pull down to check GitHub for your apps.",
                    Modifier.padding(vertical = 40.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (updates.isNotEmpty()) {
                item(key = "updates") { UpdateCard(updates, steps) { allowed { Store.updateAll() } } }
                items(updates, key = { it.repo }) { AppRow(it, Status.UPDATE, installed[it.packageName], steps[it.repo], allowed, onOpen) }
            }
            if (current.isNotEmpty()) {
                item(key = "current") { Heading("Up to date") }
                items(current, key = { it.repo }) { AppRow(it, Status.CURRENT, installed[it.packageName], steps[it.repo], allowed, onOpen) }
            }
            if (available.isNotEmpty()) {
                item(key = "available") { Heading("Not installed") }
                items(available, key = { it.repo }) { AppRow(it, Status.NOT_INSTALLED, null, steps[it.repo], allowed, onOpen) }
            }
        }
    }
}

@Composable
private fun Heading(text: String) = Text(
    text, Modifier.padding(top = 24.dp, bottom = 4.dp),
    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
)

@Composable
private fun UpdateCard(updates: List<StoreApp>, steps: Map<String, Step>, onAll: () -> Unit) {
    val busy = updates.all { steps[it.repo] != null && steps[it.repo] !is Step.Failed }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Ink).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(68.dp).rotate(-8f).clip(Sticker).background(Fluoro), contentAlignment = Alignment.Center) {
            Text("${updates.size}", fontFamily = Marker, fontSize = 28.sp, color = Ink)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (updates.size == 1) "Update ready" else "Updates ready",
                color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
            )
            Text(
                Shelf.megabytes(updates.sumOf { it.latest.apkSize }) + " to download",
                color = Color(0xFFB4AFD0), style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (updates.size > 1) Button(
            onClick = onAll, enabled = !busy,
            colors = ButtonDefaults.buttonColors(
                containerColor = Fluoro, contentColor = Ink,
                disabledContainerColor = Color(0xFF38335E), disabledContentColor = Color(0xFFB4AFD0),
            ),
        ) { Text("Update all") }
    }
}

@Composable
private fun AppRow(
    app: StoreApp, status: Status, have: String?, step: Step?,
    allowed: (() -> Unit) -> Unit, onOpen: (StoreApp) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable { onOpen(app) }.padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(app, have, 52.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(app.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val small = MaterialTheme.typography.bodyMedium
            val soft = MaterialTheme.colorScheme.onSurfaceVariant
            // What it is, for anything you might be about to install or update
            if (status != Status.CURRENT && app.description.isNotEmpty()) {
                Text(app.description, maxLines = 2, overflow = TextOverflow.Ellipsis, style = small, color = soft)
            }
            when {
                step != null -> StepLine(step)
                status == Status.UPDATE -> Text(
                    "${if (have == "0") "Unknown" else have} → ${app.latest.version}",
                    style = small, fontWeight = FontWeight.Medium,
                )
                status == Status.CURRENT -> Text(have.orEmpty(), style = small, color = soft)
                app.description.isEmpty() -> Text(app.latest.version, style = small, color = soft)
            }
        }
        Spacer(Modifier.width(12.dp))
        MainButton(app, status, step, allowed)
    }
}

@Composable
private fun StepLine(step: Step) {
    val style = MaterialTheme.typography.bodyMedium
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    when (step) {
        Step.Queued -> Text("Waiting its turn", style = style, color = soft)
        is Step.Downloading -> Column {
            Text("Downloading ${(step.progress * 100).toInt()}%", style = style, color = soft)
            LinearProgressIndicator(progress = { step.progress }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        }
        Step.Installing -> Text("Installing…", style = style, color = soft)
        is Step.Confirm -> Text("Android wants you to confirm", style = style, color = soft)
        is Step.Failed -> Text(step.reason, style = style, color = MaterialTheme.colorScheme.error)
    }
}

/** The one button that matters for this app right now. */
@Composable
private fun MainButton(app: StoreApp, status: Status, step: Step?, allowed: (() -> Unit) -> Unit, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    when {
        step is Step.Queued || step is Step.Downloading ->
            OutlinedButton(onClick = { Store.cancel(app) }, modifier = modifier) { Text("Cancel") }
        step is Step.Installing -> OutlinedButton(onClick = {}, enabled = false, modifier = modifier) { Text("Installing") }
        step is Step.Confirm -> Button(onClick = { Store.confirm.value = step.intent }, modifier = modifier) { Text("Confirm") }
        status == Status.UPDATE -> Button(
            onClick = { allowed { Store.install(app) } }, modifier = modifier,
            colors = ButtonDefaults.buttonColors(containerColor = Fluoro, contentColor = Ink),
        ) { Text(if (step is Step.Failed) "Retry" else "Update") }
        status == Status.NOT_INSTALLED -> Button(onClick = { allowed { Store.install(app) } }, modifier = modifier) {
            Text(if (step is Step.Failed) "Retry" else "Install")
        }
        app.repo == OWN_REPO -> Unit
        else -> FilledTonalButton(onClick = { launch(ctx, app) }, modifier = modifier) { Text("Open") }
    }
}

private fun launch(ctx: Context, app: StoreApp) {
    val intent = app.packageName?.let { ctx.packageManager.getLaunchIntentForPackage(it) } ?: return
    ctx.startActivity(intent)
}

@Composable
private fun AppIcon(app: StoreApp, have: String?, size: Dp) {
    val ctx = LocalContext.current
    val shape = RoundedCornerShape(percent = 26)
    // The phone's own copy of the icon if it's installed, otherwise one from the repo
    val local = remember(app.packageName, have) {
        if (have == null || app.packageName == null) null
        else runCatching { ctx.packageManager.getApplicationIcon(app.packageName) }.getOrNull()
    }
    val built = when (app.repo) {
        "Rudder" -> R.drawable.app_rudder to Color(0xFFFF8A4C)
        "Natter" -> R.drawable.app_natter to Color(0xFF34D399)
        "Adios" -> R.drawable.app_adios to Color(0xFF0F2B28)
        else -> null
    }
    when {
        local != null -> AsyncImage(local, contentDescription = null, modifier = Modifier.size(size))
        built != null -> Box(Modifier.size(size).clip(shape).background(built.second)) {
            // Launcher icons keep a margin around the picture; zoom past it
            Image(painterResource(built.first), contentDescription = null, modifier = Modifier.fillMaxSize().scale(1.5f))
        }
        else -> Box(Modifier.size(size).clip(shape).background(Ink), contentAlignment = Alignment.Center) {
            Text(app.name.take(1), fontFamily = Marker, color = Fluoro, fontSize = (size.value * 0.5f).sp)
            if (app.iconUrl != null) AsyncImage(app.iconUrl, contentDescription = null, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun Details(app: StoreApp, allowed: (() -> Unit) -> Unit, onBack: () -> Unit) {
    val installed by Store.installed.collectAsStateWithLifecycle()
    val steps by Store.steps.collectAsStateWithLifecycle()
    val have = app.packageName?.let { installed[it] }
    val status = Store.status(app, installed)
    val step = steps[app.repo]
    val ctx = LocalContext.current
    val soft = MaterialTheme.colorScheme.onSurfaceVariant

    // Everything since your version, or since the release before if you're up to date
    val from = app.releases.firstOrNull { it.version == have && it != app.latest } ?: app.releases.getOrNull(1)
    var changes by remember(app.latest.tag, from?.tag) { mutableStateOf<List<String>?>(null) }
    LaunchedEffect(app.latest.tag, from?.tag) {
        if (from != null) changes = withContext(Dispatchers.IO) {
            runCatching { Catalogue.changes(app.repo, from.tag, app.latest.tag) }.getOrDefault(emptyList())
        }
    }

    Column(
        Modifier.fillMaxSize().padding(top = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding())
            .verticalScroll(rememberScrollState())
            .padding(bottom = WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding()).padding(horizontal = 20.dp),
    ) {
        IconButton(onClick = onBack, modifier = Modifier.padding(vertical = 4.dp)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIcon(app, have, 84.dp)
            Spacer(Modifier.width(18.dp))
            Column {
                Text(app.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    when (status) {
                        Status.UPDATE -> "${if (have == "0") "Unknown" else have} → ${app.latest.version}"
                        Status.CURRENT -> "$have, up to date"
                        Status.NOT_INSTALLED -> "${app.latest.version}, ${Shelf.megabytes(app.latest.apkSize)}"
                    },
                    color = soft,
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        MainButton(app, status, step, allowed, Modifier.fillMaxWidth())
        if (step != null) Box(Modifier.padding(top = 10.dp)) { StepLine(step) }
        if (status == Status.UPDATE && step == null && app.repo != OWN_REPO) {
            FilledTonalButton(onClick = { launch(ctx, app) }, modifier = Modifier.fillMaxWidth()) { Text("Open") }
        }
        if (app.description.isNotEmpty()) Text(app.description, Modifier.padding(top = 20.dp), style = MaterialTheme.typography.bodyLarge)

        val list = changes
        val notes = app.latest.notes
        if (notes.isNotEmpty() || !list.isNullOrEmpty()) {
            Heading("What's changed")
            if (notes.isNotEmpty()) Text(notes, Modifier.padding(vertical = 4.dp))
            list.orEmpty().take(15).forEach { line ->
                Row(Modifier.padding(vertical = 4.dp)) {
                    Text("•", Modifier.width(16.dp), color = soft)
                    Text(line)
                }
            }
            if (list != null && list.size > 15) Text("and ${list.size - 15} more", Modifier.padding(start = 16.dp, top = 4.dp), color = soft)
        }

        Heading("Versions")
        app.releases.forEachIndexed { i, r ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(r.version)
                    val date = Catalogue.millis(r.published)
                    Text(
                        listOfNotNull(
                            if (date > 0) DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(date)) else null,
                            Shelf.megabytes(r.apkSize),
                        ).joinToString(", "),
                        style = MaterialTheme.typography.bodySmall, color = soft,
                    )
                }
                when {
                    r.version == have -> Text("On your phone", color = soft, style = MaterialTheme.typography.bodyMedium)
                    // Android won't install an older version over a newer one
                    (have == null || Shelf.isNewer(r.version, have)) && (step == null || step is Step.Failed) ->
                        TextButton(onClick = { allowed { Store.install(app, r) } }) { Text("Install") }
                }
            }
        }
        if (have != null && app.releases.any { Shelf.isNewer(have, it.version) }) Text(
            "To go back to an older version, uninstall ${app.name} first. That deletes its data.",
            Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = soft,
        )

        Row(Modifier.padding(top = 20.dp, bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { web(ctx, "https://github.com/$OWNER/${app.repo}") }) { Text("View on GitHub") }
            if (have != null && app.repo != OWN_REPO) OutlinedButton(
                onClick = { ctx.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.packageName}"))) },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text("Uninstall") }
        }
    }
}

private fun web(ctx: Context, url: String) {
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}

@Composable
private fun SettingsSheet(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val notify by Store.notify.collectAsStateWithLifecycle()
    ModalBottomSheet(onDismissRequest = onClose) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 28.dp)) {
            Text("Settings", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Tell me about new versions", style = MaterialTheme.typography.titleMedium)
                    Text("Checks GitHub every six hours or so", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.width(12.dp))
                Switch(checked = notify, onCheckedChange = { Store.setNotify(it) })
            }
            OutlinedButton(
                onClick = { ctx.startActivity(Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(AndroidSettings.EXTRA_APP_PACKAGE, ctx.packageName)) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Android notification settings") }
        }
    }
}
