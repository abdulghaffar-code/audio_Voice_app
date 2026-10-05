package com.classrecorder.uploader.work

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.classrecorder.uploader.app
import com.classrecorder.uploader.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.coroutines.coroutineContext

class ScanWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val app = applicationContext.app
        app.scanMutex.withLock {
            try {
                Scheduler.pending(app)
                val settings = app.settings.value
                if (!settings.watcherEnabled || settings.treeUri.isEmpty()) return@withLock Result.success()
                val root = DocumentFile.fromTreeUri(app, Uri.parse(settings.treeUri))
                    ?: throw IOException("Folder is unavailable. Select your recordings folder again.")
                if (!root.exists() || !root.canRead()) throw SecurityException("Folder access was removed. Select your recordings folder again in Settings.")
                var needsSettling = false
                for (document in root.listFiles()) {
                    coroutineContext.ensureActive()
                    if (!document.isFile) continue
                    val name = document.name ?: continue
                    val ext = name.substringAfterLast('.', "").lowercase()
                    if (ext !in settings.extensions) continue
                    val uri = document.uri.toString(); val size = document.length(); val modified = document.lastModified()
                    if (size <= 0) continue
                    val id = fingerprint(uri, size, modified)
                    if (app.dao.get(id) != null) continue
                    val observed = app.dao.observed(uri)
                    val now = System.currentTimeMillis()
                    if (observed == null || observed.size != size || observed.modified != modified) {
                        app.dao.observeFile(ObservedFile(uri, size, modified, now)); needsSettling = true; continue
                    }
                    if (now - observed.stableSince < 30_000 || (modified > 0 && now - modified < 30_000)) { needsSettling = true; continue }
                    if (app.spool.usableSpace < size + 32L * 1024 * 1024) throw IOException("Not enough device storage to safely queue $name. Free space and scan again.")
                    val temporary = File(app.spool, "$id.part"); val snapshot = File(app.spool, "$id.audio")
                    try {
                        val input = app.contentResolver.openInputStream(document.uri) ?: throw IOException("Cannot open $name")
                        input.use { source -> temporary.outputStream().use { output ->
                            val buffer = ByteArray(256 * 1024)
                            while (true) { coroutineContext.ensureActive(); val count = source.read(buffer); if (count < 0) break; output.write(buffer, 0, count) }
                            output.fd.sync()
                        } }
                        if (temporary.length() != size || document.length() != size || document.lastModified() != modified) {
                            app.dao.observeFile(ObservedFile(uri, document.length(), document.lastModified(), now)); needsSettling = true; continue
                        }
                        if (!temporary.renameTo(snapshot)) throw IOException("Could not save the queued recording.")
                        val mime = when (ext) { "mp3" -> "audio/mpeg"; "wav" -> "audio/wav"; "aac" -> "audio/aac"; else -> "audio/mp4" }
                        val row = UploadRecord(id, uri, name, size, modified, snapshot.absolutePath, mime)
                        app.dao.insert(row)
                        Scheduler.upload(app, row)
                    } finally { temporary.delete() }
                }
                if (needsSettling) Scheduler.scan(app, delayed = true)
                app.settings.update { it.copy(lastScan = System.currentTimeMillis(), message = "") }
                Result.success()
            } catch (e: kotlinx.coroutines.CancellationException) { throw e
            } catch (e: Exception) {
                app.settings.update { it.copy(message = e.message ?: "Could not scan the recordings folder.") }
                if (e is SecurityException) Result.failure() else Result.retry()
            }
        }
    }
}
