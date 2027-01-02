package com.mileflow.pro

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MileFlowUiState(
    val h1Miles: Double = 0.0,
    val h2Miles: Double = 0.0,
    /** The hand-entered part of [h1Miles] and [h2Miles]; the rest comes from mileage logs. */
    val manualH1Miles: Double = 0.0,
    val manualH2Miles: Double = 0.0,
    val totalGrossEarnings: Double = 0.0,
    val avgDollarsPerMile: Double? = null,
    val taxComparison: TaxEngine.TaxComparisonResult =
        TaxEngine.compareMethods(0.0, 0.0, emptyList()),
    val miles2027: Double = 0.0,
    val totalGrossEarnings2027: Double = 0.0,
    val avgDollarsPerMile2027: Double? = null,
    val taxComparison2027: TaxEngine.TaxComparisonResult =
        TaxEngine.compareMethods2027(0.0, emptyList()),
    val currentBenefitWeek: BenefitWeekHelper.BenefitWeek =
        BenefitWeekHelper.getBenefitWeek(System.currentTimeMillis()),
    val currentWeekEddEstimate: EddCalculator.EddEstimateResult =
        EddCalculator.estimateWeeklyBenefit(0.0),
    val recentExpenses: List<ExpenseEntity> = emptyList(),
    val allEarnings: List<EarningsEntity> = emptyList(),
    val mileageLogs: List<MileageLogEntity> = emptyList()
)

internal fun buildUiState(
    expenses: List<ExpenseEntity>,
    earnings: List<EarningsEntity>,
    mileageLogs: List<MileageLogEntity>,
    settings: AppSettingsEntity,
    nowMillis: Long
): MileFlowUiState {
    val loggedH1 = mileageLogs.filter { it.period == MileagePeriod.H1_2026 }.sumOf { it.miles }
    val loggedH2 = mileageLogs.filter { it.period == MileagePeriod.H2_2026 }.sumOf { it.miles }
    val totalH1 = settings.manualH1Miles + loggedH1
    val totalH2 = settings.manualH2Miles + loggedH2
    val totalMiles = totalH1 + totalH2
    val totalGross = earnings
        .filter { TaxEngine.isIn2026(it.tripCompletionTimestamp) }
        .sumOf { it.grossAmount }
    val dollarsPerMile = if (totalMiles > 0.0) totalGross / totalMiles else null

    val miles2027 = mileageLogs.filter { it.period == MileagePeriod.Y2027 }.sumOf { it.miles }
    val totalGross2027 = earnings
        .filter { TaxEngine.isIn2027(it.tripCompletionTimestamp) }
        .sumOf { it.grossAmount }
    val dollarsPerMile2027 = if (miles2027 > 0.0) totalGross2027 / miles2027 else null

    val benefitWeek = BenefitWeekHelper.getBenefitWeek(nowMillis)
    val eddEstimate = EddCalculator.estimateForBenefitWeek(
        benefitWeekStart = benefitWeek.startDateIso,
        earnings = earnings,
        weeklyBenefitAmount = settings.weeklyBenefitAmount
    )

    return MileFlowUiState(
        h1Miles = totalH1,
        h2Miles = totalH2,
        manualH1Miles = settings.manualH1Miles,
        manualH2Miles = settings.manualH2Miles,
        totalGrossEarnings = totalGross,
        avgDollarsPerMile = dollarsPerMile,
        taxComparison = TaxEngine.compareMethods(
            h1Miles = totalH1,
            h2Miles = totalH2,
            expenses = expenses.filter { TaxEngine.isIn2026(it.timestamp) }
        ),
        miles2027 = miles2027,
        totalGrossEarnings2027 = totalGross2027,
        avgDollarsPerMile2027 = dollarsPerMile2027,
        taxComparison2027 = TaxEngine.compareMethods2027(
            miles = miles2027,
            expenses = expenses.filter { TaxEngine.isIn2027(it.timestamp) }
        ),
        currentBenefitWeek = benefitWeek,
        currentWeekEddEstimate = eddEstimate,
        recentExpenses = expenses,
        allEarnings = earnings,
        mileageLogs = mileageLogs
    )
}

class MileFlowViewModel(
    private val repository: MileFlowRepository
) : ViewModel() {

    val uiState: StateFlow<MileFlowUiState> = combine(
        repository.allExpenses,
        repository.allEarnings,
        repository.allMileageLogs,
        repository.settings
    ) { expenses, earnings, mileageLogs, settings ->
        buildUiState(expenses, earnings, mileageLogs, settings, System.currentTimeMillis())
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MileFlowUiState()
    )

    fun updateMileage(h1: Double, h2: Double) {
        viewModelScope.launch {
            repository.saveManualMileage(h1, h2)
        }
    }

    fun updateWeeklyBenefitAmount(amount: Double) {
        viewModelScope.launch {
            repository.saveWeeklyBenefitAmount(amount)
        }
    }

    fun logExpense(
        amount: Double,
        category: String,
        irsBucket: IrsBucket,
        vendor: String,
        platformTag: PlatformTag,
        timestampMillis: Long,
        receiptUri: String? = null,
        onReceiptFailed: () -> Unit = {}
    ) {
        if (amount <= 0.0) return
        viewModelScope.launch {
            val receiptSaved = repository.addExpense(
                amount = amount,
                category = category,
                irsBucket = irsBucket,
                vendor = vendor,
                platformTag = platformTag,
                timestampMillis = timestampMillis,
                receiptUri = receiptUri
            )
            if (!receiptSaved) onReceiptFailed()
        }
    }

    fun deleteExpense(expense: ExpenseEntity, deleteReceipt: Boolean = false) {
        viewModelScope.launch {
            repository.deleteExpense(expense, deleteReceipt = deleteReceipt)
        }
    }

    fun restoreExpense(expense: ExpenseEntity) {
        viewModelScope.launch {
            repository.restoreExpense(expense)
        }
    }

    fun finalizeExpenseDeletion(expense: ExpenseEntity) {
        viewModelScope.launch {
            repository.deleteReceiptFile(expense)
        }
    }

    fun logEarnings(
        grossAmount: Double,
        platformTag: PlatformTag,
        timestampMillis: Long,
        notes: String?
    ) {
        if (grossAmount <= 0.0) return
        viewModelScope.launch {
            repository.addEarnings(
                grossAmount = grossAmount,
                platformTag = platformTag,
                tripCompletionTimestamp = timestampMillis,
                notes = notes
            )
        }
    }

    fun deleteEarnings(earnings: EarningsEntity) {
        viewModelScope.launch {
            repository.deleteEarnings(earnings)
        }
    }

    fun restoreEarnings(earnings: EarningsEntity) {
        viewModelScope.launch {
            repository.restoreEarnings(earnings)
        }
    }

    fun deleteMileageLog(log: MileageLogEntity) {
        viewModelScope.launch {
            repository.deleteMileageLog(log)
        }
    }

    fun restoreMileageLog(log: MileageLogEntity) {
        viewModelScope.launch {
            repository.restoreMileageLog(log)
        }
    }

    fun logMileage(
        miles: Double,
        platformTag: PlatformTag,
        timestampMillis: Long,
        notes: String? = null
    ) {
        if (miles <= 0.0) return
        viewModelScope.launch {
            repository.addMileageLog(
                miles = miles,
                platformTag = platformTag,
                timestampMillis = timestampMillis,
                notes = notes?.trim()?.takeIf { it.isNotEmpty() }
            )
        }
    }

    companion object {
        fun factory(repository: MileFlowRepository): ViewModelProvider.Factory {
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return MileFlowViewModel(repository) as T
                }
            }
        }
    }
}
