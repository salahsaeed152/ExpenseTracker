package com.ward.expensetracker.feature.reports.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ward.expensetracker.domain.model.DuplicateLedgerEntryException
import com.ward.expensetracker.domain.model.InconsistentTransferFeeException
import com.ward.expensetracker.feature.reports.domain.model.ReportLedgerSnapshot
import com.ward.expensetracker.feature.reports.domain.model.ReportPeriod
import com.ward.expensetracker.feature.reports.domain.model.ReportPeriodPreset
import com.ward.expensetracker.feature.reports.domain.usecase.CalculateFinancialReportUseCase
import com.ward.expensetracker.feature.reports.domain.repository.ReportSnapshotRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class ReportsViewModel internal constructor(
    private val reportSnapshotRepository: ReportSnapshotRepository,
    private val calculateFinancialReportUseCase: CalculateFinancialReportUseCase,
    private val computationDispatcher: CoroutineDispatcher,
    private val todayProvider: (ZoneId) -> LocalDate,
    private val zoneIdProvider: () -> ZoneId
) : ViewModel() {

    @Inject
    constructor(
        reportSnapshotRepository: ReportSnapshotRepository,
        calculateFinancialReportUseCase: CalculateFinancialReportUseCase
    ) : this(
        reportSnapshotRepository = reportSnapshotRepository,
        calculateFinancialReportUseCase = calculateFinancialReportUseCase,
        computationDispatcher = Dispatchers.Default,
        todayProvider = { zone -> LocalDate.now(zone) },
        zoneIdProvider = { ZoneId.systemDefault() }
    )

    private var lastObservedZoneId: ZoneId = zoneIdProvider()
    private var lastObservedToday: LocalDate = todayProvider(lastObservedZoneId)

    private val initialPeriod: ReportPeriod = ReportPeriod.resolve(
        preset = ReportPeriodPreset.THIS_MONTH,
        zoneId = lastObservedZoneId,
        today = lastObservedToday
    )

    private val _uiState = MutableStateFlow(ReportsUiState(period = initialPeriod))
    val uiState: StateFlow<ReportsUiState> = _uiState.asStateFlow()

    private var selectedPeriod: ReportPeriod = initialPeriod
    private var selectedCategoryTab: ReportCategoryTab = ReportCategoryTab.EXPENSE

    private var latestSnapshot: ReportLedgerSnapshot? = null
    private var observationError: ReportsObservationError? = null
    private var calculationError: ReportsObservationError? = null
    private var activeBalancesWarning: BalancesWarningKind? = null

    private var errorDismissed = false
    private var balancesWarningDismissed = false

    private var snapshotJob: Job? = null
    private var calculationJob: Job? = null
    private var latestRequestId = 0L

    init {
        startSnapshotObservation()
    }

    fun selectPreset(preset: ReportPeriodPreset) {
        if (preset == ReportPeriodPreset.CUSTOM) {
            _uiState.update { it.copy(showCustomDatePicker = true) }
            return
        }
        val zone = zoneIdProvider()
        val today = todayProvider(zone)
        lastObservedZoneId = zone
        lastObservedToday = today
        val next = ReportPeriod.resolve(
            preset = preset,
            zoneId = zone,
            today = today
        )
        applyPeriod(next)
    }

    fun selectCustomDateRange(startMillis: Long, endMillis: Long) {
        val zone = zoneIdProvider()
        lastObservedZoneId = zone
        lastObservedToday = todayProvider(zone)
        val next = ReportPeriod.fromUtcPickerMillis(
            startMillis = startMillis,
            endMillis = endMillis,
            zoneId = zone
        )
        _uiState.update { it.copy(showCustomDatePicker = false) }
        applyPeriod(next)
    }

    fun dismissCustomDatePicker() {
        _uiState.update { it.copy(showCustomDatePicker = false) }
    }

    fun stepPreviousPeriod() {
        if (!selectedPeriod.canStep) return
        applyPeriod(selectedPeriod.stepPrevious())
    }

    fun stepNextPeriod() {
        if (!selectedPeriod.canStep) return
        applyPeriod(selectedPeriod.stepNext())
    }

    fun selectCategoryTab(tab: ReportCategoryTab) {
        if (selectedCategoryTab == tab) return
        selectedCategoryTab = tab
        _uiState.update { it.copy(selectedCategoryTab = tab) }
    }

    /**
     * Refreshes the active preset period if the device crossed midnight or changed time zone
     * while the screen was backgrounded. Custom ranges only update their time zone if changed.
     */
    fun refreshClockIfNeeded() {
        val currentZone = zoneIdProvider()
        val currentToday = todayProvider(currentZone)
        if (currentZone == lastObservedZoneId && currentToday == lastObservedToday) return

        val previousZone = lastObservedZoneId
        lastObservedZoneId = currentZone
        lastObservedToday = currentToday

        val next = when (selectedPeriod.preset) {
            ReportPeriodPreset.CUSTOM -> {
                if (currentZone != previousZone) {
                    selectedPeriod.copy(zoneId = currentZone)
                } else {
                    return
                }
            }
            else -> ReportPeriod.resolve(
                preset = selectedPeriod.preset,
                zoneId = currentZone,
                today = currentToday
            )
        }
        applyPeriod(next)
    }

    fun retry() {
        errorDismissed = false
        balancesWarningDismissed = false
        if (observationError != null || snapshotJob?.isActive != true) {
            startSnapshotObservation()
        } else {
            scheduleCalculation()
        }
    }

    fun dismissError() {
        errorDismissed = true
        publishStatusOnly()
    }

    fun dismissBalancesWarning() {
        balancesWarningDismissed = true
        publishStatusOnly()
    }

    private fun applyPeriod(period: ReportPeriod) {
        if (selectedPeriod == period) return
        selectedPeriod = period
        errorDismissed = false
        balancesWarningDismissed = false
        _uiState.update {
            it.copy(
                period = period,
                isRecalculating = latestSnapshot != null
            )
        }
        if (latestSnapshot != null) {
            scheduleCalculation()
        }
    }

    private fun startSnapshotObservation() {
        snapshotJob?.cancel()
        observationError = null
        calculationError = null
        snapshotJob = viewModelScope.launch {
            reportSnapshotRepository.observeSnapshot()
                .catch { failure ->
                    if (failure is CancellationException) throw failure
                    observationError = ReportsObservationError.UNEXPECTED
                    errorDismissed = false
                    calculationJob?.cancel()
                    publishStatusOnly(isLoading = false, isRecalculating = false)
                }
                .collect { snapshot ->
                    latestSnapshot = snapshot
                    observationError = null
                    scheduleCalculation()
                }
        }
    }

    private fun scheduleCalculation() {
        val snapshot = latestSnapshot ?: return

        // Cancel any in-flight calculation for a superseded period or stale snapshot.
        calculationJob?.cancel()
        val requestId = ++latestRequestId
        val periodSnapshot = selectedPeriod

        _uiState.update { current ->
            current.copy(
                period = periodSnapshot,
                isLoading = current.report == null,
                isRecalculating = current.report != null
            )
        }

        calculationJob = viewModelScope.launch {
            val reportResult = try {
                val computed = withContext(computationDispatcher) {
                    calculateFinancialReportUseCase(
                        transactions = snapshot.transactions,
                        period = periodSnapshot,
                        accounts = snapshot.accounts,
                        categories = snapshot.categories,
                        openingBalances = snapshot.openingBalances,
                        categoriesObserved = true,
                        includeBalances = true
                    )
                }
                Result.success(computed)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: Exception) {
                Result.failure(failure)
            }

            if (requestId != latestRequestId) return@launch

            reportResult.fold(
                onSuccess = { computed ->
                    calculationError = null
                    activeBalancesWarning = if (computed.balancesError != null) {
                        BalancesWarningKind.DATA_INTEGRITY
                    } else {
                        null
                    }
                    _uiState.update {
                        it.copy(
                            period = periodSnapshot,
                            selectedCategoryTab = selectedCategoryTab,
                            report = computed,
                            isLoading = false,
                            isRecalculating = false,
                            hasObservedSnapshot = true,
                            observationError = if (errorDismissed) null else observationError,
                            isReportStale = observationError != null,
                            balancesWarning = if (balancesWarningDismissed) null else activeBalancesWarning
                        )
                    }
                },
                onFailure = { failure ->
                    calculationError = failure.toObservationError()
                    errorDismissed = false
                    publishStatusOnly(isLoading = false, isRecalculating = false)
                }
            )
        }
    }

    private fun publishStatusOnly(
        isLoading: Boolean = _uiState.value.isLoading && latestSnapshot == null && observationError == null,
        isRecalculating: Boolean = _uiState.value.isRecalculating
    ) {
        val activeError = observationError ?: calculationError
        _uiState.update { current ->
            current.copy(
                period = selectedPeriod,
                selectedCategoryTab = selectedCategoryTab,
                isLoading = isLoading,
                isRecalculating = isRecalculating,
                hasObservedSnapshot = latestSnapshot != null,
                observationError = if (errorDismissed) null else activeError,
                isReportStale = current.report != null && activeError != null,
                balancesWarning = if (balancesWarningDismissed) null else activeBalancesWarning
            )
        }
    }

    private fun Throwable.toObservationError(): ReportsObservationError = when (this) {
        is InconsistentTransferFeeException -> ReportsObservationError.INCONSISTENT_TRANSFER_FEE
        is DuplicateLedgerEntryException -> ReportsObservationError.DUPLICATE_ENTRY
        is ArithmeticException -> ReportsObservationError.OVERFLOW
        else -> ReportsObservationError.UNEXPECTED
    }
}
