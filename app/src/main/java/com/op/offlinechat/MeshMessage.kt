package com.op.offlinechat

import java.io.Serializable
import java.util.UUID

data class MeshMessage(
    val messageId: String = UUID.randomUUID().toString(),
    val senderId: String,
    val senderName: String,
    val targetId: String, // "BROADCAST" or specific Node ID
    val text: String,
    var ttl: Int = 5,
    val timestamp: Long = System.currentTimeMillis(),
    val visitedNodes: MutableSet<String> = mutableSetOf(),
    val isAck: Boolean = false,
    val type: MessageType = MessageType.CHAT
) : Serializable

enum class MessageType {
    CHAT,
    ACK,
    HEARTBEAT
}
