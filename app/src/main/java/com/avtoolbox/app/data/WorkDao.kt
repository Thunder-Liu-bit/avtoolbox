package com.avtoolbox.app.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface WorkDao {
    @Query("SELECT * FROM works ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<WorkEntity>>

    /** 统计某个功能已产出的作品数量，用于生成自增编号。 */
    @Query("SELECT COUNT(*) FROM works WHERE featureTitle = :featureTitle")
    suspend fun countByFeatureTitle(featureTitle: String): Int

    /**
     * 同上，但为阻塞版本 —— Room 禁止在主线程查询，
     * 调用方需自行确保处于后台线程。
     */
    @Query("SELECT COUNT(*) FROM works WHERE featureTitle = :featureTitle")
    fun countByFeatureTitleBlocking(featureTitle: String): Int

    @Insert
    suspend fun insert(work: WorkEntity): Long

    @Delete
    suspend fun delete(work: WorkEntity)

    @Query("DELETE FROM works WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM works WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    /** 回填 uri（老记录按文件名反查后补写）。 */
    @Query("UPDATE works SET uri = :uri WHERE id = :id")
    suspend fun updateUri(id: Long, uri: String)
}
