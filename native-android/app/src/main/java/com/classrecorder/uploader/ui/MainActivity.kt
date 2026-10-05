package com.classrecorder.uploader.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.classrecorder.uploader.app
import com.classrecorder.uploader.data.*
import com.classrecorder.uploader.work.WatcherService
import com.google.android.gms.auth.api.identity.Identity
import java.text.DateFormat
import java.util.Date

private val Orange = Color(0xFFE9854B)
private val Ink = Color(0xFF242A34)
private val Muted = Color(0xFF858B95)
private val Border = Color(0xFFE9EBEF)
private val WhiteTheme = lightColorScheme(primary = Orange, onPrimary = Color.White,
    background = Color(0xFFFBFCFD), surface = Color.White, onSurface = Ink,
    secondary = Color(0xFF62836B), surfaceVariant = Color(0xFFF7F5F1), onSurfaceVariant = Muted)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); enableEdgeToEdge()
        setContent { MaterialTheme(colorScheme = WhiteTheme) { RecorderScreen() } }
    }
    private fun startWatcher(vm: RecorderViewModel) {
        if (!app.settings.value.watcherEnabled || app.settings.value.treeUri.isBlank()) return
        try { ContextCompat.startForegroundService(this, Intent(this, WatcherService::class.java)) }
        catch (e: Exception) { vm.error.value = "Fast watcher could not start: ${e.message}. Scheduled scans remain active." }
    }
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable private fun RecorderScreen(vm: RecorderViewModel = viewModel()) {
        val settings by vm.settings.collectAsStateWithLifecycle()
        val files by vm.files.collectAsStateWithLifecycle()
        val online by vm.online.collectAsStateWithLifecycle()
        val error by vm.error.collectAsStateWithLifecycle()
        val busy by vm.busy.collectAsStateWithLifecycle()
        val folders by vm.folders.collectAsStateWithLifecycle()
        var tab by rememberSaveable { mutableIntStateOf(0) }
        var search by rememberSaveable { mutableStateOf("") }
        var filter by rememberSaveable { mutableStateOf("All") }
        var folderDialog by remember { mutableStateOf(false) }
        var path by rememberSaveable { mutableStateOf("Classes/Inbox") }
        var selected by remember { mutableStateOf<UploadRecord?>(null) }
        val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) vm.error.value = "Notifications are disabled. You can enable them in Android Settings to see watcher and upload progress."
            startWatcher(vm)
        }
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> uri?.let { vm.chooseTree(it) } }
        val authorization = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            if (result.resultCode == RESULT_OK && result.data != null) {
                try { val auth = Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(result.data!!)
                    auth.accessToken?.let(vm::connected) ?: run { vm.error.value = "Google returned no access token. Please reconnect." }
                } catch (e: Exception) { vm.error.value = "Could not connect to Google Drive: ${e.message}" }
            } else vm.error.value = "Google sign-in was cancelled. Your recordings remain safely queued."
        }
        fun connect() {
            Identity.getAuthorizationClient(this).authorize(app.drive.authorizationRequest(settings.email))
                .addOnSuccessListener { result ->
                    if (result.hasResolution()) authorization.launch(IntentSenderRequest.Builder(requireNotNull(result.pendingIntent).intentSender).build())
                    else result.accessToken?.let(vm::connected)
                }.addOnFailureListener { vm.error.value = "Google sign-in failed: ${it.message}. Check the OAuth package name and signing SHA-1." }
        }
        LaunchedEffect(settings.treeUri, settings.watcherEnabled) {
            if (settings.treeUri.isNotEmpty() && settings.watcherEnabled) {
                if (Build.VERSION.SDK_INT >= 33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS) else startWatcher(vm)
            }
        }
        val snackbar = remember { SnackbarHostState() }
        LaunchedEffect(error) { error?.let { snackbar.showSnackbar(it); vm.error.value = null } }
        Scaffold(snackbarHost = { SnackbarHost(snackbar) }, topBar = {
            TopAppBar(title = { Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Outlined.GraphicEq, null, tint = Orange)
                Column { Text("Class Recorder", fontWeight = FontWeight.Bold, fontSize = 18.sp); Text("UPLOADER", fontSize = 9.sp, letterSpacing = 2.sp, color = Muted) }
            } }, actions = { Icon(if (online) Icons.Outlined.Wifi else Icons.Outlined.WifiOff, if (online) "Online" else "Offline", tint = Muted, modifier = Modifier.padding(16.dp)) }, colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White))
        }, bottomBar = {
            NavigationBar(containerColor = Color.White) {
                listOf("Overview" to Icons.Outlined.Dashboard, "History" to Icons.Outlined.History, "Settings" to Icons.Outlined.Settings).forEachIndexed { index, item ->
                    NavigationBarItem(selected = tab == index, onClick = { tab = index }, icon = { Icon(item.second, item.first) }, label = { Text(item.first) }, colors = NavigationBarItemDefaults.colors(indicatorColor = Color(0xFFFFF0E6), selectedIconColor = Orange))
                }
            }
        }) { padding ->
            LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                item { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column { Text(listOf("Overview", "Upload history", "Settings")[tab], fontSize = 28.sp, fontWeight = FontWeight.Bold); Text(if (tab == 2) "A few preferences. A smoother routine." else "Your lectures, taken care of.", color = Muted, fontSize = 12.sp) }
                    if (tab == 0) FilledTonalIconButton(onClick = vm::scan) { Icon(Icons.Outlined.Refresh, "Scan now") }
                } }
                if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                if (settings.message.isNotBlank()) item { Text(settings.message, color = Color(0xFFAC744D), fontSize = 12.sp) }
                if (tab == 2) {
                    item { Panel("Google Drive") {
                        Text(if (settings.connected) settings.displayName else "Connect your Google account", fontWeight = FontWeight.Medium)
                        Text(if (settings.connected) settings.email else "Send your recordings straight to Drive.", color = Muted, fontSize = 12.sp)
                        OutlinedButton(onClick = { if (settings.connected) vm.signOut() else connect() }) { Text(if (settings.connected) "Sign out" else "Connect Google Drive") }
                        HorizontalDivider(color = Border)
                        Text("Destination folder", fontSize = 12.sp, color = Muted)
                        Text(settings.destination, fontWeight = FontWeight.Medium)
                        OutlinedButton(enabled = settings.connected && !busy, onClick = { path = settings.destination; folderDialog = true; vm.loadFolders() }) { Text("Pick or create folder") }
                        Text("Only folders created by or shared with this app are visible with drive.file access.", color = Muted, fontSize = 11.sp)
                    } }
                    item { Panel("Recordings & uploads") {
                        Text("Watched folder", color = Muted, fontSize = 12.sp); Text(settings.folderName)
                        OutlinedButton(onClick = { picker.launch(null) }) { Text("Choose local folder") }
                        HorizontalDivider(color = Border)
                        PreferenceToggle("Upload only on Wi-Fi", "Keep mobile data for everything else.", settings.wifiOnly, vm::wifi)
                        PreferenceToggle("Automatic watching", "Periodic scans continue if Android stops the fast watcher.", settings.watcherEnabled, vm::watcher)
                        if (settings.watcherEnabled) TextButton(onClick = { startWatcher(vm) }) { Text("Restart fast watcher") }
                        Text("Allowed audio formats", fontWeight = FontWeight.Medium)
                        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            listOf("aac", "m4a", "mp3", "wav").forEach { ext -> FilterChip(selected = ext in settings.extensions, onClick = { vm.extension(ext) }, label = { Text(".$ext", fontSize = 11.sp) }) }
                        }
                    } }
                    item { Text("Class Recorder Uploader 1.0.0\nYour recordings stay on your device until Drive confirms the upload. Originals are never deleted.", color = Muted, fontSize = 12.sp) }
                } else {
                    if (tab == 0) {
                        item { Surface(color = Color(0xFFFFF9F2), shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, Color(0xFFF0E6DC))) {
                            Column(Modifier.padding(23.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("READY FOR YOUR NEXT LECTURE", fontSize = 9.sp, letterSpacing = 1.sp, color = Orange)
                                Text("You record.\nWe’ll take it from here.", fontSize = 26.sp, fontWeight = FontWeight.Bold, lineHeight = 34.sp)
                                Text("Automatically backed up to Google Drive. Even when life goes offline.", fontSize = 12.sp, color = Muted)
                            }
                        } }
                        item { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Stat("Uploaded", files.count { it.status == QueueStatus.UPLOADED }, Modifier.weight(1f))
                            Stat("In queue", files.count { it.status in setOf(QueueStatus.PENDING, QueueStatus.UPLOADING) }, Modifier.weight(1f))
                            Stat("Attention", files.count { it.status == QueueStatus.FAILED }, Modifier.weight(1f))
                        } }
                        item { Panel("Your connection") {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(Icons.Outlined.CloudUpload, null, tint = Orange)
                                Text(if (!settings.connected) "Google Drive not connected" else if (!online) "Offline · files are safely queued" else "Google Drive connected", fontSize = 13.sp)
                            }
                            Text("${settings.folderName}  →  ${settings.destination}", color = Muted, fontSize = 12.sp)
                            if (!settings.connected || settings.treeUri.isEmpty()) TextButton(onClick = { tab = 2 }) { Text("Finish setup") }
                        } }
                    }
                    item { Text(if (tab == 1) "Uploaded recordings" else "Your recordings", fontWeight = FontWeight.Bold, fontSize = 17.sp) }
                    item { OutlinedTextField(value = search, onValueChange = { search = it }, placeholder = { Text("Search recordings") }, leadingIcon = { Icon(Icons.Outlined.Search, null) }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp)) }
                    if (tab == 0) item { Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("All", "Pending", "Uploaded", "Failed").forEach { status -> FilterChip(selected = filter == status, onClick = { filter = status }, label = { Text(status) }) }
                    } }
                    val shown = files.filter { row -> row.name.contains(search, ignoreCase = true) &&
                        (if (tab == 1) row.status == QueueStatus.UPLOADED else filter == "All" || row.status == filter.uppercase() || (filter == "Pending" && row.status == QueueStatus.UPLOADING)) }
                    if (shown.isEmpty()) item { Column(Modifier.fillMaxWidth().padding(30.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Outlined.LibraryMusic, null, tint = Orange, modifier = Modifier.size(35.dp))
                        Text("Nothing here just yet", fontWeight = FontWeight.Medium)
                        Text("Choose your recordings folder in Settings. New audio files will appear here automatically.", fontSize = 12.sp, color = Muted)
                    } }
                    items(shown, key = { it.id }) { file -> RecordingCard(file, onClick = { selected = file }, onRetry = { vm.retry(file.id) }) }
                    item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Icon(Icons.Outlined.Shield, null, tint = Color(0xFF83967C), modifier = Modifier.size(16.dp)); Text("Offline? No worries. Your queue stays safe.", fontSize = 11.sp, color = Muted) } }
                }
            }
        }
        if (folderDialog) AlertDialog(onDismissRequest = { folderDialog = false }, title = { Text("Drive destination") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(value = path, onValueChange = { path = it }, label = { Text("Folder path") }, singleLine = true)
                Text("Create a new path or choose an app-accessible folder below.", fontSize = 12.sp, color = Muted)
                LazyColumn(Modifier.heightIn(max = 220.dp)) { items(folders, key = { it.id }) { folder -> TextButton(onClick = { vm.selectFolder(folder); folderDialog = false }) { Icon(Icons.Outlined.Folder, null); Spacer(Modifier.width(8.dp)); Text(folder.name) } } }
            }
        }, confirmButton = { TextButton(enabled = path.isNotBlank() && !busy, onClick = { vm.destination(path); folderDialog = false }) { Text("Find or create") } }, dismissButton = { TextButton(onClick = { folderDialog = false }) { Text("Cancel") } })
        selected?.let { file -> AlertDialog(onDismissRequest = { selected = null }, title = { Text(file.name) }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                StatusLabel(file.status); Text("${formatSize(file.size)} · ${DateFormat.getDateTimeInstance().format(Date(file.createdAt))}", fontSize = 12.sp)
                Text("Source: ${file.sourceUri}", fontSize = 11.sp, color = Muted)
                file.ownerEmail?.let { Text("Account: $it", fontSize = 12.sp) }
                file.error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
            }
        }, confirmButton = { TextButton(onClick = { selected = null }) { Text("Close") } }) }
    }
}

@Composable private fun Panel(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, Border), color = Color.White, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp); content() }
    }
}
@Composable private fun Stat(title: String, count: Int, modifier: Modifier) {
    Surface(modifier, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, Border), color = Color.White) {
        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { Text(title, fontSize = 10.sp, color = Muted); Text(count.toString().padStart(2, '0'), fontSize = 25.sp, fontWeight = FontWeight.SemiBold) }
    }
}
@Composable private fun PreferenceToggle(title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) { Text(title, fontSize = 13.sp, fontWeight = FontWeight.Medium); Text(description, color = Muted, fontSize = 11.sp) }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
@Composable private fun StatusLabel(status: String) {
    val color = when (status) { QueueStatus.UPLOADED -> Color(0xFF518465); QueueStatus.FAILED -> Color(0xFFBD7066); QueueStatus.UPLOADING -> Color(0xFF6687C3); else -> Color(0xFFB39350) }
    Surface(color = color.copy(alpha = .09f), shape = RoundedCornerShape(5.dp)) { Text(status.lowercase().replaceFirstChar { it.uppercase() }, color = color, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)) }
}
private fun formatSize(size: Long) = "%.1f MB".format(size / 1024.0 / 1024.0)
@Composable private fun RecordingCard(file: UploadRecord, onClick: () -> Unit, onRetry: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, Border), color = Color.White) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Outlined.GraphicEq, null, tint = Color(0xFFBBAA93))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(file.name, fontWeight = FontWeight.Medium, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(formatSize(file.size), fontSize = 10.sp, color = Muted)
                }
                StatusLabel(file.status)
            }
            if (file.status == QueueStatus.UPLOADING) LinearProgressIndicator(progress = { (file.uploadedBytes.toFloat() / file.size.coerceAtLeast(1)).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
            file.error?.let { Text(it, fontSize = 11.sp, color = Muted, maxLines = 3) }
            if (file.status == QueueStatus.FAILED) TextButton(onClick = onRetry) { Icon(Icons.Outlined.Refresh, null, modifier = Modifier.size(14.dp)); Text("Retry upload", fontSize = 11.sp) }
        }
    }
}
