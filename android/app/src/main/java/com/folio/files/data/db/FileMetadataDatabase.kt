package com.folio.files.data.db

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val path: String,
    val name: String,
    val isDirectory: Boolean,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "recent_history")
data class RecentHistoryEntity(
    @PrimaryKey val path: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val accessedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "recycle_bin")
data class TrashEntryEntity(
    @PrimaryKey val trashPath: String,
    val originalPath: String,
    val name: String,
    val sizeBytes: Long,
    val trashedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "secure_vault")
data class SecureVaultEntity(
    @PrimaryKey val vaultFileName: String,
    val originalName: String,
    val originalPath: String,
    val mimeType: String,
    val sizeBytes: Long,
    val encryptedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "tags")
data class TagEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val colorHex: Long = 0xFF3B82F6,
    val isPinned: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "tagged_files",
    primaryKeys = ["tagId", "filePath"]
)
data class TaggedFileEntity(
    val tagId: Long,
    val filePath: String,
    val fileName: String,
    val isDirectory: Boolean,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "cloud_accounts")
data class CloudAccountEntity(
    @PrimaryKey val id: String,
    val provider: String,
    val displayName: String,
    val accountLabel: String,
    val endpointUrl: String,
    val connected: Boolean = true,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "cloud_files")
data class CloudFileEntity(
    @PrimaryKey val uriString: String,
    val provider: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val isDirectory: Boolean,
    val addedAt: Long = System.currentTimeMillis()
)

@Dao
interface FileMetadataDao {
    @Query("SELECT * FROM favorites ORDER BY addedAt DESC")
    fun observeFavorites(): Flow<List<FavoriteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavorite(item: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE path = :path")
    suspend fun removeFavorite(path: String)

    @Query("SELECT * FROM recent_history ORDER BY accessedAt DESC LIMIT 50")
    fun observeRecents(): Flow<List<RecentHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun recordRecent(item: RecentHistoryEntity)

    @Query("SELECT * FROM recycle_bin ORDER BY trashedAt DESC")
    fun observeTrash(): Flow<List<TrashEntryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrash(item: TrashEntryEntity)

    @Query("DELETE FROM recycle_bin WHERE trashPath = :trashPath")
    suspend fun deleteTrashRecord(trashPath: String)

    @Query("SELECT * FROM secure_vault ORDER BY encryptedAt DESC")
    fun observeSecureVault(): Flow<List<SecureVaultEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSecureRecord(item: SecureVaultEntity)

    @Query("DELETE FROM secure_vault WHERE vaultFileName = :vaultFileName")
    suspend fun deleteSecureRecord(vaultFileName: String)

    @Query("SELECT * FROM tags ORDER BY isPinned DESC, createdAt ASC")
    fun observeTags(): Flow<List<TagEntity>>

    @Query("SELECT COUNT(*) FROM tags")
    suspend fun getTagCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTag(tag: TagEntity): Long

    @Query("DELETE FROM tags WHERE id = :tagId")
    suspend fun deleteTagById(tagId: Long)

    @Query("DELETE FROM tagged_files WHERE tagId = :tagId")
    suspend fun deleteAllFilesForTag(tagId: Long)

    @Query("SELECT * FROM tagged_files ORDER BY addedAt DESC")
    fun observeTaggedFiles(): Flow<List<TaggedFileEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addTaggedFile(item: TaggedFileEntity)

    @Query("DELETE FROM tagged_files WHERE tagId = :tagId AND filePath = :filePath")
    suspend fun removeTaggedFile(tagId: Long, filePath: String)

    @Query("SELECT * FROM cloud_accounts ORDER BY addedAt ASC")
    fun observeCloudAccounts(): Flow<List<CloudAccountEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCloudAccount(account: CloudAccountEntity)

    @Query("DELETE FROM cloud_accounts WHERE id = :id")
    suspend fun deleteCloudAccount(id: String)

    @Query("SELECT * FROM cloud_files ORDER BY isDirectory DESC, addedAt DESC")
    fun observeCloudFiles(): Flow<List<CloudFileEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCloudFiles(files: List<CloudFileEntity>)

    @Query("DELETE FROM cloud_files WHERE uriString = :uriString")
    suspend fun deleteCloudFile(uriString: String)
}

@Database(
    entities = [
        FavoriteEntity::class,
        RecentHistoryEntity::class,
        TrashEntryEntity::class,
        SecureVaultEntity::class,
        TagEntity::class,
        TaggedFileEntity::class,
        CloudAccountEntity::class,
        CloudFileEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class FileMetadataDatabase : RoomDatabase() {
    abstract fun dao(): FileMetadataDao

    companion object {
        @Volatile private var INSTANCE: FileMetadataDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS tags (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        colorHex INTEGER NOT NULL,
                        isPinned INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS tagged_files (
                        tagId INTEGER NOT NULL,
                        filePath TEXT NOT NULL,
                        fileName TEXT NOT NULL,
                        isDirectory INTEGER NOT NULL,
                        addedAt INTEGER NOT NULL,
                        PRIMARY KEY(tagId, filePath)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS cloud_accounts (
                        id TEXT PRIMARY KEY NOT NULL,
                        provider TEXT NOT NULL,
                        displayName TEXT NOT NULL,
                        accountLabel TEXT NOT NULL,
                        endpointUrl TEXT NOT NULL,
                        connected INTEGER NOT NULL,
                        addedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS cloud_files (
                        uriString TEXT PRIMARY KEY NOT NULL,
                        provider TEXT NOT NULL,
                        name TEXT NOT NULL,
                        mimeType TEXT NOT NULL,
                        sizeBytes INTEGER NOT NULL,
                        isDirectory INTEGER NOT NULL,
                        addedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): FileMetadataDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    FileMetadataDatabase::class.java,
                    "folio_metadata.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { INSTANCE = it }
            }
    }
}
