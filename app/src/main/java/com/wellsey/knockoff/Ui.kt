@file:OptIn(ExperimentalMaterial3Api::class)

package com.wellsey.knockoff

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import java.text.DateFormat
import java.util.Date
import android.provider.Settings as AndroidSettings

private enum class Tab(val label: String, val icon: Int) {
    UPDATES("Updates", R.drawable.ic_tab_updates),
    MINE("My apps", R.drawable.ic_tab_mine),
    MORE("Get more", R.drawable.ic_tab_more),
    TOOLS("Toolbox", R.drawable.ic_tab_tools),
}

/** Runs an install, asking for Android's one-off permission first if it's needed. */
private typealias Allowed = (() -> Unit) -> Unit

@Composable
fun KnockOffUi() {
    val apps by Store.apps.collectAsStateWithLifecycle()
    var openRepo by rememberSaveable { mutableStateOf<String?>(null) }
    var tab by rememberSaveable { mutableStateOf(Tab.UPDATES) }
    // One filter each for My apps and Get more. Null shows everything.
    var mineFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var moreFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var needsAllowing by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val saved = rememberSaveableStateHolder()

    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 && Store.notify.value &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    val allowed: Allowed = { go -> if (ctx.packageManager.canRequestPackageInstalls()) go() else needsAllowing = true }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        val app = apps.firstOrNull { it.repo == openRepo }
        val tool by Tools.open.collectAsStateWithLifecycle()
        if (tool != null) {
            BackHandler { Tools.open.value = null }
            ToolScreen(tool!!) { Tools.open.value = null }
        } else if (app != null) {
            BackHandler { openRepo = null }
            Details(app, allowed) { openRepo = null }
        } else {
            BackHandler(enabled = tab != Tab.UPDATES) { tab = Tab.UPDATES }
            Main(
                apps, tab, { tab = it },
                filter = when (tab) { Tab.MINE -> mineFilter; Tab.MORE -> moreFilter; else -> null },
                onFilter = { if (tab == Tab.MINE) mineFilter = it else moreFilter = it },
                saved, allowed, onOpen = { openRepo = it.repo }, onSettings = { settings = true })
        }
    }

    if (settings) SettingsSheet { settings = false }
    val question by Store.question.collectAsStateWithLifecycle()
    question?.let { q ->
        AlertDialog(
            onDismissRequest = { q.answer.complete(false) },
            title = { Text(q.title) },
            text = { Text(q.text) },
            confirmButton = { TextButton(onClick = { q.answer.complete(true) }) { Text(q.yes) } },
            dismissButton = { TextButton(onClick = { q.answer.complete(false) }) { Text("Cancel") } },
        )
    }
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
private fun Main(
    apps: List<StoreApp>, tab: Tab, onTab: (Tab) -> Unit,
    filter: String?, onFilter: (String?) -> Unit, tabs: SaveableStateHolder, allowed: Allowed,
    onOpen: (StoreApp) -> Unit, onSettings: () -> Unit,
) {
    val installed by Store.installed.collectAsStateWithLifecycle()
    val steps by Store.steps.collectAsStateWithLifecycle()
    val checking by Store.checking.collectAsStateWithLifecycle()
    val problem by Store.problem.collectAsStateWithLifecycle()
    val lastChecked by Store.lastChecked.collectAsStateWithLifecycle()
    val insets = WindowInsets.safeDrawing.asPaddingValues()

    val groups = apps.groupBy { Store.status(it, installed) }
    val updates = groups[Status.UPDATE].orEmpty()
    val current = groups[Status.CURRENT].orEmpty()
    val available = groups[Status.NOT_INSTALLED].orEmpty()

    Column(Modifier.fillMaxSize().padding(top = insets.calculateTopPadding())) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Wordmark(Modifier.weight(1f))
            IconButton(onClick = onSettings) { Icon(painterResource(R.drawable.ic_settings), contentDescription = "Settings") }
        }
        val here = when (tab) { Tab.UPDATES -> emptyList(); Tab.MINE -> updates + current; Tab.MORE -> available; Tab.TOOLS -> emptyList() }
        val categories = here.groupingBy(::shelfOf).eachCount().entries.sortedWith(compareBy({ -it.value }, { it.key })).map { it.key }
        // A category can empty out, when its last app is installed or removed
        val chosen = filter?.takeIf { it in categories }
        val shown: (StoreApp) -> Boolean = { chosen == null || shelfOf(it) == chosen }
        if (categories.size > 1) Filters(categories, chosen, onFilter)
        PullToRefreshBox(isRefreshing = checking, onRefresh = { Store.check(force = true) }, modifier = Modifier.weight(1f)) {
            // Each tab keeps its own scroll position
            tabs.SaveableStateProvider("$tab $chosen") {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    problem?.let { item(key = "problem") { Text(it, color = MaterialTheme.colorScheme.error) } }
                    if (apps.isEmpty() && tab != Tab.TOOLS) item(key = "empty") {
                        Empty(if (checking) "Setting out the stall…" else "Nothing on the stall yet", "Pull down to check GitHub for your apps.")
                    } else when (tab) {
                        Tab.TOOLS -> toolsTab()
                        Tab.UPDATES -> updatesTab(updates, current, steps, installed, lastChecked, allowed, onOpen) { onTab(Tab.MINE) }
                        Tab.MINE -> {
                            if (updates.isEmpty() && current.isEmpty()) item(key = "none") {
                                Empty("None of your apps are on here yet", "Find them under Get more.")
                            }
                            items(updates.filter(shown), key = { it.repo }) { AppRow(it, Status.UPDATE, installed[it.packageName], steps[it.repo], allowed, onOpen) }
                            items(current.filter(shown), key = { it.repo }) { AppRow(it, Status.CURRENT, installed[it.packageName], steps[it.repo], allowed, onOpen) }
                        }
                        Tab.MORE -> {
                            if (available.isEmpty()) item(key = "lot") { Empty("You've got the lot", "New apps turn up here once they're on GitHub.") }
                            items(available.filter(shown), key = { it.repo }) { AppRow(it, Status.NOT_INSTALLED, null, steps[it.repo], allowed, onOpen) }
                        }
                    }
                }
            }
        }
        TabBar(tab, updates.size, insets.calculateBottomPadding(), onTab)
    }
}

private fun shelfOf(app: StoreApp) = categoryOf(app) ?: "Other"

@Composable
private fun Filters(categories: List<String>, chosen: String?, onChoose: (String?) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        (listOf<String?>(null) + categories).forEach { c ->
            FilterChip(
                selected = c == chosen,
                // Tapping the chosen one again goes back to everything
                onClick = { onChoose(if (c == chosen) null else c) },
                label = { Text(c ?: "All") },
                shape = CircleShape,
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer, labelColor = MaterialTheme.colorScheme.onSurface,
                    selectedContainerColor = Fluoro, selectedLabelColor = Ink,
                ),
                border = null,
            )
        }
    }
}

/** "knock", with "off" on a wonky price tag. */
@Composable
private fun Wordmark(modifier: Modifier = Modifier) {
    val style = MaterialTheme.typography.headlineLarge.copy(fontSize = 38.sp, lineHeight = 42.sp, letterSpacing = (-0.04).em)
    Row(
        modifier.clearAndSetSemantics { contentDescription = "Knock-Off"; heading() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("knock", style = style)
        Spacer(Modifier.width(8.dp))
        Text(
            "off", color = Ink, style = style,
            modifier = Modifier.rotate(-6f).clip(RoundedCornerShape(8.dp)).background(Fluoro).padding(start = 11.dp, end = 12.dp, bottom = 4.dp),
        )
    }
}

@Composable
private fun TabBar(tab: Tab, updates: Int, bottom: Dp, onTab: (Tab) -> Unit) {
    val on = if (isSystemInDarkTheme()) Fluoro else Ink
    val off = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = bottom + 6.dp).selectableGroup(),
    ) {
        Tab.entries.forEach { t ->
            val color = if (t == tab) on else off
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).selectable(t == tab, role = Role.Tab) { onTab(t) }.padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box {
                    Icon(painterResource(t.icon), contentDescription = null, tint = color)
                    if (t == Tab.UPDATES && updates > 0) Text(
                        "$updates", color = Ink, fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center,
                        modifier = Modifier.align(Alignment.TopEnd).offset(x = 12.dp, y = (-6).dp).clip(CircleShape).background(Pink)
                            .padding(horizontal = 6.dp),
                    )
                }
                Text(t.label, Modifier.padding(top = 3.dp), color = color, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

private fun LazyListScope.updatesTab(
    updates: List<StoreApp>, current: List<StoreApp>, steps: Map<String, Step>, installed: Map<String, String>,
    lastChecked: Long, allowed: Allowed, onOpen: (StoreApp) -> Unit, onMine: () -> Unit,
) {
    if (updates.isEmpty()) item(key = "done") {
        Empty(
            if (current.isEmpty()) "Nothing to update" else "All up to date",
            if (current.isEmpty()) "Install something from Get more." else "Nothing to do. Suspicious, isn't it?",
        )
    }
    updates.firstOrNull()?.let { app ->
        item(key = app.repo) { BigCard(app, installed[app.packageName], steps[app.repo], allowed, onOpen) }
    }
    items(updates.drop(1), key = { it.repo }) { SmallCard(it, installed[it.packageName], steps[it.repo], allowed, onOpen) }
    if (updates.size > 1) item(key = "all") {
        val waiting = updates.filter { steps[it.repo] == null || steps[it.repo] is Step.Failed }
        Button(
            onClick = { allowed { Store.updateAll() } }, enabled = waiting.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Fluoro, contentColor = Ink),
        ) {
            Text(
                "Update ${if (updates.size == 2) "both" else "all ${updates.size}"}, ${Shelf.megabytes(updates.sumOf { it.latest.apkSize })}",
                fontSize = 17.sp,
            )
        }
    }
    if (current.isNotEmpty()) item(key = "rest") {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Show my apps", onClick = onMine).padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.padding(end = 12.dp), horizontalArrangement = Arrangement.spacedBy((-8).dp)) {
                current.take(4).forEach { a -> Box(Modifier.clip(RoundedCornerShape(11.dp)).background(MaterialTheme.colorScheme.background).padding(2.dp)) {
                    AppIcon(a, installed[a.packageName], 34.dp)
                } }
            }
            Text(
                when {
                    updates.isEmpty() -> if (current.size == 1) "1 app" else "${current.size} apps"
                    current.size == 1 -> "${current[0].name} is up to date"
                    else -> "Your other ${current.size} apps are up to date"
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
    if (lastChecked > 0) item(key = "checked") {
        val ago = if (System.currentTimeMillis() - lastChecked < DateUtils.MINUTE_IN_MILLIS) "just now"
        else DateUtils.getRelativeTimeSpanString(lastChecked, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString().replaceFirstChar { it.lowercase() }
        Text("Checked $ago", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Empty(title: String, text: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(132.dp).clip(RoundedCornerShape(percent = 26)).background(Color(0xFF12B886))) {
            Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, modifier = Modifier.fillMaxSize().scale(1.5f))
        }
        Text(title, Modifier.padding(top = 20.dp), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text(
            text, Modifier.padding(top = 4.dp), textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge,
        )
    }
}

private fun versions(app: StoreApp, have: String?) = "${if (have == null || have == "0") "Unknown" else have} → ${app.latest.version}"

/** The category, as a small label in the app's colour. [onCard] swaps the colours round for coloured cards. */
@Composable
private fun CategoryLabel(app: StoreApp, modifier: Modifier = Modifier, onCard: Boolean = false) {
    val category = categoryOf(app) ?: return
    val accent = accentOf(app)
    Text(
        category, modifier.clip(RoundedCornerShape(7.dp)).background(if (onCard) accent.text else accent.back).padding(horizontal = 8.dp, vertical = 2.dp),
        color = if (onCard) accent.back else accent.text, style = MaterialTheme.typography.labelMedium, maxLines = 1,
    )
}

/** The first update: big, in the app's own colour, with what's new. */
@Composable
private fun BigCard(app: StoreApp, have: String?, step: Step?, allowed: Allowed, onOpen: (StoreApp) -> Unit) {
    val accent = accentOf(app)
    val changes by produceState(emptyList<String>(), app.repo, app.latest.tag, have) { value = Store.changes(app) }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(accent.back).clickable { onOpen(app) }.padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIcon(app, have, 104.dp)
            Spacer(Modifier.width(16.dp))
            Column {
                Text(app.name, color = accent.text, style = MaterialTheme.typography.headlineLarge, lineHeight = 34.sp, letterSpacing = (-0.03).em)
                CategoryLabel(app, Modifier.padding(top = 6.dp), onCard = true)
                if (app.description.isNotEmpty()) Text(
                    app.description, Modifier.padding(top = 6.dp), color = accent.text, style = MaterialTheme.typography.bodyLarge,
                    maxLines = 3, overflow = TextOverflow.Ellipsis, lineHeight = 21.sp,
                )
            }
        }
        HorizontalDivider(thickness = 2.dp, color = accent.text)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(versions(app, have), color = accent.text, style = MaterialTheme.typography.titleMedium)
            app.latest.notes.lineSequence().firstOrNull { it.isNotBlank() }?.let { Text(it, color = accent.text, maxLines = 3, overflow = TextOverflow.Ellipsis) }
            changes.take(3).forEach { Text("• $it", color = accent.text, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            if (changes.size > 3) Text("and ${changes.size - 3} more", color = accent.text, style = MaterialTheme.typography.bodyMedium)
        }
        if (step != null) StepLine(step, accent)
        MainButton(app, Status.UPDATE, step, allowed, Modifier.fillMaxWidth().heightIn(min = 54.dp), accent, withSize = true)
    }
}

@Composable
private fun SmallCard(app: StoreApp, have: String?, step: Step?, allowed: Allowed, onOpen: (StoreApp) -> Unit) {
    val accent = accentOf(app)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(accent.back).clickable { onOpen(app) }.padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(app, have, 60.dp)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(app.name, color = accent.text, style = MaterialTheme.typography.titleLarge, fontSize = 20.sp)
            if (step != null) StepLine(step, accent) else {
                CategoryLabel(app, Modifier.padding(vertical = 3.dp), onCard = true)
                if (app.description.isNotEmpty()) Text(
                    app.description, color = accent.text, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                Text(versions(app, have), color = accent.text, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
            }
        }
        MainButton(app, Status.UPDATE, step, allowed, accent = accent)
    }
}

@Composable
private fun AppRow(app: StoreApp, status: Status, have: String?, step: Step?, allowed: Allowed, onOpen: (StoreApp) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable { onOpen(app) }.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(app, have, 60.dp)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            val small = MaterialTheme.typography.bodyMedium
            val soft = MaterialTheme.colorScheme.onSurfaceVariant
            Text(app.name, style = MaterialTheme.typography.titleMedium, fontSize = 18.sp)
            Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CategoryLabel(app)
                if (status != Status.UPDATE) Text(have ?: app.latest.version, style = small, color = soft, maxLines = 1)
            }
            if (app.description.isNotEmpty()) {
                Text(app.description, maxLines = 3, overflow = TextOverflow.Ellipsis, style = small, color = soft)
            }
            if (step != null) StepLine(step)
            else if (status == Status.UPDATE) Text(versions(app, have), style = small, fontWeight = FontWeight.Bold)
        }
        MainButton(app, status, step, allowed)
    }
}

@Composable
private fun StepLine(step: Step, accent: Accent? = null) {
    val style = MaterialTheme.typography.bodyMedium
    val soft = accent?.text ?: MaterialTheme.colorScheme.onSurfaceVariant
    when (step) {
        Step.Queued -> Text("Waiting its turn", style = style, color = soft)
        is Step.Downloading -> Column {
            Text("Downloading ${(step.progress * 100).toInt()}%", style = style, color = soft)
            LinearProgressIndicator(
                progress = { step.progress }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                color = accent?.text ?: MaterialTheme.colorScheme.primary,
                trackColor = accent?.text?.copy(alpha = 0.25f) ?: MaterialTheme.colorScheme.surfaceVariant,
            )
        }
        Step.Installing -> Text("Installing…", style = style, color = soft)
        is Step.Note -> Text(step.text, style = style, color = soft)
        is Step.Confirm -> Text("Android wants you to confirm", style = style, color = soft)
        is Step.Failed -> Text(step.reason, style = style, color = accent?.text ?: MaterialTheme.colorScheme.error)
    }
}

/** The one button that matters for this app right now. [accent] is the card it sits on, if any. */
@Composable
private fun MainButton(
    app: StoreApp, status: Status, step: Step?, allowed: Allowed,
    modifier: Modifier = Modifier, accent: Accent? = null, withSize: Boolean = false,
) {
    val ctx = LocalContext.current
    val onCard = accent?.let { ButtonDefaults.buttonColors(containerColor = it.text, contentColor = if (it.text.red > 0.5f) Ink else Color.White) }
    val outline = accent?.let { ButtonDefaults.outlinedButtonColors(contentColor = it.text, disabledContentColor = it.text) }
        ?: ButtonDefaults.outlinedButtonColors()
    val size = if (withSize) ", ${Shelf.megabytes(app.latest.apkSize)}" else ""
    when {
        step is Step.Queued || step is Step.Downloading ->
            OutlinedButton(onClick = { Store.cancel(app) }, modifier = modifier, colors = outline) { Text("Cancel") }
        step is Step.Note -> OutlinedButton(onClick = {}, enabled = false, modifier = modifier, colors = outline) { Text("Working") }
        step is Step.Installing -> OutlinedButton(onClick = {}, enabled = false, modifier = modifier, colors = outline) { Text("Installing") }
        step is Step.Confirm ->
            Button(onClick = { Store.confirm.value = step.intent }, modifier = modifier, colors = onCard ?: ButtonDefaults.buttonColors()) { Text("Confirm") }
        status == Status.UPDATE -> Button(
            onClick = { allowed { Store.install(app) } }, modifier = modifier,
            colors = onCard ?: ButtonDefaults.buttonColors(containerColor = Fluoro, contentColor = Ink),
        ) { Text(if (step is Step.Failed) "Retry" else "Update$size") }
        status == Status.NOT_INSTALLED -> Button(
            onClick = { allowed { Store.install(app) } }, modifier = modifier,
            colors = onCard ?: ButtonDefaults.buttonColors(),
        ) { Text(if (step is Step.Failed) "Retry" else "Install$size") }
        app.repo == OWN_REPO -> Unit
        accent != null -> Button(onClick = { launch(ctx, app) }, modifier = modifier, colors = onCard ?: ButtonDefaults.buttonColors()) { Text("Open") }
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
        else -> {
            val accent = accentOf(app)
            Box(Modifier.size(size).clip(shape).background(accent.back), contentAlignment = Alignment.Center) {
                Text(app.name.take(1), color = accent.text, style = MaterialTheme.typography.headlineLarge, fontSize = (size.value * 0.5f).sp)
                if (app.iconUrl != null) AsyncImage(app.iconUrl, contentDescription = null, modifier = Modifier.fillMaxSize())
            }
        }
    }
}

/** The app's own opening animation, which plays when you open its page. Null for apps that don't have one here. */
private fun openingOf(app: StoreApp): Int? = when (app.repo) {
    OWN_REPO -> R.raw.opening_knock
    "Adios" -> R.raw.opening_adios
    "are-we-still-on" -> R.raw.opening_stillon
    "bants-android" -> R.raw.opening_bants
    "Burrow" -> R.raw.opening_burrow
    "dead-letter" -> R.raw.opening_dead
    "gig-calendar" -> R.raw.opening_earshot
    "Folio-For-Android" -> R.raw.opening_folio
    "Glimpse" -> R.raw.opening_glimpse
    "Natter" -> R.raw.opening_natter
    "PocketTool" -> R.raw.opening_pocket
    "Rudder" -> R.raw.opening_rudder
    "snippy" -> R.raw.opening_snippy
    "Sundial" -> R.raw.opening_sundial
    "Tinto---Photo-Image-Editor" -> R.raw.opening_tinto
    else -> null
}

/** Plays once, then holds on the logo and name. Tap to see it again. */
@Composable
private fun OpeningBanner(app: StoreApp, opening: Int) {
    AndroidView(
        factory = { OpeningView(it, crop = true).apply { load(opening) } },
        modifier = Modifier.fillMaxWidth().height(250.dp).semantics { contentDescription = app.name; heading() },
    )
}

@Composable
private fun Heading(text: String) =
    Text(text, Modifier.padding(top = 24.dp, bottom = 4.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge)

@Composable
private fun Details(app: StoreApp, allowed: Allowed, onBack: () -> Unit) {
    val installed by Store.installed.collectAsStateWithLifecycle()
    val steps by Store.steps.collectAsStateWithLifecycle()
    val have = app.packageName?.let { installed[it] }
    val status = Store.status(app, installed)
    val step = steps[app.repo]
    val ctx = LocalContext.current
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    val accent = accentOf(app)
    // Some apps use the commit as the release notes; don't say it twice
    val changes by produceState(emptyList<String>(), app.repo, app.latest.tag, have) {
        value = Store.changes(app).filterNot { it in app.latest.notes }
    }
    val insets = WindowInsets.safeDrawing.asPaddingValues()

    Column(
        Modifier.fillMaxSize().padding(top = insets.calculateTopPadding()).verticalScroll(rememberScrollState())
            .padding(bottom = insets.calculateBottomPadding()).padding(horizontal = 20.dp),
    ) {
        IconButton(onClick = onBack, modifier = Modifier.padding(vertical = 4.dp).offset(x = (-12).dp)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
        }
        val opening = openingOf(app)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(accent.back)) {
        if (opening != null) OpeningBanner(app, opening)
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            val version = when (status) {
                Status.UPDATE -> versions(app, have)
                Status.CURRENT -> "$have, up to date"
                Status.NOT_INSTALLED -> app.latest.version
            }
            if (opening != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CategoryLabel(app, onCard = true)
                Text(version, color = accent.text, style = MaterialTheme.typography.titleMedium)
            } else Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(app, have, 92.dp)
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(app.name, color = accent.text, style = MaterialTheme.typography.headlineLarge, lineHeight = 34.sp, letterSpacing = (-0.03).em)
                    Text(version, Modifier.padding(top = 4.dp), color = accent.text, style = MaterialTheme.typography.bodyLarge)
                    CategoryLabel(app, Modifier.padding(top = 6.dp), onCard = true)
                }
            }
            if (app.description.isNotEmpty()) Text(app.description, color = accent.text, style = MaterialTheme.typography.bodyLarge)
            if (step != null) StepLine(step, accent)
            MainButton(app, status, step, allowed, Modifier.fillMaxWidth().heightIn(min = 54.dp), accent, withSize = true)
            if (status == Status.UPDATE && step == null && app.repo != OWN_REPO) OutlinedButton(
                onClick = { launch(ctx, app) }, modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = accent.text),
            ) { Text("Open") }
        }
        }

        val notes = app.latest.notes
        if (notes.isNotEmpty() || changes.isNotEmpty()) {
            Heading("What's changed")
            if (notes.isNotEmpty()) Text(notes, Modifier.padding(vertical = 4.dp))
            changes.take(15).forEach { line ->
                Row(Modifier.padding(vertical = 4.dp)) {
                    Text("•", Modifier.width(16.dp), color = soft)
                    Text(line)
                }
            }
            if (changes.size > 15) Text("and ${changes.size - 15} more", Modifier.padding(start = 16.dp, top = 4.dp), color = soft)
        }

        Heading("Versions")
        app.releases.forEachIndexed { i, r ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(r.version, style = MaterialTheme.typography.titleMedium)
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
                    app.repo != OWN_REPO && (step == null || step is Step.Failed) ->
                        TextButton(onClick = { allowed { Store.goBack(app, r) } }) { Text("Go back") }
                }
            }
        }
        if (have != null && app.repo != OWN_REPO && app.releases.any { Shelf.isNewer(have, it.version) }) Text(
            if (Store.held(app)) "You went back on purpose, so Update all and overnight updates skip ${app.latest.version}."
            else "Going back keeps ${app.name}'s data. Android asks you to remove it, then to install the older one.",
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
    val token by Store.token.collectAsStateWithLifecycle()
    val allowance by Store.allowance.collectAsStateWithLifecycle()
    var typed by rememberSaveable { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onClose) {
        Column(Modifier.verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 24.dp).padding(bottom = 28.dp)) {
            Text("Settings", style = MaterialTheme.typography.titleLarge)
            com.wellsey.knockoff.SeasonalSetting()
            Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Tell me about new versions", style = MaterialTheme.typography.titleMedium)
                    Text("Checks GitHub every six hours or so", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.width(12.dp))
                Switch(checked = notify, onCheckedChange = { Store.setNotify(it) })
            }
            var opening by remember { mutableStateOf(Opening.isOn(ctx)) }
            Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Opening animation", style = MaterialTheme.typography.titleMedium)
                    Text("Plays when you open Knock-Off. App pages keep theirs.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.width(12.dp))
                Switch(checked = opening, onCheckedChange = { opening = it; Opening.setOn(ctx, it) })
            }
            OutlinedButton(
                onClick = { ctx.startActivity(Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(AndroidSettings.EXTRA_APP_PACKAGE, ctx.packageName)) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Android notification settings") }

            Text("GitHub token", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 24.dp))
            Text(
                if (token == null) "Optional. Without one, GitHub allows 60 checks an hour, shared by every phone on your Wi-Fi. With one it's 5,000. Make a fine-grained token with read-only access to public repositories: it can't change anything."
                else "Added. Knock-Off can check GitHub 5,000 times an hour.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            allowance?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp)) }
            if (token == null) {
                androidx.compose.material3.OutlinedTextField(
                    typed, { typed = it }, Modifier.fillMaxWidth().padding(top = 12.dp),
                    label = { Text("Paste your token") }, singleLine = true,
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                )
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { web(ctx, "https://github.com/settings/personal-access-tokens/new") }, modifier = Modifier.weight(1f)) { Text("Make one on GitHub") }
                    Button(onClick = { Store.setToken(typed); typed = "" }, enabled = typed.isNotBlank(), modifier = Modifier.weight(1f)) { Text("Save") }
                }
            } else {
                OutlinedButton(onClick = { Store.setToken(null) }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) { Text("Remove token") }
            }
        }
    }
}
