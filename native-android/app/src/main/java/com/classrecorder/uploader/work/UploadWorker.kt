package com.classrecorder.uploader.work

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.classrecorder.uploader.app
import com.classrecorder.uploader.data.*
import com.classrecorder.uploader.drive.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import kotlin.coroutines.coroutineContext

class UploadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val app = applicationContext.app
        // Serial uploads avoid saturating slow connections and race-free UI progress.
        app.uploadMutex.withLock {
            var row = app.dao.get(inputData.getString("id") ?: return@withLock Result.failure()) ?: return@withLock Result.success()
            if (row.status == QueueStatus.UPLOADED) return@withLock Result.success()
            var token: String? = null
            try {
                checkConnection()
                val accessToken = app.drive.token()
                token = accessToken
                val identity = app.drive.identity(accessToken).first
                if (identity != app.settings.value.email || (row.ownerEmail != null && row.ownerEmail != identity)) {
                    throw DriveError(403, false, "This recording belongs to ${row.ownerEmail ?: app.settings.value.email}. Reconnect that Google account to retry.")
                }
                val folder = row.folderId ?: app.folderMutex.withLock {
                    app.settings.value.driveFolderId.ifEmpty {
                        app.drive.findOrCreatePath(accessToken, app.settings.value.destination).also { folderId ->
                            app.settings.update { it.copy(driveFolderId = folderId) }
                        }
                    }
                }
                row = row.copy(ownerEmail = identity, folderId = folder, status = QueueStatus.UPLOADING, error = null)
                app.dao.update(row)
                // Persist the generated ID before any request that can create a remote file.
                if (row.driveId == null) { row = row.copy(driveId = app.drive.generateId(accessToken)); app.dao.update(row) }
                val driveId = requireNotNull(row.driveId)
                if (app.drive.exists(accessToken, driveId, row.size)) { complete(row); return@withLock Result.success() }
                val file = File(row.localPath)
                if (!file.exists() || file.length() != row.size) throw DriveError(0, false, "The local queue copy is missing or damaged. Restore the original recording and scan it again.")
                var offset = 0L
                row.sessionUri?.let { session ->
                    try {
                        val status = app.drive.chunk(accessToken, session, row.size, 0, null)
                        if (status.complete) { complete(row); return@withLock Result.success() }
                        offset = status.offset
                    } catch (e: DriveError) {
                        if (e.code != 404 && e.code != 410) throw e
                        row = row.copy(sessionUri = null, uploadedBytes = 0); app.dao.update(row)
                    }
                }
                if (row.sessionUri == null) {
                    row = row.copy(sessionUri = app.drive.startSession(accessToken, driveId, row.name, folder, row.mimeType, row.size))
                    app.dao.update(row)
                }
                require(offset in 0..row.size) { "Drive returned an invalid upload offset." }
                val deadline = android.os.SystemClock.elapsedRealtime() + 7 * 60_000
                RandomAccessFile(file, "r").use { source ->
                    while (offset < row.size) {
                        coroutineContext.ensureActive(); checkConnection()
                        if (!app.settings.value.connected || app.settings.value.email != identity) throw AuthorizationNeeded()
                        if (android.os.SystemClock.elapsedRealtime() > deadline) {
                            app.dao.update(row.copy(status = QueueStatus.PENDING)); return@withLock Result.retry()
                        }
                        // 1 MiB is a multiple of Drive's 256 KiB chunk size, with bounded memory usage.
                        val data = ByteArray(minOf(1024L * 1024, row.size - offset).toInt())
                        source.seek(offset); source.readFully(data)
                        val result = app.drive.chunk(accessToken, requireNotNull(row.sessionUri), row.size, offset, data)
                        coroutineContext.ensureActive()
                        if (result.complete) { complete(row); return@withLock Result.success() }
                        if (result.offset <= offset || result.offset > row.size) throw IOException("Drive did not acknowledge the upload chunk. Will retry safely.")
                        offset = result.offset
                        row = row.copy(uploadedBytes = offset); app.dao.update(row)
                    }
                }
                // A successful final response is required; never infer completion from bytes sent.
                throw IOException("Waiting for Drive to confirm upload completion.")
            } catch (e: CancellationException) {
                withContext(NonCancellable) { app.dao.get(row.id)?.takeIf { it.status != QueueStatus.UPLOADED }?.let { app.dao.update(it.copy(status = QueueStatus.PENDING)) } }
                throw e
            } catch (e: Exception) {
                if (e is AuthorizationNeeded && token != null) runCatching { app.drive.invalidate(token) }
                val permanent = (e is AuthorizationNeeded && token == null) || (e is DriveError && !e.retryable && e.code != 409)
                app.dao.update(row.copy(status = if (permanent) QueueStatus.FAILED else QueueStatus.PENDING, error = e.message ?: "Upload interrupted. Will retry."))
                if (permanent) Result.failure() else Result.retry()
            }
        }
    }
    private fun checkConnection() {
        val app = applicationContext.app
        val manager = app.getSystemService(ConnectivityManager::class.java)
        val caps = manager.getNetworkCapabilities(manager.activeNetwork)
        if (caps == null || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) throw IOException("Offline. The upload will retry when connected.")
        if (app.settings.value.wifiOnly && !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) throw IOException("Waiting for Wi-Fi.")
    }
    private suspend fun complete(row: UploadRecord) {
        val app = applicationContext.app
        app.dao.update(row.copy(status = QueueStatus.UPLOADED, uploadedBytes = row.size, completedAt = System.currentTimeMillis(), sessionUri = null, error = null))
        File(row.localPath).delete() // Keep the history and source; reclaim only our completed queue copy.
    }
}
