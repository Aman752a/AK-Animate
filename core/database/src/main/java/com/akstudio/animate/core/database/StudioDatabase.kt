package com.akstudio.animate.core.database

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "project_index")
data class ProjectIndexEntity(
  @PrimaryKey val projectId: String,
  val projectName: String,
  val filePath: String,
  val canvasWidth: Int,
  val canvasHeight: Int,
  val fps: Int,
  val sceneCount: Int,
  val hasAutoSaveRecovery: Boolean = false,
  val autoSavePath: String? = null,
  val createdAtMillis: Long,
  val updatedAtMillis: Long,
)

@Dao
interface ProjectIndexDao {
  @Query("SELECT * FROM project_index ORDER BY updatedAtMillis DESC")
  fun observeAllProjects(): Flow<List<ProjectIndexEntity>>

  @Query("SELECT * FROM project_index WHERE projectId = :projectId LIMIT 1")
  suspend fun getById(projectId: String): ProjectIndexEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(entity: ProjectIndexEntity)

  @Query("UPDATE project_index SET projectName = :newName, updatedAtMillis = :updatedAt WHERE projectId = :projectId")
  suspend fun rename(projectId: String, newName: String, updatedAt: Long)

  @Query("UPDATE project_index SET hasAutoSaveRecovery = :hasRecovery, autoSavePath = :autoSavePath WHERE projectId = :projectId")
  suspend fun updateAutoSaveStatus(projectId: String, hasRecovery: Boolean, autoSavePath: String?)

  @Query("DELETE FROM project_index WHERE projectId = :projectId")
  suspend fun deleteById(projectId: String)
}

@Database(
  entities = [ProjectIndexEntity::class],
  version = 1,
  exportSchema = false,
)
abstract class StudioDatabase : RoomDatabase() {
  abstract fun projectIndexDao(): ProjectIndexDao

  companion object {
    @Volatile private var instance: StudioDatabase? = null

    fun create(context: Context): StudioDatabase =
      Room.databaseBuilder(
        context.applicationContext,
        StudioDatabase::class.java,
        "ak_animate_studio.db",
      ).build()

    fun getInstance(context: Context): StudioDatabase =
      instance ?: synchronized(this) {
        instance ?: create(context).also { instance = it }
      }
  }
}

class ProjectIndexRepository(private val dao: ProjectIndexDao) {
  val recentProjects: Flow<List<ProjectIndexEntity>> = dao.observeAllProjects()

  suspend fun getProjectMeta(projectId: String): ProjectIndexEntity? = dao.getById(projectId)

  suspend fun upsertProjectMeta(entity: ProjectIndexEntity) = dao.upsert(entity)

  suspend fun renameProject(projectId: String, newName: String, updatedAt: Long = System.currentTimeMillis()) =
    dao.rename(projectId, newName, updatedAt)

  suspend fun updateAutoSave(projectId: String, hasRecovery: Boolean, autoSavePath: String?) =
    dao.updateAutoSaveStatus(projectId, hasRecovery, autoSavePath)

  suspend fun deleteProjectMeta(projectId: String) = dao.deleteById(projectId)
}
