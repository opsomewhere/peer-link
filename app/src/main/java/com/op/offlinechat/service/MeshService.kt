package com.op.offlinechat.service

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.op.offlinechat.ble.BleManager
import com.op.offlinechat.data.AppDatabase
import com.op.offlinechat.data.MeshRepository
import com.op.offlinechat.domain.Peer
import com.op.offlinechat.mesh.MeshEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class MeshService : Service() {

    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(Dispatchers.Main + serviceJob)

    private lateinit var bleManager: BleManager
    private lateinit var meshEngine: MeshEngine
    lateinit var repository: MeshRepository

    val peers: StateFlow<Map<String, Peer>> get() = meshEngine.peers

    private val binder = MeshBinder()

    inner class MeshBinder : Binder() {
        fun getService(): MeshService = this@MeshService
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onCreate() {
        super.onCreate()
        val database = AppDatabase.getDatabase(this)
        
        bleManager = BleManager(this) { incomingMessage ->
            meshEngine.handleIncomingMessage(incomingMessage)
        }
        
        meshEngine = MeshEngine(
            myId = Build.MODEL + "_" + (System.currentTimeMillis() % 10000),
            bleManager = bleManager,
            onLocalMessageReceived = { message ->
                serviceScope.launch {
                    repository.saveReceivedMessage(message)
                }
            }
        )
        
        repository = MeshRepository(database.messageDao(), meshEngine)
        
        serviceScope.launch {
            repository.userProfile.collect { profile ->
                profile?.let {
                    meshEngine.myId = it.id
                }
            }
        }
        
        startForegroundService(true)
        bleManager.start()
    }

    fun setMeshEnabled(enabled: Boolean) {
        if (enabled) {
            bleManager.start()
            updateNotification(true)
        } else {
            bleManager.stop()
            updateNotification(false)
        }
    }

    fun broadcastHeartbeat(senderName: String) {
        meshEngine.broadcastHeartbeat(senderName)
    }

    private fun startForegroundService(enabled: Boolean) {
        val channelId = "mesh_service_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId, "Mesh Network Service",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }

        val notification = createNotification(enabled)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else {
            startForeground(1, notification)
        }
    }

    private fun updateNotification(enabled: Boolean) {
        val notificationManager = getSystemService(NotificationManager::class.java)
        notificationManager?.notify(1, createNotification(enabled))
    }

    private fun createNotification(enabled: Boolean): Notification {
        val channelId = "mesh_service_channel"
        return NotificationCompat.Builder(this, channelId)
            .setContentTitle(if (enabled) "Mesh Network Active" else "Mesh Network Disabled")
            .setContentText(if (enabled) "Listening for nearby devices..." else "Turn on Mesh to find peers")
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(!enabled)
            .build()
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceJob.cancel()
    }
}
