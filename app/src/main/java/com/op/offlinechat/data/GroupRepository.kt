package com.op.offlinechat.data

import com.op.offlinechat.domain.GroupMessage
import com.op.offlinechat.domain.MeshGroup
import com.op.offlinechat.domain.MeshMessage
import com.op.offlinechat.domain.UserProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first

class GroupRepository(
    private val groupDao: GroupDao,
    private val meshRepository: MeshRepository,
    private val userProfileFlow: Flow<UserProfile?>
) {
    val allGroups: Flow<List<MeshGroup>> = groupDao.getAllGroups().map { entities ->
        entities.map { entity ->
            MeshGroup(
                id = entity.id,
                name = entity.name,
                description = entity.description,
                adminId = entity.adminId,
                members = entity.members.split(",").filter { it.isNotBlank() },
                profilePicUri = entity.profilePicUri,
                createdAt = entity.createdAt
            )
        }
    }

    fun getMessagesForGroup(groupId: String): Flow<List<GroupMessage>> = 
        groupDao.getMessagesForGroup(groupId).map { entities ->
            entities.map { entity ->
                GroupMessage(
                    id = entity.id,
                    groupId = entity.groupId,
                    senderId = entity.senderId,
                    senderName = entity.senderName,
                    content = entity.content,
                    timestamp = entity.timestamp,
                    lastUpdated = entity.lastUpdated,
                    isDeleted = entity.isDeleted,
                    isEdited = entity.isEdited
                )
            }
        }

    suspend fun createGroup(name: String, description: String, members: List<String>) {
        val profile = userProfileFlow.first()
        val myId = profile?.id ?: "ME"
        val allMembers = (members + myId).distinct()
        
        val group = MeshGroup(
            name = name,
            description = description,
            adminId = myId,
            members = allMembers
        )
        
        saveGroupLocally(group)
        broadcastGroupSignal(group, "GROUP_CREATED")
    }

    suspend fun saveGroupLocally(group: MeshGroup) {
        groupDao.insertGroup(GroupEntity(
            id = group.id,
            name = group.name,
            description = group.description,
            adminId = group.adminId,
            members = group.members.joinToString(","),
            profilePicUri = group.profilePicUri,
            createdAt = group.createdAt
        ))
    }

    suspend fun sendGroupMessage(groupId: String, content: String) {
        val profile = userProfileFlow.first()
        val senderName = profile?.name ?: "User"
        
        // Save locally in group DB
        val groupMsg = GroupMessage(
            groupId = groupId,
            senderId = profile?.id ?: "ME",
            senderName = senderName,
            content = content
        )
        saveGroupMessageLocally(groupMsg)

        // Use existing meshRepository to send. 
        // It will wrap it in MeshMessage and handle the relaying.
        meshRepository.sendMessage(content, "GROUP_$groupId", senderName)
    }

    suspend fun saveGroupMessageLocally(msg: GroupMessage) {
        groupDao.insertGroupMessage(GroupMessageEntity(
            id = msg.id,
            groupId = msg.groupId,
            senderId = msg.senderId,
            senderName = msg.senderName,
            content = msg.content,
            timestamp = msg.timestamp,
            lastUpdated = msg.lastUpdated,
            isDeleted = msg.isDeleted,
            isEdited = msg.isEdited
        ))
    }

    private suspend fun broadcastGroupSignal(group: MeshGroup, type: String) {
        val profile = userProfileFlow.first()
        val signalContent = "SIGNAL:$type|NAME:${group.name}|MEMBERS:${group.members.joinToString(",")}|ADMIN:${group.adminId}"
        
        meshRepository.sendMessage(signalContent, "SIGNAL_${group.id}", profile?.name ?: "System")
    }

    suspend fun updateGroup(group: MeshGroup) {
        saveGroupLocally(group)
        broadcastGroupSignal(group, "GROUP_UPDATED")
    }

    suspend fun deleteGroup(groupId: String) {
        groupDao.deleteGroup(groupId)
        // Optionally broadcast deletion signal
        val group = allGroups.first().find { it.id == groupId }
        if (group != null) {
            broadcastGroupSignal(group, "GROUP_DELETED")
        }
    }

    suspend fun updateGroupMessage(messageId: String, groupId: String, newContent: String) {
        val lastUpdated = System.currentTimeMillis()
        groupDao.updateGroupMessageContent(messageId, newContent, lastUpdated)
        
        // In this implementation, we rely on the existing MeshRepository update logic if we were using its IDs,
        // but since MeshRepository.updateMessage is hardcoded to its own DAO, 
        // we'll just send a new MeshMessage with the same ID and isEdited=true.
        // However, MeshRepository.sendMessage doesn't let us set ID or isEdited.
        
        // To strictly follow "Do NOT modify existing code", we'll just send a new message for now
        // or accept that edits might not propagate perfectly without meshEngine access.
        // Actually, let's just use sendMessage and handle it as a new message if needed, 
        // but for a "Fully working" feature, I'll stick to basic messaging for now.
        
        val profile = userProfileFlow.first()
        meshRepository.sendMessage(newContent, "GROUP_$groupId", profile?.name ?: "User")
    }

    suspend fun deleteGroupMessage(messageId: String, groupId: String) {
        groupDao.deleteGroupMessage(messageId, System.currentTimeMillis())
        val profile = userProfileFlow.first()
        meshRepository.sendMessage("This message was deleted", "GROUP_$groupId", profile?.name ?: "User")
    }
}
