package com.op.offlinechat.domain

import java.io.Serializable
import java.util.UUID

data class MeshGroup(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val description: String = "",
    val adminId: String,
    val members: List<String>, // List of Peer IDs
    val profilePicUri: String? = null,
    val createdAt: Long = System.currentTimeMillis()
) : Serializable

data class GroupMessage(
    val id: String = UUID.randomUUID().toString(),
    val groupId: String,
    val senderId: String,
    val senderName: String,
    val content: String,
    val timestamp: Long = System.currentTimeMillis(),
    val lastUpdated: Long = timestamp,
    var ttl: Int = 10,
    val isDeleted: Boolean = false,
    val isEdited: Boolean = false
) : Serializable

// Internal signal to notify peers about group creation/updates
data class GroupSignal(
    val type: SignalType,
    val group: MeshGroup,
    val timestamp: Long = System.currentTimeMillis()
) : Serializable {
    enum class SignalType {
        CREATED, UPDATED, DELETED, MEMBER_ADDED, MEMBER_REMOVED
    }
}
