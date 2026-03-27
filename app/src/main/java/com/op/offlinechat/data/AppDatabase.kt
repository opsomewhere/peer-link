package com.op.offlinechat.data

import android.content.Context
import androidx.room.*
import com.op.offlinechat.domain.MeshMessage

@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey val id: String,
    val senderId: String,
    val senderName: String,
    val receiverId: String?,
    val content: String,
    val timestamp: Long,
    val lastUpdated: Long = timestamp,
    val isDeleted: Boolean = false,
    val isEdited: Boolean = false
)

@Entity(tableName = "user_profile")
data class ProfileEntity(
    @PrimaryKey val id: String,
    val name: String,
    val username: String = "",
    val bio: String = "",
    val profilePicUri: String? = null
)

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages ORDER BY timestamp ASC")
    fun getAllMessages(): kotlinx.coroutines.flow.Flow<List<MessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: MessageEntity)

    @Query("UPDATE messages SET content = :newContent, isEdited = 1, lastUpdated = :lastUpdated WHERE id = :messageId")
    suspend fun updateMessageContent(messageId: String, newContent: String, lastUpdated: Long)

    @Query("UPDATE messages SET isDeleted = 1, content = 'This message was deleted', lastUpdated = :lastUpdated WHERE id = :messageId")
    suspend fun deleteMessage(messageId: String, lastUpdated: Long)

    @Query("DELETE FROM messages")
    suspend fun deleteAllMessages()

    @Query("SELECT * FROM user_profile LIMIT 1")
    fun getUserProfile(): kotlinx.coroutines.flow.Flow<ProfileEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProfile(profile: ProfileEntity)
}

@Database(entities = [MessageEntity::class, ProfileEntity::class], version = 5)
abstract class AppDatabase : RoomDatabase() {
    abstract fun messageDao(): MessageDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "mesh_chat_db"
                )
                .fallbackToDestructiveMigration()
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
