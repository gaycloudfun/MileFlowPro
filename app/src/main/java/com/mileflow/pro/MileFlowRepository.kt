package com.mileflow.pro

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.ZoneId

/**
 * Single repository layer coordinating local Room storage with
 * [BenefitWeekHelper], [TaxEngine], and [EddCalculator].
 */
class MileFlowRepository(
    private val expenseDao: ExpenseDao,
    private val earningsDao: EarningsDao,
    private val mileageLogDao: MileageLogDao,
    private val appSettingsDao: AppSettingsDao,
    private val receiptStore: ReceiptStore
) {
    val allExpenses: Flow<List<ExpenseEntity>> = expenseDao.getAllExpenses()

    val allEarnings: Flow<List<EarningsEntity>> = earningsDao.getAllEarnings()

    val allMileageLogs: Flow<List<MileageLogEntity>> = mileageLogDao.getAllLogs()

    val settings: Flow<AppSettingsEntity> = appSettingsDao.observeSettings().map { stored ->
        stored ?: AppSettingsEntity()
    }

    fun observeTotalLoggedMiles(period: MileagePeriod): Flow<Double> {
        return mileageLogDao.getTotalMilesForPeriod(period).map { it ?: 0.0 }
    }

    fun observeEarningsForBenefitWeek(benefitWeekStart: String): Flow<List<EarningsEntity>> {
        return earningsDao.getEarningsByBenefitWeek(benefitWeekStart)
    }

    fun observeEddEstimateForWeek(
        benefitWeekStart: String,
        weeklyBenefitAmount: Double = EddCalculator.MAX_WEEKLY_BENEFIT_AMOUNT
    ): Flow<EddCalculator.EddEstimateResult> {
        return earningsDao.getTotalGrossForBenefitWeek(benefitWeekStart).map { total ->
            EddCalculator.estimateWeeklyBenefit(
                grossWeeklyEarnings = total ?: 0.0,
                weeklyBenefitAmount = weeklyBenefitAmount
            )
        }
    }

    suspend fun saveWeeklyBenefitAmount(amount: Double) {
        val current = appSettingsDao.getSettings() ?: AppSettingsEntity()
        val safeWba = amount.coerceIn(0.0, EddCalculator.MAX_WEEKLY_BENEFIT_AMOUNT)
        appSettingsDao.upsertSettings(current.copy(weeklyBenefitAmount = safeWba))
    }

    suspend fun saveManualMileage(h1Miles: Double, h2Miles: Double) {
        val current = appSettingsDao.getSettings() ?: AppSettingsEntity()
        appSettingsDao.upsertSettings(
            current.copy(
                manualH1Miles = h1Miles.coerceAtLeast(0.0),
                manualH2Miles = h2Miles.coerceAtLeast(0.0)
            )
        )
    }

    suspend fun addMileageLog(
        miles: Double,
        platformTag: PlatformTag,
        timestampMillis: Long = System.currentTimeMillis(),
        notes: String? = null,
        zoneId: ZoneId = BenefitWeekHelper.CALIFORNIA_ZONE
    ): Long {
        val log = MileageLogEntity.fromTrip(
            miles = miles,
            platformTag = platformTag,
            timestampMillis = timestampMillis,
            notes = notes,
            zoneId = zoneId
        )
        return mileageLogDao.insertLog(log)
    }

    suspend fun deleteMileageLog(log: MileageLogEntity) {
        mileageLogDao.deleteLog(log)
    }

    suspend fun restoreMileageLog(log: MileageLogEntity) {
        mileageLogDao.insertLog(log)
    }

    /** Returns false when the expense was saved but its receipt photo could not be copied. */
    suspend fun addExpense(
        amount: Double,
        category: String,
        irsBucket: IrsBucket,
        vendor: String,
        platformTag: PlatformTag,
        timestampMillis: Long = System.currentTimeMillis(),
        receiptUri: String? = null
    ): Boolean {
        // The expense matters more than its photo, so save it even if the copy fails.
        val receipt = receiptUri?.let { runCatching { receiptStore.save(it) } }
        val expense = ExpenseEntity(
            timestamp = timestampMillis,
            amount = amount,
            category = category.trim().ifEmpty { "General" },
            irsBucket = irsBucket,
            vendor = vendor.trim().ifEmpty { "Unspecified" },
            receiptUri = receipt?.getOrNull(),
            platformTag = platformTag
        )
        expenseDao.insertExpense(expense)
        return receipt?.isFailure != true
    }

    suspend fun deleteExpense(expense: ExpenseEntity, deleteReceipt: Boolean = true) {
        expenseDao.deleteExpense(expense)
        if (deleteReceipt) {
            expense.receiptUri?.let { receiptStore.delete(it) }
        }
    }

    suspend fun restoreExpense(expense: ExpenseEntity) {
        expenseDao.insertExpense(expense)
    }

    suspend fun deleteReceiptFile(expense: ExpenseEntity) {
        expense.receiptUri?.let { receiptStore.delete(it) }
    }

    suspend fun addEarnings(
        grossAmount: Double,
        platformTag: PlatformTag,
        tripCompletionTimestamp: Long = System.currentTimeMillis(),
        notes: String? = null,
        zoneId: ZoneId = BenefitWeekHelper.CALIFORNIA_ZONE
    ): Long {
        val entry = EarningsEntity.fromTrip(
            tripCompletionTimestamp = tripCompletionTimestamp,
            grossAmount = grossAmount,
            platformTag = platformTag,
            notes = notes?.trim()?.takeIf { it.isNotEmpty() },
            zoneId = zoneId
        )
        return earningsDao.insertEarnings(entry)
    }

    suspend fun deleteEarnings(earnings: EarningsEntity) {
        earningsDao.deleteEarnings(earnings)
    }

    suspend fun restoreEarnings(earnings: EarningsEntity) {
        earningsDao.insertEarnings(earnings)
    }
}
