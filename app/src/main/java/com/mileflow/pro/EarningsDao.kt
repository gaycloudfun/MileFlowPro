package com.mileflow.pro

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface EarningsDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEarnings(earnings: EarningsEntity): Long

    @Update
    suspend fun updateEarnings(earnings: EarningsEntity)

    @Delete
    suspend fun deleteEarnings(earnings: EarningsEntity)

    @Query("SELECT * FROM earnings ORDER BY tripCompletionTimestamp DESC")
    fun getAllEarnings(): Flow<List<EarningsEntity>>

    @Query(
        "SELECT * FROM earnings " +
            "WHERE benefitWeekStart = :benefitWeekStart " +
            "ORDER BY tripCompletionTimestamp DESC"
    )
    fun getEarningsByBenefitWeek(benefitWeekStart: String): Flow<List<EarningsEntity>>

    @Query(
        "SELECT SUM(grossAmount) FROM earnings " +
            "WHERE benefitWeekStart = :benefitWeekStart"
    )
    fun getTotalGrossForBenefitWeek(benefitWeekStart: String): Flow<Double?>

    @Query(
        "SELECT * FROM earnings " +
            "WHERE platformTag = :platformTag " +
            "ORDER BY tripCompletionTimestamp DESC"
    )
    fun getEarningsByPlatform(platformTag: PlatformTag): Flow<List<EarningsEntity>>

    @Query(
        "SELECT * FROM earnings " +
            "WHERE tripCompletionTimestamp >= :startMillis AND tripCompletionTimestamp < :endMillis " +
            "ORDER BY tripCompletionTimestamp DESC"
    )
    fun getEarningsBetween(startMillis: Long, endMillis: Long): Flow<List<EarningsEntity>>

    @Query(
        "SELECT SUM(grossAmount) FROM earnings " +
            "WHERE tripCompletionTimestamp >= :startMillis AND tripCompletionTimestamp < :endMillis"
    )
    fun getTotalGrossBetween(startMillis: Long, endMillis: Long): Flow<Double?>
}
