package com.op.offlinechat.domain

import java.io.Serializable
import java.util.UUID

data class MeshMessage(
    val id: String = UUID.randomUUID().toString(),
    val senderId: String,
    val senderName: String,
    val receiverId: String? = null,
    val content: String,
    val timestamp: Long = System.currentTimeMillis(),
    val lastUpdated: Long = timestamp,
    var ttl: Int = 10,
    var hopCount: Int = 0,
    val pathHistory: List<String> = emptyList(),
    val isHeartbeat: Boolean = false,
    val isDeleted: Boolean = false,
    val isEdited: Boolean = false
) : Serializable

data class Peer(
    val id: String,
    val name: String,
    val lastSeen: Long = System.currentTimeMillis(),
    var isDirectlyConnected: Boolean = false
)

data class UserProfile(
    val id: String,
    val name: String,
    val username: String = "",
    val bio: String = "",
    val profilePicUri: String? = null
)
