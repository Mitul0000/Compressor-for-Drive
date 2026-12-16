package com.digifello.compressorfordrive.ui.Screens.Home

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.layout.WindowInsets
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.digifello.compressorfordrive.ui.Core.CompressionLevel
import com.digifello.compressorfordrive.ui.Core.DeviceStorage
import com.digifello.compressorfordrive.ui.Core.KindSummary
import com.digifello.compressorfordrive.ui.Core.MAX_FILES_PER_RUN
import com.digifello.compressorfordrive.ui.Core.MediaAccess
import com.digifello.compressorfordrive.ui.Core.ScanResult
import com.digifello.compressorfordrive.ui.Core.estimatedSavedBytes
import com.digifello.compressorfordrive.ui.theme.CompressorForDriveTheme
import java.text.DateFormat
import java.util.Date

/** Public privacy policy page. Shown as a tappable link next to the "I have read the instructions" tick box. */
private const val PRIVACY_POLICY_URL = "https://storage-compressor.digifello.dev/"

@Composable
fun HomeScreen(vm: HomeViewModel, onOpenGuide: () -> Unit = {}) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirmStart by remember { mutableStateOf(false) }

    LifecycleResumeEffect(Unit) {
        vm.refreshAccess()
        onPauseOrDispose { }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { vm.refreshAccess() }

    // Android's one-time "allow this app to edit these files" prompt.
    val writeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { vm.onWriteResult(it.resultCode == Activity.RESULT_OK) }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { vm.requestWriteAccess() }

    LaunchedEffect(Unit) {
        vm.writeRequests.collect { writeLauncher.launch(IntentSenderRequest.Builder(it).build()) }
    }

    fun needsNotificationPermission() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED

    // While compressing, keep the screen on so the phone treats the app as the one in use. Apps on screen get
    // the full processor, apps in the background are slowed down by Android.
    val view = LocalView.current
    val running = state.phase == Phase.Running
    DisposableEffect(running) {
        view.keepScreenOn = running
        onDispose { view.keepScreenOn = false }
    }

    HomeContent(
        state = state,
        actions = Actions(
            onGrantAccess = { permissionLauncher.launch(MediaAccess.permissionsToRequest()) },
            onLevel = vm::setLevel,
            onPhotosOnly = vm::setPhotosOnly,
            onGuideRead = vm::setGuideRead,
            onOpenGuide = onOpenGuide,
            onScan = vm::scan,
            onStart = { confirmStart = true },
            onStop = vm::stop,
            onDismissError = vm::dismissError,
        ),
    )

    if (confirmStart) {
        AlertDialog(
            onDismissRequest = { confirmStart = false },
            title = { Text("Replace your originals?") },
            text = {
                Text(
                    "Each photo and video is replaced by a smaller version, keeping its name, date and album. " +
                            "Android will ask once for permission to edit the files. " +
                            "There is no backup, so this cannot be undone."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmStart = false
                    if (needsNotificationPermission()) notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else vm.requestWriteAccess()
                }) { Text("Continue") }
            },
            dismissButton = { TextButton(onClick = { confirmStart = false }) { Text("Cancel") } },
        )
    }
}

private class Actions(
    val onGrantAccess: () -> Unit,
    val onPhotosOnly: (Boolean) -> Unit,
    val onGuideRead: (Boolean) -> Unit,
    val onOpenGuide: () -> Unit,
    val onLevel: (CompressionLevel) -> Unit,
    val onScan: () -> Unit,
    val onStart: () -> Unit,
    val onStop: () -> Unit,
    val onDismissError: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeContent(state: HomeUiState, actions: Actions) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Storage Compressor") },
                actions = { TextButton(onClick = actions.onOpenGuide) { Text("How to use") } },
            )
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            state.error?.let { ErrorBanner(it, actions.onDismissError) }
            KeepOpenBanner()
            if (!state.hasAccess) AccessSection(actions.onGrantAccess)
            StorageSection(state)
            QualitySection(state, actions.onLevel)
            OptionsSection(state, actions.onPhotosOnly)
            ScanSection(state, actions.onScan)
            EstimateSection(state)
            ActionSection(state, actions.onStart, actions.onStop, actions.onGuideRead, actions.onOpenGuide)
            ResultSection(state)
        }
    }
}

@Composable
private fun KeepOpenBanner() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "Keep this screen open",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
                "Compression is much slower in the background. Keep the app open on screen while it works.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

@Composable
private fun AccessSection(onGrant: () -> Unit) {
    Section("Access") {
        Note("Needed to find your photos and videos. They stay on your phone.")
        Button(onClick = onGrant, modifier = Modifier.fillMaxWidth()) { Text("Allow access to photos and videos") }
    }
}

@Composable
private fun StorageSection(state: HomeUiState) {
    Section("Phone storage") {
        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val storage = state.storage
                if (storage == null || storage.total <= 0) {
                    Text("Unavailable")
                } else {
                    Text("${formatBytes(storage.used)} used of ${formatBytes(storage.total)}")
                    LinearProgressIndicator(
                        progress = { (storage.used.toFloat() / storage.total).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Note("${formatBytes(storage.free)} free")
                }
            }
        }
    }
}

@Composable
private fun QualitySection(state: HomeUiState, onLevel: (CompressionLevel) -> Unit) {
    Section("Compression quality") {
        LevelPicker(state.level, state.phase != Phase.Running, onLevel)
    }
}

/** The three quality options. Shared by the Main and Test screens. */
@Composable
internal fun LevelPicker(selected: CompressionLevel, enabled: Boolean, onLevel: (CompressionLevel) -> Unit) {
    Column(modifier = Modifier.selectableGroup().alpha(if (enabled) 1f else 0.5f)) {
        LevelOption(
            "Quality preserved",
            "Looks identical. Smallest saving.",
            CompressionLevel.PRESERVED, selected, enabled, onLevel,
        )
        LevelOption(
            "Balanced (recommended)",
            "Good saving, hard to notice.",
            CompressionLevel.BALANCED, selected, enabled, onLevel,
        )
        LevelOption(
            "Max storage",
            "Most space, small drop in quality.",
            CompressionLevel.MAX_SAVING, selected, enabled, onLevel,
        )
    }
}

@Composable
internal fun LevelOption(
    title: String,
    description: String,
    value: CompressionLevel,
    selected: CompressionLevel,
    enabled: Boolean,
    onSelect: (CompressionLevel) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = value == selected, enabled = enabled, role = Role.RadioButton) { onSelect(value) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = value == selected, onClick = null, enabled = enabled)
        Column(modifier = Modifier.padding(start = 12.dp)) {
            Text(title)
            Note(description)
        }
    }
}

@Composable
private fun OptionsSection(state: HomeUiState, onPhotosOnly: (Boolean) -> Unit) {
    val enabled = state.phase != Phase.Running
    Section("Options") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .alpha(if (enabled) 1f else 0.5f)
                .toggleable(value = state.photosOnly, enabled = enabled, role = Role.Checkbox, onValueChange = onPhotosOnly)
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = state.photosOnly, onCheckedChange = null, enabled = enabled)
            Text("Photos only (faster)", modifier = Modifier.padding(start = 12.dp))
        }
    }
}

@Composable
private fun ScanSection(state: HomeUiState, onScan: () -> Unit) {
    val canScan = state.hasAccess && state.phase != Phase.Scanning && state.phase != Phase.Running
    Section("Scan") {
        OutlinedButton(onClick = onScan, enabled = canScan, modifier = Modifier.fillMaxWidth()) { Text("Scan this phone") }
        if (state.phase == Phase.Scanning) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                Text("Scanning...")
            }
        }
        state.scan?.let { ScanTable(it) }
    }
}

@Composable
private fun ScanTable(scan: ScanResult) {
    Column {
        TableRow("File type", "Files", "Size", header = true)
        HorizontalDivider()
        TableRow("Photos and images", scan.photos)
        TableRow("Videos", scan.videos)
        TableRow("Skipped", scan.skipped)
    }
}

@Composable
private fun TableRow(label: String, summary: KindSummary) =
    TableRow(label, "%,d".format(summary.count), formatBytes(summary.bytes))

@Composable
private fun TableRow(a: String, b: String, c: String, header: Boolean = false) {
    val style = if (header) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyMedium
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(a, style = style, modifier = Modifier.weight(2f))
        Text(b, style = style, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
        Text(c, style = style, modifier = Modifier.weight(1.2f), textAlign = TextAlign.End)
    }
}

@Composable
private fun EstimateSection(state: HomeUiState) {
    val scan = state.scan ?: return
    val storage = state.storage ?: return
    if (state.phase != Phase.Scanned) return
    Section("Estimate") {
        if (scan.eligibleCount == 0) {
            Text("Nothing to compress.")
        } else {
            val saved = scan.estimatedSavedBytes(state.level)
            Text("Free space after compression: about ${formatBytes(storage.free + saved)} (${formatBytes(saved)} freed)")
            if (scan.eligibleCount > MAX_FILES_PER_RUN) {
                val runs = (scan.eligibleCount + MAX_FILES_PER_RUN - 1) / MAX_FILES_PER_RUN
                Text(
                    "${"%,d".format(scan.eligibleCount)} files found. Each run handles ${"%,d".format(MAX_FILES_PER_RUN)}, " +
                            "so run scan and compression $runs times to finish them all.",
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun ActionSection(
    state: HomeUiState,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onGuideRead: (Boolean) -> Unit,
    onOpenGuide: () -> Unit,
) {
    val ready = state.phase == Phase.Scanned && (state.scan?.eligibleCount ?: 0) > 0
    val idle = state.phase != Phase.Running
    val canStart = ready && state.guideRead
    var blockedMessage by remember { mutableStateOf<String?>(null) }
    Section("Compression") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .alpha(if (idle) 1f else 0.5f)
                    .toggleable(value = state.guideRead, enabled = idle, role = Role.Checkbox, onValueChange = onGuideRead)
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = state.guideRead, onCheckedChange = null, enabled = idle)
                AgreementText(modifier = Modifier.weight(1f).padding(start = 12.dp))
            }
            TextButton(onClick = onOpenGuide) { Text("Read") }
        }
        if (idle && !ready && state.phase != Phase.Scanning && state.phase != Phase.Scanned) {
            Text(
                "Tap \"Scan this phone\" first, then compress.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        // The button looks inactive until it can be used, but stays tappable so we can explain what is missing.
        Button(
            onClick = {
                if (canStart) {
                    onStart()
                } else {
                    blockedMessage = when {
                        state.phase == Phase.Scanning -> "The scan is still running. Please wait until it finishes, then tap Start compression."
                        state.phase != Phase.Scanned -> "Please tap \"Scan this phone\" first. The app needs to find your photos and videos before it can compress them."
                        (state.scan?.eligibleCount ?: 0) == 0 -> "There is nothing to compress right now."
                        else -> "Please tick \"I have read the instructions and agree to the Privacy Policy\" first, then tap Start compression."
                    }
                }
            },
            enabled = idle,
            colors = if (canStart) ButtonDefaults.buttonColors() else ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                contentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
            ),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Start compression") }

        if (state.phase == Phase.Running) {
            val p = state.progress
            if (p == null || p.total == 0) {
                Text("Waiting to start...")
            } else {
                LinearProgressIndicator(progress = { p.done.toFloat() / p.total }, modifier = Modifier.fillMaxWidth())
                if (state.paused) {
                    Text("Paused at ${p.done} of ${p.total} files")
                    Note("The battery is low. It carries on from where it stopped when the battery recovers.")
                } else {
                    Text("Processing ${p.done} of ${p.total} files")
                    if (p.current.isNotEmpty()) Note(p.current, maxLines = 1)
                    if (p.filePercent in 1..99) Note("Current file: ${p.filePercent}%")
                }
                Note("Freed so far: ${formatBytes(p.savedBytes)}")
            }
            TextButton(onClick = onStop) { Text("Stop") }
            Text("Keep this screen open until it finishes.", color = MaterialTheme.colorScheme.primary)
        }
    }

    blockedMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { blockedMessage = null },
            title = { Text("Not ready yet") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { blockedMessage = null }) { Text("OK") } },
        )
    }
}

/**
 * "I have read the instructions and agree to the Privacy Policy", with "Privacy Policy" as a tappable link.
 * Tapping the link opens the policy in the browser and does not change the tick box.
 */
@Composable
private fun AgreementText(modifier: Modifier = Modifier) {
    val uriHandler = LocalUriHandler.current
    val linkColor = MaterialTheme.colorScheme.primary
    val text = buildAnnotatedString {
        append("I have read the instructions and agree to the ")
        withLink(
            LinkAnnotation.Url(
                url = PRIVACY_POLICY_URL,
                styles = TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)),
            ) {
                // Never crash if the phone has no browser installed.
                try {
                    uriHandler.openUri(PRIVACY_POLICY_URL)
                } catch (_: Exception) {
                }
            }
        ) {
            append("Privacy Policy")
        }
    }
    Text(text, modifier = modifier)
}

@Composable
private fun ResultSection(state: HomeUiState) {
    val r = state.result ?: return
    if (state.phase != Phase.Done) return
    Section("Last run") {
        ResultRow("Files compressed", "%,d".format(r.compressed))
        ResultRow("Files skipped", "%,d".format(r.skipped))
        if (r.failed > 0) ResultRow("Files failed", "%,d".format(r.failed))
        if (r.usedBefore > 0) ResultRow("Storage used before", formatBytes(r.usedBefore))
        ResultRow("Storage used after", formatBytes(r.usedAfter))
        ResultRow("Space freed", formatBytes(r.savedBytes))
    }
}

@Composable
internal fun ResultRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label)
        Text(value)
    }
}

@Composable
internal fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        content()
    }
}

@Composable
internal fun Note(text: String, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE) {
    Text(
        text = text,
        modifier = modifier,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
internal fun ErrorBanner(message: String, onDismiss: () -> Unit) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
            TextButton(onClick = onDismiss) { Text("Dismiss") }
        }
    }
}

internal fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = listOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var i = -1
    do {
        value /= 1024
        i++
    } while (value >= 1024 && i < units.lastIndex)
    return "%.1f %s".format(value, units[i])
}

private val sampleStorage = DeviceStorage(total = 128L shl 30, free = 9L shl 30)
private val sampleScan = ScanResult(KindSummary(840, 5L shl 30), KindSummary(60, 4L shl 30), KindSummary(340, 2L shl 30))
private val noActions = Actions({}, {}, {}, {}, {}, {}, {}, {}, {})
@Preview(showBackground = true)
@Composable
private fun PreviewScanned() = CompressorForDriveTheme(dynamicColor = false) {
    HomeContent(
        HomeUiState(hasAccess = true, phase = Phase.Scanned, storage = sampleStorage, scan = sampleScan),
        noActions,
    )
}