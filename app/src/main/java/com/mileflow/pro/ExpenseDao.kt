package com.mileflow.pro

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ExpenseDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExpense(expense: ExpenseEntity): Long

    @Update
    suspend fun updateExpense(expense: ExpenseEntity)

    @Delete
    suspend fun deleteExpense(expense: ExpenseEntity)

    @Query("SELECT * FROM expenses ORDER BY timestamp DESC")
    fun getAllExpenses(): Flow<List<ExpenseEntity>>

    @Query("SELECT * FROM expenses WHERE timestamp >= :startMillis AND timestamp < :endMillis ORDER BY timestamp DESC")
    fun getExpensesBetween(startMillis: Long, endMillis: Long): Flow<List<ExpenseEntity>>

    @Query("SELECT * FROM expenses WHERE irsBucket = :bucket ORDER BY timestamp DESC")
    fun getExpensesByBucket(bucket: IrsBucket): Flow<List<ExpenseEntity>>

    @Query("SELECT * FROM expenses WHERE platformTag = :platformTag ORDER BY timestamp DESC")
    fun getExpensesByPlatform(platformTag: PlatformTag): Flow<List<ExpenseEntity>>

    @Query(
        "SELECT SUM(amount) FROM expenses " +
            "WHERE irsBucket = :bucket AND timestamp >= :startMillis AND timestamp < :endMillis"
    )
    fun getTotalByBucketBetween(
        bucket: IrsBucket,
        startMillis: Long,
        endMillis: Long
    ): Flow<Double?>

    @Query(
        "SELECT SUM(amount) FROM expenses " +
            "WHERE timestamp >= :startMillis AND timestamp < :endMillis"
    )
    fun getTotalBetween(startMillis: Long, endMillis: Long): Flow<Double?>
}
