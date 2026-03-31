package com.op.offlinechat.service

import com.op.offlinechat.data.GroupRepository
import com.op.offlinechat.domain.GroupMessage
import com.op.offlinechat.domain.MeshGroup
import com.op.offlinechat.domain.MeshMessage
import com.op.offlinechat.domain.UserProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class GroupMessageHandler(
    private val groupRepository: GroupRepository,
    private val userProfileFlow: kotlinx.coroutines.flow.Flow<UserProfile?>,
    private val scope: CoroutineScope
) {
    fun handleMessage(message: MeshMessage) {
        val receiverId = message.receiverId ?: return
        
        scope.launch {
            val myProfile = userProfileFlow.first()
            val myId = myProfile?.id ?: return@launch

            if (receiverId.startsWith("GROUP_")) {
                val groupId = receiverId.substringAfter("GROUP_")
                
                // Only process if I am a member
                val groups = groupRepository.allGroups.first()
                val group = groups.find { it.id == groupId }
                
                if (group != null && group.members.contains(myId)) {
                    val groupMsg = GroupMessage(
                        id = message.id,
                        groupId = groupId,
                        senderId = message.senderId,
                        senderName = message.senderName,
                        content = message.content,
                        timestamp = message.timestamp,
                        lastUpdated = message.lastUpdated,
                        isDeleted = message.isDeleted,
                        isEdited = message.isEdited
                    )
                    groupRepository.saveGroupMessageLocally(groupMsg)
                }
            } else if (receiverId.startsWith("SIGNAL_")) {
                val groupId = receiverId.substringAfter("SIGNAL_")
                processGroupSignal(groupId, message.content, myId)
            }
        }
    }

    private suspend fun processGroupSignal(groupId: String, content: String, myId: String) {
        if (!content.startsWith("SIGNAL:")) return
        
        val parts = content.split("|")
        val type = parts.find { it.startsWith("SIGNAL:") }?.substringAfter(":")
        val name = parts.find { it.startsWith("NAME:") }?.substringAfter(":") ?: "Unnamed Group"
        val membersStr = parts.find { it.startsWith("MEMBERS:") }?.substringAfter(":") ?: ""
        val adminId = parts.find { it.startsWith("ADMIN:") }?.substringAfter(":") ?: ""
        
        val members = membersStr.split(",").filter { it.isNotBlank() }
        
        // If I'm a member, save/update the group
        if (members.contains(myId)) {
            when (type) {
                "GROUP_CREATED", "GROUP_UPDATED", "MEMBER_ADDED" -> {
                    val group = MeshGroup(
                        id = groupId,
                        name = name,
                        adminId = adminId,
                        members = members
                    )
                    groupRepository.saveGroupLocally(group)
                }
                "MEMBER_REMOVED" -> {
                    // If I am the one removed, delete the group locally
                    if (!members.contains(myId)) {
                        groupRepository.deleteGroup(groupId)
                    } else {
                        // Update group with new member list
                        val group = MeshGroup(
                            id = groupId,
                            name = name,
                            adminId = adminId,
                            members = members
                        )
                        groupRepository.saveGroupLocally(group)
                    }
                }
                "GROUP_DELETED" -> {
                    groupRepository.deleteGroup(groupId)
                }
            }
        }
    }
}
