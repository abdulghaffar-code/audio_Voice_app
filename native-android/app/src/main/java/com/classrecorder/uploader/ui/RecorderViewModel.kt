package com.classrecorder.uploader.ui

import android.app.Application
import android.content.Intent
import android.net.*
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkManager
import com.classrecorder.uploader.RecorderApp
import com.classrecorder.uploader.data.*
import com.classrecorder.uploader.drive.DriveFolder
import com.classrecorder.uploader.work.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.withLock

class RecorderViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as RecorderApp
    val settings = app.settings.flow
    val files = app.dao.observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val error = MutableStateFlow<String?>(null)
    val busy = MutableStateFlow(false)
    val folders = MutableStateFlow<List<DriveFolder>>(emptyList())
    val online = MutableStateFlow(false)
    private val network = app.getSystemService(ConnectivityManager::class.java)
    private fun refreshNetwork() { online.value = network.getNetworkCapabilities(network.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true }
    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) { refreshNetwork() }
        override fun onLost(network: Network) { refreshNetwork() }
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { refreshNetwork() }
    }
    init { network.registerDefaultNetworkCallback(callback); refreshNetwork(); Scheduler.scan(app) }
    override fun onCleared() { network.unregisterNetworkCallback(callback); super.onCleared() }
    private fun action(block: suspend () -> Unit) { viewModelScope.launch(Dispatchers.IO) {
        busy.value = true
        try { block() } catch (e: CancellationException) { throw e } catch (e: Exception) { error.value = e.message ?: "Something went wrong. Please try again." } finally { busy.value = false }
    } }
    fun connected(token: String) = action {
        val (email, name) = app.drive.identity(token)
        app.settings.update { it.copy(email = email, displayName = name, connected = true, driveFolderId = if (it.email == email) it.driveFolderId else "", message = "") }
        app.dao.unfinished().filter { it.ownerEmail == null || it.ownerEmail == email }.forEach { app.dao.retry(it.id) }
        Scheduler.pending(app); Scheduler.scan(app)
    }
    fun signOut() = action {
        app.settings.update { it.copy(connected = false, email = "", displayName = "", driveFolderId = "") }
        WorkManager.getInstance(app).cancelAllWorkByTag("uploads")
        CredentialManager.create(app).clearCredentialState(ClearCredentialStateRequest())
    }
    fun chooseTree(uri: Uri) = action {
        app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val root = DocumentFile.fromTreeUri(app, uri) ?: error("Could not open this folder.")
        check(root.canRead()) { "Read access was not granted. Choose a readable recordings folder." }
        app.stopService(Intent(app, WatcherService::class.java))
        app.settings.update { it.copy(treeUri = uri.toString(), folderName = root.name ?: uri.toString(), message = "") }
        // Keep older grants: already-discovered source references may still appear in history.
        Scheduler.scan(app)
    }
    fun wifi(value: Boolean) = action { app.settings.update { it.copy(wifiOnly = value) }; Scheduler.pending(app, replace = true) }
    fun watcher(value: Boolean) = action {
        app.settings.update { it.copy(watcherEnabled = value) }
        if (!value) app.stopService(Intent(app, WatcherService::class.java)) else Scheduler.scan(app)
    }
    fun extension(extension: String) = action {
        app.settings.update {
            val next = if (extension in it.extensions) it.extensions - extension else it.extensions + extension
            require(next.isNotEmpty()) { "Select at least one audio format." }
            it.copy(extensions = next)
        }
    }
    fun retry(id: String) = action { app.dao.retry(id); app.dao.get(id)?.let { Scheduler.upload(app, it, replace = true) } }
    fun scan() { Scheduler.scan(app); error.value = "Scan requested. New files enter the queue after remaining stable for 30 seconds." }
    fun loadFolders() = action { folders.value = app.drive.folders(app.drive.token()) }
    fun destination(path: String) = action {
        app.folderMutex.withLock {
            val id = app.drive.findOrCreatePath(app.drive.token(), path)
            app.settings.update { it.copy(destination = path.trim(), driveFolderId = id) }
        }
        Scheduler.pending(app)
    }
    fun selectFolder(folder: DriveFolder) = action {
        app.folderMutex.withLock { app.settings.update { it.copy(destination = folder.name, driveFolderId = folder.id) } }
        Scheduler.pending(app)
    }
}
