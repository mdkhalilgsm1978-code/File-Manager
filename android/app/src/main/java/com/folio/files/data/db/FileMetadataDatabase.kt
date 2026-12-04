package com.folio.files.data.db

import android.content.Context
import androidx.room.*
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
}

@Database(
    entities = [
        FavoriteEntity::class,
        RecentHistoryEntity::class,
        TrashEntryEntity::class,
        SecureVaultEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class FileMetadataDatabase : RoomDatabase() {
    abstract fun dao(): FileMetadataDao

    companion object {
        @Volatile private var INSTANCE: FileMetadataDatabase? = null

        fun getInstance(context: Context): FileMetadataDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    FileMetadataDatabase::class.java,
                    "folio_metadata.db"
                ).build().also { INSTANCE = it }
            }
    }
}
