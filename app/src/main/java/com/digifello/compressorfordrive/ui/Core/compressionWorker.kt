package com.digifello.compressorfordrive.ui.Core

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ForegroundInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.digifello.compressorfordrive.MainActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/** Compresses the queued photos and videos on the phone. Fully offline. */
class CompressionWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    private enum class Kind { COMPRESSED, SKIPPED, FAILED }

    private class FileResult(val kind: Kind, val saved: Long = 0, val needsPermission: Boolean = false)

    private var done = 0
    private var compressed = 0
    private var skipped = 0
    private var failed = 0
    private var saved = 0L
    private var filePercent = 0
    private var totalFiles = 0
    private var usedBefore = 0L

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val level = AppSettings(ctx).level
        val before = inputData.getLong(KEY_BEFORE, 0L)

        if (!MediaAccess.hasAccess(ctx)) {
            return Result.failure(output(0, before, "Allow access to photos and videos first."))
        }
        try { setForeground(foregroundInfo(0, 0)) } catch (_: Exception) { }

        val keys = QueueFile.read(ctx)
        val total = keys.size
        totalFiles = total
        usedBefore = before
        val scanner = LocalScanner(ctx)
        val store = ProcessedStore.forApp(ctx)
        val writer = MediaWriter(ctx)
        val compressor = Compressor(ctx)

        val workDir = File(ctx.cacheDir, "compress").apply {
            deleteRecursively()
            mkdirs()
        }

        // Keep the processor awake while the screen is off, otherwise the phone can pause a long
        // encode for hours. Released as soon as the job ends or is stopped.
        val wakeLock = (ctx.getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "StorageCompressor:run")
            .apply { setReferenceCounted(false); acquire(WAKE_LOCK_MAX_MS) }

        val mutex = Mutex()
        val permissionDenied = AtomicBoolean(false)

        // Photos run a few at a time (each one is mostly waiting on the processor, so this is much
        // faster). Very large photos take every slot so that memory is never overloaded. Videos always run
        // one at a time, after the photos.
        val cores = Runtime.getRuntime().availableProcessors()
        val maxMb = Runtime.getRuntime().maxMemory() / (1024 * 1024)
        val parallel = when {
            cores < 4 || maxMb < 192 -> 1
            maxMb >= 400 && cores >= 6 -> 3
            else -> 2
        }
        val slots = Semaphore(parallel)
        val bigGate = Mutex()

        suspend fun finish(result: FileResult, name: String, showName: Boolean) = mutex.withLock {
            when (result.kind) {
                Kind.COMPRESSED -> { compressed++; saved += result.saved }
                Kind.SKIPPED -> skipped++
                Kind.FAILED -> failed++
            }
            done++
            if (showName || done % 5 == 0) report(total, name, before)
        }

        suspend fun runFile(media: LocalMedia): FileResult = try {
            processFile(media, level, store, writer, compressor, workDir)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            FileResult(Kind.FAILED, needsPermission = true)
        } catch (e: OutOfMemoryError) {
            FileResult(Kind.FAILED) // this file is too heavy for the phone: skip it and carry on
        } catch (e: Exception) {
            FileResult(Kind.FAILED)
        }

        suspend fun processKey(key: String) {
            if (permissionDenied.get()) return
            val media = try {
                QueueFile.parse(key)?.let { (isVideo, id) -> scanner.get(isVideo, id) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }

            // Already handled by an earlier attempt of this job (for example the phone stopped the job
            // when the app was closed and it restarted): carry on from where it stopped, do not redo it.
            if (media != null && !store.shouldProcess(media, level)) {
                mutex.withLock {
                    done++
                    if (done % 20 == 0) report(total, "", before)
                }
                return
            }
            if (media == null) { // deleted or changed since the scan
                finish(FileResult(Kind.SKIPPED), "", false)
                return
            }

            val result = if (media.isVideo) {
                filePercent = 0
                mutex.withLock { report(total, media.name, before) }
                runFile(media)
            } else {
                val heavy = media.size >= HEAVY_PHOTO_BYTES ||
                        (media.mime == "image/png" && media.size >= HEAVY_PNG_BYTES)
                if (!heavy) {
                    slots.withPermit { runFile(media) }
                } else {
                    bigGate.withLock {
                        repeat(parallel) { slots.acquire() }
                        try { runFile(media) } finally { repeat(parallel) { slots.release() } }
                    }
                }
            }
            if (result.needsPermission) {
                permissionDenied.set(true)
                return
            }
            // A file that could not be shrunk, or failed, only adds to the count: the run carries on.
            // A failed file is remembered too, so it does not take a place in the next run again.
            if (result.kind == Kind.FAILED) store.markSkipped(media, level)
            finish(result, media.name, media.isVideo)
        }

        try {
            val photoKeys = keys.filter { QueueFile.parse(it)?.first != true }
            val videoKeys = keys.filter { QueueFile.parse(it)?.first == true }

            coroutineScope {
                for (key in photoKeys) launch(Dispatchers.IO) { processKey(key) }
            }
            for (key in videoKeys) {
                if (permissionDenied.get()) break
                processKey(key)
            }
        } finally {
            runCatching { if (wakeLock.isHeld) wakeLock.release() }
            workDir.deleteRecursively()
        }
        if (permissionDenied.get()) {
            return Result.failure(
                output(total, before, "Permission to edit files was not granted. Start again and tap Allow.")
            )
        }
        return Result.success(output(total, before, null))
    }

    private suspend fun processFile(
        media: LocalMedia,
        level: CompressionLevel,
        store: ProcessedStore,
        writer: MediaWriter,
        compressor: Compressor,
        workDir: File,
    ): FileResult {
        if (workDir.usableSpace < media.size * 2 + MIN_FREE_BYTES) return FileResult(Kind.SKIPPED)

        val input = File(workDir, "in_${media.key}")
        try {
            if (!writer.copyOriginal(media, input)) return FileResult(Kind.FAILED)

            // A file that takes far too long is skipped, so one problem file cannot block the whole run.
            val limit = if (media.isVideo) VIDEO_TIMEOUT_MS else IMAGE_TIMEOUT_MS
            val outcome = withTimeoutOrNull(limit) {
                compressor.compress(input, media.name, media.mime, level, workDir) { fraction ->
                    val percent = (fraction * 100).toInt().coerceIn(0, 100)
                    if (percent != filePercent) {
                        filePercent = percent
                        setProgressAsync(output(totalFiles, usedBefore, null, media.name))
                    }
                }
            } ?: CompressionOutcome.Skipped("Took too long")
            when (outcome) {
                is CompressionOutcome.Skipped -> {
                    store.markSkipped(media, level)
                    return FileResult(Kind.SKIPPED)
                }
                is CompressionOutcome.Success -> try {
                    // `input` is the untouched original: it is the backup if the write fails.
                    writer.replace(media, outcome.file, input)
                    store.markCompressed(media, outcome.newSize, level)
                    return FileResult(Kind.COMPRESSED, (media.size - outcome.newSize).coerceAtLeast(0))
                } finally {
                    outcome.file.delete()
                }
            }
        } finally {
            input.delete()
        }
    }

    private suspend fun report(total: Int, current: String, before: Long) {
        setProgress(output(total, before, null, current))
        try { setForeground(foregroundInfo(done, total)) } catch (_: Exception) { }
    }

    private fun output(total: Int, before: Long, error: String?, current: String = ""): Data =
        workDataOf(
            KEY_DONE to done, KEY_TOTAL to total, KEY_CURRENT to current,
            KEY_COMPRESSED to compressed, KEY_SKIPPED to skipped, KEY_FAILED to failed,
            KEY_SAVED to saved, KEY_BEFORE to before, KEY_ERROR to (error ?: ""),
            KEY_FILE_PERCENT to filePercent,
        )

    private fun foregroundInfo(done: Int, total: Int): ForegroundInfo {
        val ctx = applicationContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Compression", NotificationManager.IMPORTANCE_LOW)
            ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val openApp = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val stop = WorkManager.getInstance(ctx).createCancelPendingIntent(id)
        val notification = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Compressing your files")
            .setContentText(if (total > 0) "$done of $total files. Keep the app open for best speed." else "Preparing")
            .setProgress(total, done, total == 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp)
            .addAction(0, "Stop", stop)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val WORK_NAME = "compress_local"
        const val KEY_BEFORE = "before"
        const val KEY_DONE = "done"
        const val KEY_TOTAL = "total"
        const val KEY_CURRENT = "current"
        const val KEY_COMPRESSED = "compressed"
        const val KEY_SKIPPED = "skipped"
        const val KEY_FAILED = "failed"
        const val KEY_SAVED = "saved"
        const val KEY_ERROR = "error"
        const val KEY_FILE_PERCENT = "filePercent"

        private const val CHANNEL_ID = "compression"
        private const val NOTIFICATION_ID = 1001
        private const val MIN_FREE_BYTES = 100L * 1024 * 1024
        private const val HEAVY_PHOTO_BYTES = 8L * 1024 * 1024
        private const val HEAVY_PNG_BYTES = 3L * 1024 * 1024
        private const val IMAGE_TIMEOUT_MS = 3L * 60 * 1000
        private const val VIDEO_TIMEOUT_MS = 30L * 60 * 1000
        private const val WAKE_LOCK_MAX_MS = 12L * 60 * 60 * 1000
    }
}