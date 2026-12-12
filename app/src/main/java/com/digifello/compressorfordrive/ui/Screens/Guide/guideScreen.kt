package com.digifello.compressorfordrive.ui.Screens.Guide

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** The full "how to use" page. The Main screen stays short and points here. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GuideScreen(onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("How to use") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Tap a topic to read the details.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            )

            GuideSection(
                "Most important: keep the screen open",
                "While compressing, keep this app open on screen and keep the phone charging.\n\n" +
                        "Android slows down apps that are in the background, and some phones almost stop them. " +
                        "An app on screen gets the full power of the phone, so it finishes much faster. " +
                        "The app keeps the screen on by itself while it works, so you can lay the phone down " +
                        "(turn the brightness down to save heat).\n\n" +
                        "Please do not press Home or switch to other apps, and do not remove the app from recent apps " +
                        "or force stop it. That can stop the compression.",
                startExpanded = true,
            )

            GuideSection(
                "Steps",
                "1. Allow access to your photos and videos.\n" +
                        "2. Choose the compression quality.\n" +
                        "3. Tap Scan this phone. The app lists what it found and estimates the space you will get back.\n" +
                        "4. Tick \"I have read the instructions\" and tap Start compression.\n" +
                        "5. Tap Allow when Android asks for permission to edit your files. This appears once per run.\n" +
                        "6. Keep the screen open until it says the run is finished."
            )

            GuideSection(
                "Compression quality",
                "Quality preserved: looks identical to the original. PNG images are shrunk with no loss at all. " +
                        "This frees the least space.\n\n" +
                        "Balanced (recommended): a slight loss that you are unlikely to notice. Good saving.\n\n" +
                        "Max storage: frees the most space, with a small drop in quality. Videos are capped at 1080p.\n\n" +
                        "Every result is checked against the original. A file that would look noticeably worse is left " +
                        "untouched."
            )

            GuideSection(
                "Photos only (faster)",
                "Photos take about a second each. Videos can take many minutes each, because every video has to be " +
                        "re-encoded on your phone. Tick \"Photos only\" to skip videos and finish much faster. " +
                        "You can compress videos in a separate run later."
            )

            GuideSection(
                "How a run works",
                "Photos are done first (a few at a time), then videos, smallest first. This way you see progress " +
                        "straight away and one huge video cannot hold up everything else.\n\n" +
                        "A file that takes far too long is skipped. A file that would not get smaller, or that fails " +
                        "the quality check, is skipped and left exactly as it was. The run always carries on with the " +
                        "next file."
            )

            GuideSection(
                "Many files: run it more than once",
                "Android allows only 2,000 files per permission request, so one run handles up to 2,000 files. " +
                        "If you have more, the app tells you how many runs you need. When a run finishes, tap Scan " +
                        "again and start the next one.\n\n" +
                        "Files that are already compressed are never taken again, so each run picks up new files. " +
                        "The app remembers them on this phone, and every compressed photo also carries a small tag " +
                        "inside the file, so it is still recognised after a reinstall. A file that could not be " +
                        "shrunk is also remembered and left alone. If you later choose a stronger level, files done " +
                        "at a lighter level can be compressed again."
            )

            GuideSection(
                "What is kept",
                "Your photos and videos keep the same name, album, and date. Original photo details such as the date " +
                        "taken, phone model, camera settings and location are kept inside the new file, so the photos " +
                        "stay in the same order in your gallery.\n\n" +
                        "Details that are stored inside videos may not all carry over, but the date shown in the " +
                        "gallery is kept."
            )

            GuideSection(
                "Please note",
                "The original is replaced by the smaller version. There is no backup and it cannot be undone. " +
                        "If a photo matters a lot, copy it elsewhere first.\n\n" +
                        "HDR videos, motion photos and files that are already small are skipped on purpose."
            )

            GuideSection(
                "Storage while it works",
                "For each file the app needs temporary space of about twice that file's size. Storage use goes up " +
                        "for a moment and then drops below where it started. Keep some free space, especially for " +
                        "large videos. Files that do not fit are skipped."
            )

            GuideSection(
                "Stopping and pausing",
                "Tap Stop on this app, or use Stop in the notification. Files already done stay compressed. " +
                        "If the battery gets low, the run pauses and continues from where it stopped when the " +
                        "battery recovers. If it was interrupted, scan and start again: finished files are skipped."
            )

            GuideSection(
                "If it is slow or stops",
                "Plug in the charger and keep the phone cool (remove the case).\n\n" +
                        "In your phone settings, open this app's Battery settings and choose Unrestricted. " +
                        "Turn on Autostart or Allow background activity if your phone has it.\n\n" +
                        "Many phones slow down or stop apps that are in the background. The most reliable way is to " +
                        "keep the app open on screen."
            )

            GuideSection(
                "Privacy",
                "The app works completely offline. It has no account and no internet permission. Everything is " +
                        "compressed on this phone and your files never leave it."
            )
        }
    }
}

/** A collapsible section: tap the title to show or hide the details. */
@Composable
private fun GuideSection(title: String, body: String, startExpanded: Boolean = false) {
    var expanded by rememberSaveable(title) { mutableStateOf(startExpanded) }
    val arrowRotation by animateFloatAsState(if (expanded) 180f else 0f, label = "arrow")

    OutlinedCard(modifier = Modifier.fillMaxWidth().animateContentSize()) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    Icons.Filled.KeyboardArrowDown,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.rotate(arrowRotation),
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    body.split("\n\n").forEach { paragraph ->
                        Text(
                            paragraph,
                            style = MaterialTheme.typography.bodyMedium,
                            lineHeight = MaterialTheme.typography.bodyMedium.lineHeight * 1.2f,
                        )
                    }
                }
            }
        }
    }
}