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
    // Increased cache to prevent processing old messages and loops
    private val seenMessagesLastUpdate = LruCache<String, Long>(5000)
    
    private val _peers = MutableStateFlow<Map<String, Peer>>(emptyMap())
    val peers = _peers.asStateFlow()

    companion object {
        private const val TAG = "MeshEngine"
        private const val DEFAULT_TTL = 10
        private const val HEARTBEAT_TTL = 15
    }

    fun handleIncomingMessage(message: MeshMessage) {
        // 0. Ignore messages from self
        if (message.senderId == myId) return

        // 1. PEER DISCOVERY: Update BEFORE deduplication check.
        // This ensures we always record the latest visibility (Direct vs Indirect)
        // even if the message content hasn't changed.
        updatePeer(message.senderId, message.senderName, isDirect = message.hopCount == 0)

        // 2. DEDUPLICATION: Check if we should process or relay this message
        val lastUpdate = seenMessagesLastUpdate.get(message.id)
        if (lastUpdate != null && lastUpdate >= message.lastUpdated) {
            return
        }
        seenMessagesLastUpdate.put(message.id, message.lastUpdated)

        Log.d(TAG, "Processing ${if (message.isHeartbeat) "heartbeat" else "message"} from ${message.senderName} (${message.senderId}). Hop: ${message.hopCount}, TTL: ${message.ttl}")

        // 3. TTL CHECK: Stop propagation if TTL reached 0
        if (message.ttl <= 0) return

        // 4. HEARTBEAT HANDLING: Always relay heartbeats to ensure network-wide discovery
        if (message.isHeartbeat) {
            forwardMessage(message)
            return
        }

        // 5. LOCAL DELIVERY: To me or broadcast
        if (message.receiverId == null || message.receiverId == myId) {
            onLocalMessageReceived(message)
        }

        // 6. RELAY: Forward if broadcast or not for me
        if (message.receiverId != myId || message.receiverId == null) {
            forwardMessage(message)
        }
    }

    private fun updatePeer(id: String, name: String, isDirect: Boolean) {
        val currentPeers = _peers.value.toMutableMap()
        val existing = currentPeers[id]
        
        // Update peer if:
        // - New discovery
        // - Found a direct path to an indirect peer
        // - Refresh timestamp if enough time passed (5s)
        val shouldUpdate = existing == null || 
                          (isDirect && !existing.isDirectlyConnected) ||
                          (System.currentTimeMillis() - existing.lastSeen > 5000)

        if (shouldUpdate) {
            currentPeers[id] = Peer(
                id = id,
                name = name,
                lastSeen = System.currentTimeMillis(),
                isDirectlyConnected = isDirect || (existing?.isDirectlyConnected ?: false)
            )
            _peers.value = currentPeers
            Log.d(TAG, "Mesh Discovery: $name ($id) is ${if (isDirect) "DIRECT" else "INDIRECT"}")
        }
    }

    private fun forwardMessage(message: MeshMessage) {
        // Stop if TTL is too low or we are already in the path (loop prevention)
        if (message.ttl <= 1 || message.pathHistory.contains(myId)) return

        val relayMessage = message.copy(
            ttl = message.ttl - 1,
            hopCount = message.hopCount + 1,
            pathHistory = message.pathHistory + myId,
            lastUpdated = message.lastUpdated // Keep original timestamp for consistent deduplication
        )
        
        Log.d(TAG, "Relaying message ${message.id} (ttl remaining: ${relayMessage.ttl})")
        bleManager.sendMessage(relayMessage)
    }

    fun sendMessage(message: MeshMessage) {
        // Ensure healthy TTL and path history for outgoing messages
        val outMessage = if (message.ttl <= 0) message.copy(ttl = DEFAULT_TTL) else message
        val finalMessage = if (!outMessage.pathHistory.contains(myId)) {
            outMessage.copy(pathHistory = outMessage.pathHistory + myId)
        } else outMessage
        
        seenMessagesLastUpdate.put(finalMessage.id, finalMessage.lastUpdated)
        bleManager.sendMessage(finalMessage)
    }

    fun broadcastHeartbeat(senderName: String) {
        val heartbeat = MeshMessage(
            id = "hb_$myId",
            senderId = myId,
            senderName = senderName,
            content = "HEARTBEAT",
            isHeartbeat = true,
            ttl = HEARTBEAT_TTL, // Higher TTL for maximum network coverage
            hopCount = 0,
            lastUpdated = System.currentTimeMillis(),
            pathHistory = listOf(myId)
        )
        // We always broadcast our own heartbeats, bypassing the seen cache for outgoing
        bleManager.sendMessage(heartbeat)
    }
}
