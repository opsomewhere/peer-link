package com.op.offlinechat.mesh

import android.util.Log
import android.util.LruCache
import com.op.offlinechat.ble.BleManager
import com.op.offlinechat.domain.MeshMessage
import com.op.offlinechat.domain.Peer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class MeshEngine(
    var myId: String,
    private val bleManager: BleManager,
    private val onLocalMessageReceived: (MeshMessage) -> Unit
) {
    // Map messageId to its lastUpdated timestamp to allow processing of edits/deletes
    private val seenMessagesLastUpdate = LruCache<String, Long>(1000)
    
    private val _peers = MutableStateFlow<Map<String, Peer>>(emptyMap())
    val peers = _peers.asStateFlow()

    fun handleIncomingMessage(message: MeshMessage) {
        // 1. Deduplication with update support
        val lastUpdate = seenMessagesLastUpdate.get(message.id)
        if (lastUpdate != null && lastUpdate >= message.lastUpdated) {
            return
        }
        seenMessagesLastUpdate.put(message.id, message.lastUpdated)

        // 2. Peer Discovery via message headers
        updatePeer(message.senderId, message.senderName)

        // 3. TTL Check
        if (message.ttl <= 0) return

        // 4. Check Message Type
        if (message.isHeartbeat) {
            // Heartbeats are just for peer discovery
            return
        }

        // 5. Check if message is for me or broadcast
        if (message.receiverId == null || message.receiverId == myId) {
            onLocalMessageReceived(message)
        }

        // 6. Mesh Forwarding (Relay logic)
        // If it's a broadcast or for someone else, forward it
        if (message.receiverId != myId || message.receiverId == null) {
            forwardMessage(message)
        }
    }

    private fun updatePeer(id: String, name: String) {
        if (id == myId) return
        val currentPeers = _peers.value.toMutableMap()
        currentPeers[id] = Peer(id = id, name = name, lastSeen = System.currentTimeMillis())
        _peers.value = currentPeers
    }

    private fun forwardMessage(message: MeshMessage) {
        val relayMessage = message.copy(
            ttl = message.ttl - 1,
            hopCount = message.hopCount + 1,
            pathHistory = message.pathHistory + myId
        )
        bleManager.sendMessage(relayMessage)
    }

    fun sendMessage(message: MeshMessage) {
        seenMessagesLastUpdate.put(message.id, message.lastUpdated)
        bleManager.sendMessage(message)
    }

    fun broadcastHeartbeat(senderName: String) {
        val heartbeat = MeshMessage(
            senderId = myId,
            senderName = senderName,
            content = "HEARTBEAT",
            isHeartbeat = true,
            pathHistory = listOf(myId)
        )
        bleManager.sendMessage(heartbeat)
    }
}
