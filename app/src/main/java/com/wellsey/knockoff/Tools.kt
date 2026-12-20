package com.wellsey.knockoff

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

enum class Tool(val title: String, val blurb: String) {
    SEARCH("Search everything", "Contacts, texts, files, photos, PDFs, plans and more, in one go"),
    BACKUP("Backup", "Saves every app to your server, and puts it all back on a new phone"),
    LOOK("Look", "Light, dark and an accent colour for all your apps"),
    NIGHT("Overnight", "Backs up and updates while you're asleep"),
    PROBLEMS("Problems", "What went wrong when an app crashed"),
}

object Tools {
    val open = MutableStateFlow<Tool?>(null)
}

private fun whenText(t: Long): String = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(t))

/** The Toolbox tab. */
fun LazyListScope.toolsTab() {
    items(Tool.entries.toList(), key = { it.name }) { t ->
        val saved by Backups.lastSaved.collectAsStateWithLifecycle()
        val place by Backups.place.collectAsStateWithLifecycle()
        val problems by Problems.all.collectAsStateWithLifecycle()
        val night by Store.lastNight.collectAsStateWithLifecycle()
        val note = when (t) {
            Tool.BACKUP -> if (place == null) "Not set up yet" else if (saved > 0) "Last backup ${whenText(saved)}" else "No backup yet"
            Tool.PROBLEMS -> when (problems.size) { 0 -> "None lately"; 1 -> "1 problem"; else -> "${problems.size} problems" }
            Tool.NIGHT -> night?.let { "Last time: ${it.replaceFirstChar { c -> c.lowercase() }}" }
            else -> null
        }
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
                .clickable(role = Role.Button) { Tools.open.value = t }.padding(18.dp),
        ) {
            Text(t.title, style = MaterialTheme.typography.titleMedium, fontSize = 18.sp)
            Text(t.blurb, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (note != null) Text(
                note, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelLarge,
                color = if (t == Tool.PROBLEMS && problems.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
fun ToolScreen(tool: Tool, onBack: () -> Unit) {
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    Column(Modifier.fillMaxSize().padding(top = insets.calculateTopPadding()).imePadding()) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            Text(tool.title, Modifier.padding(start = 4.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        }
        val pad = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 28.dp + insets.calculateBottomPadding())
        when (tool) {
            Tool.SEARCH -> SearchTool(pad)
            Tool.BACKUP -> Scrolling(pad) { BackupTool() }
            Tool.LOOK -> Scrolling(pad) { LookTool() }
            Tool.NIGHT -> Scrolling(pad) { NightTool() }
            Tool.PROBLEMS -> ProblemsTool(pad)
        }
    }
}

@Composable
private fun Scrolling(pad: PaddingValues, content: @Composable () -> Unit) =
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(pad), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }

@Composable
private fun Soft(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Title(text: String) = Text(text, Modifier.padding(top = 12.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium)

@Composable
private fun Toggle(title: String, text: String, on: Boolean, enabled: Boolean = true, set: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(on, enabled, Role.Switch, set).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Soft(text)
    }
    Spacer(Modifier.width(12.dp))
    Switch(checked = on, onCheckedChange = null, enabled = enabled)
}

/** Installed apps that can't be reached yet because they need an update first. */
@Composable
private fun NotLinked() {
    val ctx = LocalContext.current
    val apps by Store.apps.collectAsStateWithLifecycle()
    val installed by Store.installed.collectAsStateWithLifecycle()
    val behind = remember(apps, installed) {
        apps.filter { it.packageName != null && it.packageName in installed && it.repo != OWN_REPO && it.repo != "gig-calendar" && !Link.has(ctx, it.packageName) }
    }
    if (behind.isNotEmpty()) Soft("Update ${behind.joinToString { it.name }} to include ${if (behind.size == 1) "it" else "them"}.")
}

// ---------- search ----------

@Composable
private fun SearchTool(pad: PaddingValues) {
    val ctx = LocalContext.current
    var text by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (text.isEmpty()) focus.requestFocus() }
    val results by produceState(emptyList<Pair<StoreApp, List<Found>>>(), text) {
        val q = text.trim()
        if (q.length < 2) { value = emptyList(); busy = false; return@produceState }
        delay(350)
        busy = true
        value = emptyList()
        // Each app answers in its own time, so show them as they come in
        coroutineScope {
            Store.apps.value.filter { a -> a.packageName != null && a.packageName in Store.installed.value && Link.has(ctx, a.packageName) }.forEach { app ->
                launch {
                    val found = async { Link.search(ctx, app.packageName!!, q) }.await()
                    if (found.isNotEmpty()) value = (value + (app to found)).sortedBy { it.first.name.lowercase() }
                }
            }
        }
        busy = false
    }
    Column {
        OutlinedTextField(
            text, { text = it }, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).focusRequester(focus),
            label = { Text("Search your apps") }, singleLine = true, shape = RoundedCornerShape(18.dp),
        )
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 24.dp))
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            results.forEach { (app, found) ->
                item(key = app.repo) {
                    Text(app.name, Modifier.padding(top = 14.dp, bottom = 4.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                }
                items(found) { f ->
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
                            .clickable { openHit(ctx, f) }.padding(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        Text(f.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val under = listOf(f.detail, if (f.time > 0) whenText(f.time) else "").filter { it.isNotBlank() }.joinToString(" · ")
                        if (under.isNotEmpty()) Text(
                            under, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (results.isEmpty() && !busy) item {
                if (text.trim().length < 2) {
                    Soft("Searches happen on your phone. Apps only find what you've already let them see.")
                    NotLinked()
                } else Soft("Nothing found for “${text.trim()}”.")
            }
        }
    }
}

private fun openHit(ctx: android.content.Context, f: Found) {
    try {
        if (android.os.Build.VERSION.SDK_INT >= 34) {
            val o = android.app.ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
            f.open.send(ctx, 0, null, null, null, null, o.toBundle())
        } else f.open.send()
    } catch (e: android.app.PendingIntent.CanceledException) {
        android.widget.Toast.makeText(ctx, "That's not there any more", android.widget.Toast.LENGTH_SHORT).show()
    }
}

// ---------- backup ----------

@Composable
private fun BackupTool() {
    val place by Backups.place.collectAsStateWithLifecycle()
    val doing by Backups.doing.collectAsStateWithLifecycle()
    val outcome by Backups.outcome.collectAsStateWithLifecycle()
    val failed by Backups.failed.collectAsStateWithLifecycle()
    val saved by Backups.lastSaved.collectAsStateWithLifecycle()
    val list by Backups.list.collectAsStateWithLifecycle()
    val opened by Backups.opened.collectAsStateWithLifecycle()
    var changing by rememberSaveable { mutableStateOf(false) }
    var forgetting by remember { mutableStateOf(false) }
    LaunchedEffect(place) { Backups.refreshList() }

    val p = place
    if (p == null || changing) {
        PlaceForm(p, doing != null) { changing = false }
        if (doing != null) Working(doing!!)
        outcome?.let { if (failed) Text(it, color = MaterialTheme.colorScheme.error) }
        return
    }

    Text(if (saved > 0) "Last backup ${whenText(saved)}" else "No backup yet", style = MaterialTheme.typography.titleMedium)
    Soft("Goes to ${p.share} on ${p.host}, locked with your passphrase. The last 14 are kept.")
    if (doing != null) Working(doing!!)
    else Button(onClick = { Backups.saveNow() }, modifier = Modifier.fillMaxWidth()) { Text("Back up now") }
    outcome?.let { Text(it, color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface) }
    NotLinked()
    Soft("Earshot keeps its settings in Chrome, so it isn't included. Big downloads and very large video projects are left out too. Photos, files, contacts and texts stay where they are on the phone.")

    Title("Put a backup back")
    when {
        list == null -> Soft("Looking on your server…")
        list!!.isEmpty() -> Soft("Nothing there yet.")
        else -> list!!.take(14).forEachIndexed { i, f ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(whenText(f.time))
                    Text(Shelf.megabytes(f.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { Backups.open(f) }, enabled = doing == null) { Text("Open") }
            }
        }
    }

    Title("Your server")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { changing = true }, enabled = doing == null) { Text("Change details") }
        OutlinedButton(
            onClick = { forgetting = true }, enabled = doing == null, colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
        ) { Text("Forget it") }
    }

    if (forgetting) AlertDialog(
        onDismissRequest = { forgetting = false },
        title = { Text("Forget your server?") },
        text = { Text("Backups stop. The ones already on your server stay there, and you can add it again with the same passphrase.") },
        confirmButton = { TextButton(onClick = { forgetting = false; Backups.forgetPlace() }) { Text("Forget it") } },
        dismissButton = { TextButton(onClick = { forgetting = false }) { Text("Cancel") } },
    )
    opened?.let { RestoreDialog(it) }
}

@Composable
private fun Working(text: String) = Column(Modifier.fillMaxWidth()) {
    Text(text)
    LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
}

@Composable
private fun PlaceForm(now: Place?, busy: Boolean, done: () -> Unit) {
    var host by rememberSaveable { mutableStateOf(now?.host.orEmpty()) }
    var share by rememberSaveable { mutableStateOf(now?.share.orEmpty()) }
    var user by rememberSaveable { mutableStateOf(now?.user.orEmpty()) }
    // Passwords aren't kept if Android closes the app, so they're never written down unlocked
    var password by remember { mutableStateOf(now?.password.orEmpty()) }
    var passphrase by remember { mutableStateOf(now?.passphrase.orEmpty()) }
    Soft("Knock-Off saves all your apps' settings and sign-ins to a shared folder on your Unraid server.")
    val wide = Modifier.fillMaxWidth()
    OutlinedTextField(host, { host = it }, wide, label = { Text("Server address") }, placeholder = { Text("192.168.1.10 or tower") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
    OutlinedTextField(share, { share = it }, wide, label = { Text("Shared folder") }, placeholder = { Text("backups") }, singleLine = true)
    OutlinedTextField(user, { user = it }, wide, label = { Text("Username") }, singleLine = true)
    OutlinedTextField(password, { password = it }, wide, label = { Text("Password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
    OutlinedTextField(passphrase, { passphrase = it }, wide, label = { Text("Backup passphrase") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), supportingText = { Text("At least 8 characters. You make this up.") })
    Text(
        "Write the passphrase down somewhere that isn't this phone. You'll need it on a new phone, and nobody can open your backups without it.",
        style = MaterialTheme.typography.bodyMedium,
    )
    Button(
        onClick = { Backups.setPlace(Place(host.trim(), share.trim(), user.trim(), password, passphrase)) { if (it) done() } },
        enabled = !busy && host.isNotBlank() && share.isNotBlank() && passphrase.length >= 8, modifier = wide,
    ) { Text("Connect") }
    if (now != null) TextButton(onClick = done, modifier = wide) { Text("Cancel") }
}

@Composable
private fun RestoreDialog(o: Opened) {
    val installed by Store.installed.collectAsStateWithLifecycle()
    var chosen by remember(o) { mutableStateOf(o.apps.map { it.pkg }.toSet()) }
    AlertDialog(
        onDismissRequest = { Backups.opened.value = null },
        title = { Text("Put back ${whenText(o.made)}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("From ${o.phone.ifEmpty { "your phone" }}. This replaces each app's settings with the ones in the backup.", Modifier.padding(bottom = 8.dp))
                o.apps.forEach { a ->
                    Row(
                        Modifier.fillMaxWidth().toggleable(a.pkg in chosen, role = Role.Checkbox) { chosen = if (it) chosen + a.pkg else chosen - a.pkg }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(a.pkg in chosen, onCheckedChange = null)
                        Column(Modifier.padding(start = 12.dp)) {
                            Text(a.name)
                            if (a.pkg !in installed) Text("Installs it first", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { Backups.opened.value = null; Backups.restore(o, chosen) }, enabled = chosen.isNotEmpty()) { Text("Put back") } },
        dismissButton = { TextButton(onClick = { Backups.opened.value = null }) { Text("Cancel") } },
    )
}

// ---------- look ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LookTool() {
    val mode by Look.mode.collectAsStateWithLifecycle()
    val accent by Look.accent.collectAsStateWithLifecycle()
    val missed by Look.missed.collectAsStateWithLifecycle()
    Title("Light or dark")
    Look.modes.forEachIndexed { i, name ->
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .background(if (mode == i) Fluoro else MaterialTheme.colorScheme.surfaceContainer)
                .selectable(mode == i, role = Role.RadioButton) { Look.set(m = i) }.padding(16.dp),
        ) { Text(name, color = if (mode == i) Ink else MaterialTheme.colorScheme.onSurface) }
    }
    Title("Accent colour")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Look.accents.forEach { (name, c) ->
            val on = accent == c
            Box(
                Modifier.size(52.dp).clip(CircleShape).background(if (c == 0) MaterialTheme.colorScheme.surfaceContainer else Color(c))
                    .border(if (on) 4.dp else 1.dp, if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant, CircleShape)
                    .selectable(on, role = Role.RadioButton) { Look.set(a = c) }.semantics { contentDescription = name },
                contentAlignment = Alignment.Center,
            ) { if (c == 0) Text("Own", style = MaterialTheme.typography.labelMedium) }
        }
    }
    Soft(Look.accents.first { it.second == accent }.first)
    if (missed.isNotEmpty()) Soft("Couldn't reach ${missed.joinToString()}. Knock-Off tries again when you next update an app or pick a look.")
    NotLinked()
    Soft("Ad-iós, Tinto and Snippy are always dark. Tinto, Snippy, PocketTool and Earshot keep their own colours.")
}

// ---------- overnight ----------

@Composable
private fun NightTool() {
    val updates by Store.nightUpdates.collectAsStateWithLifecycle()
    val backups by Store.nightBackups.collectAsStateWithLifecycle()
    val place by Backups.place.collectAsStateWithLifecycle()
    val last by Store.lastNight.collectAsStateWithLifecycle()
    Soft("Between 1am and 7am, when your phone is charging, on Wi-Fi and not being used.")
    Toggle("Back up", if (place == null) "Set up Backup first" else "Before any updates, so there's always a copy from the night before", backups && place != null, place != null) { Store.setNight(backups = it) }
    Toggle("Install updates", "Only for apps that Knock-Off installed. Android asks you about the rest, so they wait for you.", updates) { Store.setNight(updates = it) }
    last?.let { Title("Last time"); Text(it) }
    Soft("If nothing happens overnight, let Knock-Off run in the background: in your phone's settings, find Knock-Off, then its battery settings.")
}

// ---------- problems ----------

@Composable
private fun ProblemsTool(pad: PaddingValues) {
    val all by Problems.all.collectAsStateWithLifecycle()
    val looking by Problems.looking.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    var open by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(Unit) { Problems.refresh() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = pad, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            if (looking && all.isEmpty()) Soft("Asking your apps…")
            else if (all.isEmpty()) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Text("No problems lately", style = MaterialTheme.typography.titleMedium); NotLinked() }
            else Soft("Copy a report and paste it to Claude to get it fixed. Reports stay on your phone until you copy one.")
        }
        items(all) { p ->
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer).clickable { open = if (open == p.time) null else p.time }.padding(16.dp)) {
                Text("${p.app.name} ${p.version}".trim(), style = MaterialTheme.typography.titleMedium)
                Soft("${p.what} · ${whenText(p.time)}")
                Text(p.summary, Modifier.padding(top = 6.dp), maxLines = if (open == p.time) 12 else 2, overflow = TextOverflow.Ellipsis)
                if (open == p.time && p.trace.isNotBlank()) Text(
                    p.trace.take(3000), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp,
                )
                Button(onClick = { clipboard.setText(AnnotatedString(p.report)) }, modifier = Modifier.padding(top = 10.dp)) { Text("Copy report") }
            }
        }
        if (all.isNotEmpty()) item { OutlinedButton(onClick = { Problems.clear() }, modifier = Modifier.fillMaxWidth()) { Text("Clear all") } }
    }
}
