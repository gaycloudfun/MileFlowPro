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
    val totalGrossEarnings: Double = 0.0,
    val avgDollarsPerMile: Double? = null,
    val taxComparison: TaxEngine.TaxComparisonResult =
        TaxEngine.compareMethods(0.0, 0.0, emptyList()),
    val currentBenefitWeek: BenefitWeekHelper.BenefitWeek =
        BenefitWeekHelper.getBenefitWeek(System.currentTimeMillis()),
    val currentWeekEddEstimate: EddCalculator.EddEstimateResult =
        EddCalculator.estimateWeeklyBenefit(0.0),
    val recentExpenses: List<ExpenseEntity> = emptyList(),
    val allEarnings: List<EarningsEntity> = emptyList(),
    val mileageLogs: List<MileageLogEntity> = emptyList()
)

class MileFlowViewModel(
    private val repository: MileFlowRepository
) : ViewModel() {

    val uiState: StateFlow<MileFlowUiState> = combine(
        repository.allExpenses,
        repository.allEarnings,
        repository.allMileageLogs,
        repository.settings
    ) { expenses, earnings, mileageLogs, settings ->
        val loggedH1 = mileageLogs.filter { it.period == MileagePeriod.H1_2026 }.sumOf { it.miles }
        val loggedH2 = mileageLogs.filter { it.period == MileagePeriod.H2_2026 }.sumOf { it.miles }
        val totalH1 = settings.manualH1Miles + loggedH1
        val totalH2 = settings.manualH2Miles + loggedH2
        val totalMiles = totalH1 + totalH2
        val totalGross = earnings.sumOf { it.grossAmount }
        val dollarsPerMile = if (totalMiles > 0.0) totalGross / totalMiles else null
        val benefitWeek = BenefitWeekHelper.getBenefitWeek(System.currentTimeMillis())
        val eddEstimate = EddCalculator.estimateForBenefitWeek(
            benefitWeekStart = benefitWeek.startDateIso,
            earnings = earnings
        )

        MileFlowUiState(
            h1Miles = totalH1,
            h2Miles = totalH2,
            totalGrossEarnings = totalGross,
            avgDollarsPerMile = dollarsPerMile,
            taxComparison = TaxEngine.compareMethods(
                h1Miles = totalH1,
                h2Miles = totalH2,
                expenses = expenses
            ),
            currentBenefitWeek = benefitWeek,
            currentWeekEddEstimate = eddEstimate,
            recentExpenses = expenses,
            allEarnings = earnings,
            mileageLogs = mileageLogs
        )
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

    fun logExpense(
        amount: Double,
        category: String,
        irsBucket: IrsBucket,
        vendor: String,
        platformTag: PlatformTag,
        receiptUri: String? = null
    ) {
        if (amount <= 0.0) return
        viewModelScope.launch {
            repository.addExpense(
                amount = amount,
                category = category,
                irsBucket = irsBucket,
                vendor = vendor,
                platformTag = platformTag,
                receiptUri = receiptUri
            )
        }
    }

    fun deleteExpense(expense: ExpenseEntity) {
        viewModelScope.launch {
            repository.deleteExpense(expense)
        }
    }

    fun logEarnings(
        grossAmount: Double,
        platformTag: PlatformTag,
        notes: String?
    ) {
        if (grossAmount <= 0.0) return
        viewModelScope.launch {
            repository.addEarnings(
                grossAmount = grossAmount,
                platformTag = platformTag,
                notes = notes
            )
        }
    }

    fun deleteEarnings(earnings: EarningsEntity) {
        viewModelScope.launch {
            repository.deleteEarnings(earnings)
        }
    }

    fun deleteMileageLog(log: MileageLogEntity) {
        viewModelScope.launch {
            repository.deleteMileageLog(log)
        }
    }

    fun logMileage(
        miles: Double,
        platformTag: PlatformTag,
        notes: String? = null
    ) {
        if (miles <= 0.0) return
        viewModelScope.launch {
            repository.addMileageLog(
                miles = miles,
                platformTag = platformTag,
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
