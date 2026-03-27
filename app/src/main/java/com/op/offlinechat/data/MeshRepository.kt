package com.op.offlinechat.data

import com.op.offlinechat.domain.MeshMessage
import com.op.offlinechat.domain.UserProfile
import com.op.offlinechat.mesh.MeshEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

class MeshRepository(
    private val messageDao: MessageDao,
    private val meshEngine: MeshEngine
) {
    val allMessages: Flow<List<MeshMessage>> = messageDao.getAllMessages().map { entities ->
        entities.map { entity ->
            MeshMessage(
                id = entity.id,
                senderId = entity.senderId,
                senderName = entity.senderName,
                receiverId = entity.receiverId,
                content = entity.content,
                timestamp = entity.timestamp,
                lastUpdated = entity.lastUpdated,
                isDeleted = entity.isDeleted,
                isEdited = entity.isEdited
            )
        }
    }

    val userProfile: Flow<UserProfile?> = messageDao.getUserProfile().map { entity ->
        entity?.let { UserProfile(it.id, it.name, it.username, it.bio, it.profilePicUri) }
    }

    suspend fun saveProfile(profile: UserProfile) {
        messageDao.insertProfile(ProfileEntity(profile.id, profile.name, profile.username, profile.bio, profile.profilePicUri))
    }

    suspend fun sendMessage(content: String, receiverId: String?, senderName: String) {
        val profile = userProfile.first()
        val myId = profile?.id ?: "ME"
        val myName = profile?.name ?: senderName

        val message = MeshMessage(
            senderId = myId,
            senderName = myName,
            receiverId = receiverId,
            content = content,
            pathHistory = listOf(myId)
        )
        
        val entity = MessageEntity(
            id = message.id,
            senderId = message.senderId,
            senderName = message.senderName,
            receiverId = message.receiverId,
            content = message.content,
            timestamp = message.timestamp,
            lastUpdated = message.lastUpdated
        )
        messageDao.insertMessage(entity)
        meshEngine.sendMessage(message)
    }

    suspend fun saveReceivedMessage(message: MeshMessage) {
        val entity = MessageEntity(
            id = message.id,
            senderId = message.senderId,
            senderName = message.senderName,
            receiverId = message.receiverId,
            content = message.content,
            timestamp = message.timestamp,
            lastUpdated = message.lastUpdated,
            isDeleted = message.isDeleted,
            isEdited = message.isEdited
        )
        messageDao.insertMessage(entity)
    }

    suspend fun updateMessage(messageId: String, newContent: String) {
        val messages = allMessages.first()
        val original = messages.find { it.id == messageId } ?: return
        
        val updatedMessage = original.copy(
            content = newContent,
            isEdited = true,
            lastUpdated = System.currentTimeMillis()
        )
        
        messageDao.updateMessageContent(messageId, newContent, updatedMessage.lastUpdated)
        meshEngine.sendMessage(updatedMessage)
    }

    suspend fun deleteMessage(messageId: String) {
        val messages = allMessages.first()
        val original = messages.find { it.id == messageId } ?: return
        
        val deletedMessage = original.copy(
            content = "This message was deleted",
            isDeleted = true,
            lastUpdated = System.currentTimeMillis()
        )
        
        messageDao.deleteMessage(messageId, deletedMessage.lastUpdated)
        meshEngine.sendMessage(deletedMessage)
    }

    suspend fun clearAllMessages() {
        messageDao.deleteAllMessages()
    }
}
