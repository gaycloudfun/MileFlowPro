package com.mileflow.pro

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MileageLogDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(log: MileageLogEntity): Long

    @Delete
    suspend fun deleteLog(log: MileageLogEntity)

    @Query("SELECT * FROM mileage_logs ORDER BY timestamp DESC")
    fun getAllLogs(): Flow<List<MileageLogEntity>>

    @Query("SELECT SUM(miles) FROM mileage_logs WHERE period = :period")
    fun getTotalMilesForPeriod(period: MileagePeriod): Flow<Double?>
}
