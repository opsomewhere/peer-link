package com.op.offlinechat.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "groups")
data class GroupEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val adminId: String,
    val members: String, // Comma-separated list of IDs
    val profilePicUri: String?,
    val createdAt: Long
)

@Entity(tableName = "group_messages")
data class GroupMessageEntity(
    @PrimaryKey val id: String,
    val groupId: String,
    val senderId: String,
    val senderName: String,
    val content: String,
    val timestamp: Long,
    val lastUpdated: Long,
    val isDeleted: Boolean = false,
    val isEdited: Boolean = false
)

@Dao
interface GroupDao {
    @Query("SELECT * FROM groups")
    fun getAllGroups(): Flow<List<GroupEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGroup(group: GroupEntity)

    @Query("DELETE FROM groups WHERE id = :groupId")
    suspend fun deleteGroup(groupId: String)

    @Query("SELECT * FROM group_messages WHERE groupId = :groupId ORDER BY timestamp ASC")
    fun getMessagesForGroup(groupId: String): Flow<List<GroupMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGroupMessage(message: GroupMessageEntity)

    @Query("UPDATE group_messages SET content = :newContent, isEdited = 1, lastUpdated = :lastUpdated WHERE id = :messageId")
    suspend fun updateGroupMessageContent(messageId: String, newContent: String, lastUpdated: Long)

    @Query("UPDATE group_messages SET isDeleted = 1, content = 'This message was deleted', lastUpdated = :lastUpdated WHERE id = :messageId")
    suspend fun deleteGroupMessage(messageId: String, lastUpdated: Long)
    
    @Query("SELECT * FROM group_messages ORDER BY timestamp ASC")
    fun getAllGroupMessages(): Flow<List<GroupMessageEntity>>
}

// We will add this DAO to the AppDatabase in a way that doesn't break existing code, 
// but since I'm NOT allowed to edit AppDatabase.kt, I will define a NEW database 
// for groups to ensure ZERO impact on the existing system.

@Database(entities = [GroupEntity::class, GroupMessageEntity::class], version = 1)
abstract class GroupDatabase : RoomDatabase() {
    abstract fun groupDao(): GroupDao

    companion object {
        @Volatile
        private var INSTANCE: GroupDatabase? = null

        fun getDatabase(context: android.content.Context): GroupDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    GroupDatabase::class.java,
                    "group_chat_db"
                )
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
