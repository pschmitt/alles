package dev.pschmitt.alles.data.db

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/** The last snapshot the server sent: the offline copy every screen reads. */
@Entity(tableName = "snapshot")
data class CachedSnapshot(
    @PrimaryKey val id: Int = 0,
    val json: String,
    val etag: String?,
    val fetchedAt: Long,
)

/**
 * The outbox. Rows are applied optimistically to what the screens show and uploaded by
 * [dev.pschmitt.alles.sync.SyncWorker] when there is a network.
 */
@Entity(tableName = "pending_actions")
data class PendingAction(
    @PrimaryKey val id: String,
    val kind: String,
    val paramsJson: String,
    /** Task or shortcut the action is about, for the optimistic overlay. */
    val targetId: String?,
    val createdAt: Long,
    val attempts: Int = 0,
    val lastError: String? = null,
)

@Entity(tableName = "conversations")
data class ConversationEntity(@PrimaryKey val id: String, val title: String, val updatedAt: Long)

@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val role: String,
    val content: String,
    val createdAt: Long,
    /** Written on this device, not yet confirmed by the server. */
    val pending: Boolean = false,
    @ColumnInfo(defaultValue = "'[]'") val attachmentsJson: String = "[]",
)

@Dao
interface SnapshotDao {
    @Query("SELECT * FROM snapshot WHERE id = 0") fun observe(): Flow<CachedSnapshot?>

    @Query("SELECT * FROM snapshot WHERE id = 0") suspend fun get(): CachedSnapshot?

    @Upsert suspend fun put(snapshot: CachedSnapshot)

    @Query("UPDATE snapshot SET fetchedAt = :at WHERE id = 0") suspend fun touch(at: Long)

    @Query("DELETE FROM snapshot") suspend fun clear()
}

@Dao
interface OutboxDao {
    @Query("SELECT * FROM pending_actions ORDER BY createdAt")
    fun observe(): Flow<List<PendingAction>>

    @Query("SELECT * FROM pending_actions ORDER BY createdAt")
    suspend fun all(): List<PendingAction>

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun add(action: PendingAction)

    @Query("DELETE FROM pending_actions WHERE id = :id") suspend fun remove(id: String)

    @Query("UPDATE pending_actions SET attempts = attempts + 1, lastError = :error WHERE id = :id")
    suspend fun failed(id: String, error: String?)

    @Query("DELETE FROM pending_actions") suspend fun clear()
}

@Dao
interface ChatDao {
    @Query("SELECT * FROM conversations ORDER BY updatedAt DESC")
    fun conversations(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM messages WHERE conversationId = :id ORDER BY createdAt")
    fun messages(id: String): Flow<List<MessageEntity>>

    @Upsert suspend fun putConversations(items: List<ConversationEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addConversation(item: ConversationEntity)

    @Upsert suspend fun putMessages(items: List<MessageEntity>)

    @Query("DELETE FROM messages WHERE id = :id") suspend fun removeMessage(id: String)

    @Query("DELETE FROM conversations") suspend fun clearConversations()

    @Query("DELETE FROM conversations WHERE id = :id") suspend fun removeConversation(id: String)

    @Query("DELETE FROM messages WHERE conversationId = :id")
    suspend fun removeMessagesOf(id: String)

    /** Drop conversations the server no longer lists (archived or deleted elsewhere). */
    @Query("DELETE FROM conversations WHERE id NOT IN (:keep) AND updatedAt < :before")
    suspend fun pruneConversations(keep: List<String>, before: Long)

    @Query("DELETE FROM messages") suspend fun clearMessages()
}

@Database(
    entities =
        [
            CachedSnapshot::class,
            PendingAction::class,
            ConversationEntity::class,
            MessageEntity::class,
        ],
    version = 2,
    exportSchema = true,
)
abstract class AllesDatabase : RoomDatabase() {
    abstract fun snapshots(): SnapshotDao

    abstract fun outbox(): OutboxDao

    abstract fun chat(): ChatDao

    companion object {
        private val attachmentsMigration =
            object : Migration(1, 2) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "ALTER TABLE messages ADD COLUMN attachmentsJson TEXT NOT NULL DEFAULT '[]'"
                    )
                }
            }

        fun open(context: Context): AllesDatabase =
            Room.databaseBuilder(context, AllesDatabase::class.java, "alles.db")
                .addMigrations(attachmentsMigration)
                .build()
    }
}
