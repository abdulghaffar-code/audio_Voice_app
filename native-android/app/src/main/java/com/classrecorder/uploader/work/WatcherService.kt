package com.classrecorder.uploader.work

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.database.ContentObserver
import android.net.Uri
import android.os.*
import android.provider.DocumentsContract
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import android.Manifest
import android.content.pm.PackageManager
import com.classrecorder.uploader.R
import com.classrecorder.uploader.app
import com.classrecorder.uploader.data.QueueStatus
import com.classrecorder.uploader.ui.MainActivity
import kotlinx.coroutines.*
import java.io.File

class WatcherService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val observers = mutableListOf<FileObserver>()
    private var contentObserver: ContentObserver? = null
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("watcher", "Recording uploads", NotificationManager.IMPORTANCE_LOW))
        val initial = notification("Watching for class recordings", 0, 0)
        ServiceCompat.startForeground(this, 100, initial, if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0)
        scope.launch {
            app.dao.observe().collect { files ->
                val count = files.count { it.status != QueueStatus.UPLOADED }
                val current = files.firstOrNull { it.status == QueueStatus.UPLOADING }
                val progress = current?.let { (it.uploadedBytes * 100 / it.size.coerceAtLeast(1)).toInt() } ?: 0
                if (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(this@WatcherService, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
                    manager.notify(100, notification(current?.let { "${it.name} · $progress%" } ?: "Watching recordings · $count in queue", progress, count))
                }
            }
        }
        scope.launch {
            while (isActive) { delay(30_000); if (app.settings.value.watcherEnabled) Scheduler.scan(this@WatcherService) }
        }
        scope.launch {
            // Android 15+ shares a six-hour dataSync budget. End cleanly before it is exhausted.
            delay(5 * 60 * 60_000L + 50 * 60_000L)
            app.settings.update { it.copy(message = "Fast watcher rested to respect Android limits. Periodic scans and queued uploads continue. Open the app to restart it.") }
            stopSelf()
        }
    }
    private fun notification(text: String, progress: Int, count: Int): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return NotificationCompat.Builder(this, "watcher").setSmallIcon(R.drawable.ic_recorder)
            .setContentTitle("Class Recorder Uploader").setContentText(text).setSubText("$count recordings in queue")
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
            .apply { if (progress > 0) setProgress(100, progress, false) }.build()
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        clearObservers()
        if (!app.settings.value.watcherEnabled || app.settings.value.treeUri.isEmpty()) { stopSelf(); return START_NOT_STICKY }
        val tree = Uri.parse(app.settings.value.treeUri)
        // SAF providers are not filesystem paths. Observe provider changes and poll as fallback.
        contentObserver = object : ContentObserver(Handler(Looper.getMainLooper())) { override fun onChange(selfChange: Boolean) { Scheduler.scan(this@WatcherService) } }
        try { contentResolver.registerContentObserver(tree, true, requireNotNull(contentObserver)) } catch (_: SecurityException) { }
        watchFile(app.spool)
        // FileObserver is an optimization only if a local primary-storage path is genuinely readable.
        if (tree.authority == "com.android.externalstorage.documents") {
            val parts = DocumentsContract.getTreeDocumentId(tree).split(':', limit = 2)
            if (parts.size == 2 && parts[0] == "primary") {
                val root = Environment.getExternalStorageDirectory().canonicalFile
                val directory = File(root, parts[1]).canonicalFile
                if (directory.path.startsWith(root.path + File.separator) && directory.isDirectory && directory.canRead()) watchFile(directory)
            }
        }
        Scheduler.scan(this)
        return START_NOT_STICKY // Restarting a dataSync FGS from background is not universally allowed.
    }
    @Suppress("DEPRECATION") private fun watchFile(directory: File) {
        val observer = object : FileObserver(directory.path, CLOSE_WRITE or MOVED_TO or CREATE) {
            override fun onEvent(event: Int, path: String?) { if (path?.endsWith(".part") != true) Scheduler.scan(this@WatcherService) }
        }
        observer.startWatching(); observers.add(observer)
    }
    private fun clearObservers() {
        observers.forEach { it.stopWatching() }; observers.clear()
        contentObserver?.let { contentResolver.unregisterContentObserver(it) }; contentObserver = null
    }
    override fun onTimeout(startId: Int, fgsType: Int) { stopSelf() }
    override fun onDestroy() { clearObservers(); scope.cancel(); stopForeground(STOP_FOREGROUND_REMOVE); super.onDestroy() }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action in setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED)) {
            Scheduler.periodic(context); Scheduler.scan(context)
            // Do not start a dataSync foreground service from BOOT_COMPLETED on Android 15+.
        }
    }
}
