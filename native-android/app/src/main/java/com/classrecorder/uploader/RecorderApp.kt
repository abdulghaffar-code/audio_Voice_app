package com.classrecorder.uploader

import android.app.Application
import android.content.Context
import androidx.room.Room
import com.classrecorder.uploader.data.*
import com.classrecorder.uploader.drive.DriveService
import com.classrecorder.uploader.work.Scheduler
import kotlinx.coroutines.sync.Mutex
import java.io.File

class RecorderApp : Application() {
    val settings by lazy { Preferences(this) }
    val database by lazy { Room.databaseBuilder(this, QueueDatabase::class.java, "upload-queue.db").build() }
    val dao get() = database.queue()
    val drive by lazy { DriveService(this) }
    val scanMutex = Mutex()
    val uploadMutex = Mutex()
    val folderMutex = Mutex()
    val spool by lazy { File(filesDir, "queued-audio").apply { mkdirs() } }
    override fun onCreate() { super.onCreate(); Scheduler.periodic(this) }
}
val Context.app: RecorderApp get() = applicationContext as RecorderApp
