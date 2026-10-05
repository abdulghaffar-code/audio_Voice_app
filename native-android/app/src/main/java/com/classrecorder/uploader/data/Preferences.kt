package com.classrecorder.uploader.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AppSettings(
    val email: String = "", val displayName: String = "", val connected: Boolean = false,
    val treeUri: String = "", val folderName: String = "No folder selected",
    val destination: String = "Classes/Inbox", val driveFolderId: String = "",
    val wifiOnly: Boolean = true, val watcherEnabled: Boolean = true,
    val extensions: Set<String> = setOf("aac", "m4a", "mp3", "wav"),
    val lastScan: Long = 0, val message: String = ""
)

class Preferences(context: Context) {
    private val prefs = context.getSharedPreferences("recorder", Context.MODE_PRIVATE)
    private fun read() = AppSettings(
        email = prefs.getString("email", "")!!, displayName = prefs.getString("displayName", "")!!,
        connected = prefs.getBoolean("connected", false), treeUri = prefs.getString("treeUri", "")!!,
        folderName = prefs.getString("folderName", "No folder selected")!!,
        destination = prefs.getString("destination", "Classes/Inbox")!!,
        driveFolderId = prefs.getString("driveFolderId", "")!!,
        wifiOnly = prefs.getBoolean("wifiOnly", true), watcherEnabled = prefs.getBoolean("watcherEnabled", true),
        extensions = prefs.getStringSet("extensions", setOf("aac", "m4a", "mp3", "wav"))!!.toSet(),
        lastScan = prefs.getLong("lastScan", 0), message = prefs.getString("message", "")!!
    )
    private val mutable = MutableStateFlow(read())
    val flow = mutable.asStateFlow()
    val value get() = mutable.value
    @Synchronized fun update(block: (AppSettings) -> AppSettings) {
        val s = block(value)
        // commit is deliberate: identity and destination must be durable before scheduling uploads.
        check(prefs.edit().putString("email", s.email).putString("displayName", s.displayName)
            .putBoolean("connected", s.connected).putString("treeUri", s.treeUri).putString("folderName", s.folderName)
            .putString("destination", s.destination).putString("driveFolderId", s.driveFolderId)
            .putBoolean("wifiOnly", s.wifiOnly).putBoolean("watcherEnabled", s.watcherEnabled)
            .putStringSet("extensions", s.extensions).putLong("lastScan", s.lastScan).putString("message", s.message).commit())
        mutable.value = s
    }
}
