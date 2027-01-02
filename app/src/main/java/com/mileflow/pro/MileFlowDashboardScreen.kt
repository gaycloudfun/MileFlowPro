package com.mileflow.pro

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val currencyFormat: NumberFormat = NumberFormat.getCurrencyInstance(Locale.US)
private val itemDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, h:mm a")
private val itemTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a")
private const val PREFS_NAME = "mileflow_prefs"
private const val KEY_CUSTOM_GIG_NAME = "custom_gig_service_name"

private val TAX_YEARS = listOf(2026, 2027, 2028)
private val EXPORTABLE_YEARS = listOf(2026, 2027)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MileFlowDashboardScreen(
    viewModel: MileFlowViewModel,
    modifier: Modifier = Modifier,
    sharedImageUri: Uri? = null,
    onConsumeSharedImage: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val receiptStore = remember { ReceiptStore(context.applicationContext) }
    val prefs = remember { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }

    val state by viewModel.uiState.collectAsState()
    val shiftState by ShiftTrackingState.state.collectAsState()
    val detectionState by GigDetectionState.status.collectAsState()

    val defaultYear = remember {
        if (LocalDate.now(BenefitWeekHelper.CALIFORNIA_ZONE).year >= 2027) 2027 else 2026
    }

    var showAddExpenseDialog by remember { mutableStateOf(false) }
    var showAddEarningsDialog by remember { mutableStateOf(false) }
    var showEditMileageDialog by remember { mutableStateOf(false) }
    var showEditBenefitDialog by remember { mutableStateOf(false) }
    var showAutoDetectGuideDialog by remember { mutableStateOf(false) }
    var isParsingScreenshot by remember { mutableStateOf(false) }
    var parsedScreenshot by remember { mutableStateOf<ParsedScreenshotResult?>(null) }
    var mainTab by remember { mutableIntStateOf(0) } // 0 = Dashboard, 1 = IRS Deductions, 2 = CA / Prop 22
    var selectedTaxYear by remember { mutableIntStateOf(defaultYear) }
    var exportYear by remember { mutableIntStateOf(defaultYear) }
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Expenses, 1 = Earnings, 2 = Mileage, 3 = Export
    var customGigName by remember { mutableStateOf(prefs.getString(KEY_CUSTOM_GIG_NAME, "").orEmpty()) }

    var notificationAccessEnabled by remember {
        mutableStateOf(GigDetectionState.isNotificationAccessEnabled(context))
    }

    // Re-check Notification Access every time the user returns from Settings.
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationAccessEnabled = GigDetectionState.isNotificationAccessEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun startScreenshotParse(uri: Uri) {
        if (isParsingScreenshot) return
        isParsingScreenshot = true
        coroutineScope.launch {
            val result = ScreenshotOcrParser.parseUri(context, uri)
            isParsingScreenshot = false
            result.onSuccess { parsed ->
                parsedScreenshot = parsed
            }.onFailure { error ->
                snackbarHostState.showSnackbar(
                    message = "Could not read screenshot: ${error.localizedMessage ?: "try another image"}",
                    duration = SnackbarDuration.Short
                )
            }
        }
    }

    // Automatically parse screenshots shared via Android Share Sheet (ACTION_SEND).
    LaunchedEffect(sharedImageUri) {
        if (sharedImageUri != null) {
            onConsumeSharedImage()
            startScreenshotParse(sharedImageUri)
        }
    }

    val screenshotPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            startScreenshotParse(uri)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results[Manifest.permission.ACCESS_FINE_LOCATION] == true) {
            ShiftTrackingService.start(
                context = context,
                mode = shiftState.mode,
                platformTag = shiftState.platformTag,
                customPlatformName = customGigName.trim().takeIf { it.isNotEmpty() }
            )
        } else {
            ShiftTrackingState.setStatusMessage("Tracking miles needs Precise location. Turn it on in App info → Permissions → Location.")
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "MileFlow Pro",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontSize = 26.sp,
                                lineHeight = 32.sp
                            ),
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Mileage & Expense Tracker",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    TextButton(onClick = { showAutoDetectGuideDialog = true }) {
                        Text("Settings")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("Dashboard", "IRS Deductions", "CA / Prop 22").forEachIndexed { index, label ->
                        FilterChip(
                            selected = mainTab == index,
                            onClick = { mainTab = index },
                            modifier = Modifier.weight(1f),
                            label = {
                                Text(
                                    text = label,
                                    modifier = Modifier.fillMaxWidth(),
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        )
                    }
                }
            }

            if (mainTab == 1) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TAX_YEARS.forEach { year ->
                            FilterChip(
                                selected = selectedTaxYear == year,
                                onClick = { selectedTaxYear = year },
                                modifier = Modifier.weight(1f),
                                label = {
                                    Text(
                                        text = year.toString(),
                                        modifier = Modifier.fillMaxWidth(),
                                        textAlign = TextAlign.Center
                                    )
                                }
                            )
                        }
                    }
                }
                when (selectedTaxYear) {
                    2026 -> item {
                        TaxComparisonCard(
                            year = 2026,
                            comparison = state.taxComparison,
                            avgDollarsPerMile = state.avgDollarsPerMile,
                            totalGrossEarnings = state.totalGrossEarnings,
                            onEditMileage = { showEditMileageDialog = true }
                        )
                    }

                    2027 -> item {
                        TaxComparisonCard(
                            year = 2027,
                            comparison = state.taxComparison2027,
                            avgDollarsPerMile = state.avgDollarsPerMile2027,
                            totalGrossEarnings = state.totalGrossEarnings2027,
                            onEditMileage = null
                        )
                    }

                    else -> item {
                        EmptyStateCard(
                            "No $selectedTaxYear IRS mileage rates or deductions configured yet. Switch to 2026 or 2027 to view totals."
                        )
                    }
                }
            } else if (mainTab == 2) {
                val activeCaYear = if (selectedTaxYear in EXPORTABLE_YEARS) selectedTaxYear else defaultYear
                val activeComparison = if (activeCaYear == 2026) state.taxComparison else state.taxComparison2027
                val activeGross = if (activeCaYear == 2026) state.totalGrossEarnings else state.totalGrossEarnings2027
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        EXPORTABLE_YEARS.forEach { year ->
                            FilterChip(
                                selected = activeCaYear == year,
                                onClick = { selectedTaxYear = year },
                                modifier = Modifier.weight(1f),
                                label = {
                                    Text(
                                        text = year.toString(),
                                        modifier = Modifier.fillMaxWidth(),
                                        textAlign = TextAlign.Center
                                    )
                                }
                            )
                        }
                    }
                }
                item {
                    CaliforniaStatusCard(
                        year = activeCaYear,
                        comparison = activeComparison,
                        totalGrossEarnings = activeGross,
                        benefitWeek = state.currentBenefitWeek,
                        eddEstimate = state.currentWeekEddEstimate,
                        onEditBenefit = { showEditBenefitDialog = true }
                    )
                }
            } else {
                item {
                    GpsShiftCard(
                        shiftState = shiftState,
                        customGigName = customGigName,
                        onCustomGigNameChange = { name ->
                            customGigName = name
                            prefs.edit { putString(KEY_CUSTOM_GIG_NAME, name) }
                        },
                        onModeSelected = { ShiftTrackingState.setMode(it) },
                        onPlatformSelected = { ShiftTrackingState.setPlatformTag(it) },
                        onStartShift = {
                            if (shiftState.mode == ShiftMode.BUSINESS && shiftState.platformTag == PlatformTag.SHARED) {
                                return@GpsShiftCard
                            }
                            val hasFine = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.ACCESS_FINE_LOCATION
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasFine) {
                                ShiftTrackingService.start(
                                    context = context,
                                    mode = shiftState.mode,
                                    platformTag = shiftState.platformTag,
                                    customPlatformName = customGigName.trim().takeIf { it.isNotEmpty() }
                                )
                            } else {
                                val permissions = buildList {
                                    add(Manifest.permission.ACCESS_FINE_LOCATION)
                                    add(Manifest.permission.ACCESS_COARSE_LOCATION)
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        add(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                }.toTypedArray()
                                permissionLauncher.launch(permissions)
                            }
                        },
                        onStopShift = {
                            val wasBusinessShift = shiftState.mode == ShiftMode.BUSINESS
                            ShiftTrackingService.stop(context)
                            if (wasBusinessShift && !notificationAccessEnabled) {
                                coroutineScope.launch {
                                    val result = snackbarHostState.showSnackbar(
                                        message = "Want MileFlow Pro to spot gig shifts automatically next time?",
                                        actionLabel = "Enable",
                                        duration = SnackbarDuration.Long
                                    )
                                    if (result == SnackbarResult.ActionPerformed) {
                                        showAutoDetectGuideDialog = true
                                    }
                                }
                            }
                        }
                    )
                }

                item {
                    AutoDetectStatusLine(
                        enabled = notificationAccessEnabled,
                        lastSummary = detectionState.lastSummary,
                        onClick = { showAutoDetectGuideDialog = true }
                    )
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Button(
                                onClick = { showAddExpenseDialog = true },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("+ Expense")
                            }
                            OutlinedButton(
                                onClick = { showAddEarningsDialog = true },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("+ Earnings")
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                screenshotPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Import Trip Screenshot (OCR)")
                        }
                    }
                }

                item {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        maxItemsInEachRow = 2
                    ) {
                        listOf(
                            "Expenses (${state.recentExpenses.size})",
                            "Earnings (${state.allEarnings.size})",
                            "Mileage (${state.mileageLogs.size})",
                            "Export CSV"
                        ).forEachIndexed { index, label ->
                            FilterChip(
                                selected = selectedTab == index,
                                onClick = { selectedTab = index },
                                modifier = Modifier.weight(1f),
                                label = {
                                    // Large counts spill into the chip's padding instead of wrapping.
                                    Text(
                                        text = label,
                                        modifier = Modifier.fillMaxWidth(),
                                        textAlign = TextAlign.Center,
                                        overflow = TextOverflow.Visible,
                                        softWrap = false
                                    )
                                }
                            )
                        }
                    }
                }

                when (selectedTab) {
                    0 -> {
                        if (state.recentExpenses.isEmpty()) {
                            item {
                                EmptyStateCard("No expenses logged yet. Tap + Expense to add your first Schedule C item.")
                            }
                        } else {
                            items(state.recentExpenses, key = { "exp_${it.id}" }) { expense ->
                                val receiptFile = remember(expense.receiptUri) {
                                    expense.receiptUri?.let { receiptStore.find(it) }
                                }
                                ExpenseRowCard(
                                    expense = expense,
                                    onViewReceipt = receiptFile?.let { file ->
                                        {
                                            try {
                                                context.startActivity(receiptStore.viewIntent(file))
                                            } catch (_: ActivityNotFoundException) {
                                                coroutineScope.launch {
                                                    snackbarHostState.showSnackbar("No app on this phone can open photos.")
                                                }
                                            }
                                        }
                                    },
                                    onDelete = {
                                        viewModel.deleteExpense(expense, deleteReceipt = false)
                                        coroutineScope.launch {
                                            val result = snackbarHostState.showSnackbar(
                                                message = "Removed ${expense.vendor} (${currencyFormat.format(expense.amount)})",
                                                actionLabel = "Undo",
                                                duration = SnackbarDuration.Long
                                            )
                                            if (result == SnackbarResult.ActionPerformed) {
                                                viewModel.restoreExpense(expense)
                                            } else {
                                                viewModel.finalizeExpenseDeletion(expense)
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }

                    1 -> {
                        if (state.allEarnings.isEmpty()) {
                            item {
                                EmptyStateCard("No earnings logged yet. Tap + Earnings or Import Trip Screenshot.")
                            }
                        } else {
                            items(state.allEarnings, key = { "earn_${it.id}" }) { earning ->
                                EarningsRowCard(
                                    earnings = earning,
                                    onDelete = {
                                        viewModel.deleteEarnings(earning)
                                        coroutineScope.launch {
                                            val result = snackbarHostState.showSnackbar(
                                                message = "Removed ${currencyFormat.format(earning.grossAmount)} earnings",
                                                actionLabel = "Undo",
                                                duration = SnackbarDuration.Long
                                            )
                                            if (result == SnackbarResult.ActionPerformed) {
                                                viewModel.restoreEarnings(earning)
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }

                    2 -> {
                        if (state.mileageLogs.isEmpty()) {
                            item {
                                EmptyStateCard("No GPS mileage logs saved yet. Start a Business shift to record miles.")
                            }
                        } else {
                            items(state.mileageLogs, key = { "mi_${it.id}" }) { log ->
                                MileageLogRowCard(
                                    log = log,
                                    onDelete = {
                                        viewModel.deleteMileageLog(log)
                                        coroutineScope.launch {
                                            val result = snackbarHostState.showSnackbar(
                                                message = String.format(Locale.US, "Removed %.2f mi log", log.miles),
                                                actionLabel = "Undo",
                                                duration = SnackbarDuration.Long
                                            )
                                            if (result == SnackbarResult.ActionPerformed) {
                                                viewModel.restoreMileageLog(log)
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }

                    else -> item {
                        ExportCsvCard(
                            selectedYear = exportYear,
                            onYearSelected = { exportYear = it },
                            onExport = {
                                CsvExporter.exportAndShare(
                                    context = context,
                                    expenses = state.recentExpenses,
                                    mileageLogs = state.mileageLogs,
                                    earnings = state.allEarnings,
                                    year = exportYear
                                )
                            }
                        )
                    }
                }
            }
        }
    }

    if (isParsingScreenshot) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Reading Screenshot") },
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                    Text("Running on-device OCR…")
                }
            },
            confirmButton = {}
        )
    }

    parsedScreenshot?.let { parsed ->
        ScreenshotImportDialog(
            parsed = parsed,
            onDismiss = { parsedScreenshot = null },
            onConfirm = { grossAmount, miles, platform, notes, date ->
                val timestamp = entryTimestamp(date)
                viewModel.logEarnings(
                    grossAmount = grossAmount,
                    platformTag = platform,
                    timestampMillis = timestamp,
                    notes = notes
                )
                if (miles != null && miles > 0.0) {
                    viewModel.logMileage(
                        miles = miles,
                        platformTag = platform,
                        timestampMillis = timestamp,
                        notes = notes ?: "Imported from screenshot"
                    )
                }
                parsedScreenshot = null
                coroutineScope.launch {
                    val msg = if (miles != null && miles > 0.0) {
                        "Saved ${currencyFormat.format(grossAmount)} and ${String.format(Locale.US, "%.2f", miles)} mi"
                    } else {
                        "Saved ${currencyFormat.format(grossAmount)} earnings"
                    }
                    snackbarHostState.showSnackbar(message = msg)
                }
            }
        )
    }

    if (showAutoDetectGuideDialog) {
        AutoDetectGuideDialog(
            isCurrentlyEnabled = notificationAccessEnabled,
            onDismiss = { showAutoDetectGuideDialog = false },
            onOpenSettings = {
                showAutoDetectGuideDialog = false
                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
        )
    }

    if (showAddExpenseDialog) {
        AddExpenseDialog(
            onDismiss = { showAddExpenseDialog = false },
            onSave = { amount, category, bucket, vendor, platform, date, receiptUri ->
                viewModel.logExpense(
                    amount, category, bucket, vendor, platform, entryTimestamp(date), receiptUri,
                    onReceiptFailed = {
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar("Expense saved, but the receipt photo could not be copied.")
                        }
                    }
                )
                showAddExpenseDialog = false
            }
        )
    }

    if (showAddEarningsDialog) {
        AddEarningsDialog(
            onDismiss = { showAddEarningsDialog = false },
            onSave = { amount, platform, notes, date ->
                viewModel.logEarnings(amount, platform, entryTimestamp(date), notes)
                showAddEarningsDialog = false
            }
        )
    }

    if (showEditBenefitDialog) {
        EditBenefitDialog(
            current = state.currentWeekEddEstimate.weeklyBenefitAmount,
            onDismiss = { showEditBenefitDialog = false },
            onSave = { amount ->
                viewModel.updateWeeklyBenefitAmount(amount)
                showEditBenefitDialog = false
            }
        )
    }

    if (showEditMileageDialog) {
        EditMileageDialog(
            manualH1 = state.manualH1Miles,
            manualH2 = state.manualH2Miles,
            loggedH1 = state.h1Miles - state.manualH1Miles,
            loggedH2 = state.h2Miles - state.manualH2Miles,
            onDismiss = { showEditMileageDialog = false },
            onSave = { h1, h2 ->
                viewModel.updateMileage(h1, h2)
                showEditMileageDialog = false
            }
        )
    }
}

@Composable
private fun AutoDetectStatusLine(
    enabled: Boolean,
    lastSummary: String?,
    onClick: () -> Unit
) {
    val label = if (enabled) {
        if (!lastSummary.isNullOrBlank()) "Auto-detect: On • $lastSummary" else "Auto-detect: On"
    } else {
        "Auto-detect: Off — Tap to enable"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (enabled) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.error
            }
        )
        Text(
            text = if (enabled) "Settings" else "Enable",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun AutoDetectGuideDialog(
    isCurrentlyEnabled: Boolean,
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isCurrentlyEnabled) "Gig Auto-Detect Settings" else "Enable Gig Auto-Detect") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "1. On the next screen, find and turn on \"MileFlow Pro Gig Detector\".",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "2. Return here — the status updates automatically.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "Tip: If Android grays out the toggle for a sideloaded build, open App Info → ⋮ menu → Allow restricted settings first.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(onClick = onOpenSettings) {
                Text("Open Settings")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun ScreenshotImportDialog(
    parsed: ParsedScreenshotResult,
    onDismiss: () -> Unit,
    onConfirm: (grossAmount: Double, miles: Double?, platform: PlatformTag, notes: String?, date: LocalDate) -> Unit
) {
    var grossText by remember(parsed) {
        mutableStateOf(parsed.grossAmount?.let { String.format(Locale.US, "%.2f", it) }.orEmpty())
    }
    var milesText by remember(parsed) {
        mutableStateOf(parsed.miles?.let { String.format(Locale.US, "%.2f", it) }.orEmpty())
    }
    // Off by default: a running GPS shift already counts these miles.
    var includeMiles by remember(parsed) { mutableStateOf(false) }
    var selectedPlatform by remember(parsed) { mutableStateOf(parsed.platformTag) }
    var notes by remember(parsed) { mutableStateOf(parsed.notes.orEmpty()) }
    var showRawText by remember { mutableStateOf(false) }
    var date by remember(parsed) { mutableStateOf(entryToday()) }

    val parsedGross = parseNumber(grossText)
    val parsedMiles = parseNumber(milesText)
    val canSave = parsedGross != null && parsedGross > 0.0 &&
        (!includeMiles || (parsedMiles != null && parsedMiles > 0.0))

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Confirm Imported Screenshot") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Review extracted values before saving to MileFlow Pro.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = grossText,
                    onValueChange = { grossText = it },
                    label = { Text("Gross Earnings ($)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                EntryDateButton(date = date, onDateChange = { date = it })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = includeMiles,
                        onCheckedChange = { includeMiles = it }
                    )
                    Text("Also log trip miles (only if GPS shift was off)", style = MaterialTheme.typography.bodySmall)
                }
                if (includeMiles) {
                    OutlinedTextField(
                        value = milesText,
                        onValueChange = { milesText = it },
                        label = { Text("Miles (mi)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Platform", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PlatformTag.entries.forEach { platform ->
                        FilterChip(
                            selected = selectedPlatform == platform,
                            onClick = { selectedPlatform = platform },
                            label = { Text(platform.displayName, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                TextButton(
                    onClick = { showRawText = !showRawText },
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Text(if (showRawText) "Hide raw OCR text" else "Show raw OCR text")
                }
                if (showRawText) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = parsed.rawText.ifBlank { "(No text detected)" },
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (parsedGross != null) {
                        val milesToSave = if (includeMiles) parsedMiles?.takeIf { it > 0.0 } else null
                        onConfirm(
                            parsedGross,
                            milesToSave,
                            selectedPlatform,
                            notes.trim().takeIf { it.isNotEmpty() },
                            date
                        )
                    }
                },
                enabled = canSave
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun GpsShiftCard(
    shiftState: ShiftSessionState,
    customGigName: String,
    onCustomGigNameChange: (String) -> Unit,
    onModeSelected: (ShiftMode) -> Unit,
    onPlatformSelected: (PlatformTag) -> Unit,
    onStartShift: () -> Unit,
    onStopShift: () -> Unit
) {
    var elapsedSeconds by remember(shiftState.isTracking, shiftState.startedAtMillis) {
        mutableLongStateOf(0L)
    }

    LaunchedEffect(shiftState.isTracking, shiftState.startedAtMillis) {
        val startedAt = shiftState.startedAtMillis
        while (shiftState.isTracking && startedAt != null) {
            elapsedSeconds = ((System.currentTimeMillis() - startedAt) / 1000L).coerceAtLeast(0L)
            delay(1_000L)
        }
    }

    val platformRows = listOf(
        PlatformTag.UBER_RIDES to PlatformTag.UBER_EATS,
        PlatformTag.UBER_DELIVERY to PlatformTag.LYFT,
        PlatformTag.DOORDASH to PlatformTag.CUSTOM
    )
    val needsPlatformPick = shiftState.mode == ShiftMode.BUSINESS && shiftState.platformTag == PlatformTag.SHARED

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (shiftState.isTracking && shiftState.mode == ShiftMode.BUSINESS) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            }
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "GPS Shift Tracker",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (shiftState.isTracking) {
                            "Live • ${shiftState.mode.displayName} • ${formatElapsedTime(elapsedSeconds)}"
                        } else {
                            "Ready"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = String.format(Locale.US, "%.2f mi", shiftState.accumulatedMiles),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ShiftMode.entries.forEach { mode ->
                    FilterChip(
                        selected = shiftState.mode == mode,
                        onClick = { if (!shiftState.isTracking) onModeSelected(mode) },
                        enabled = !shiftState.isTracking || shiftState.mode == mode,
                        modifier = Modifier.weight(1f),
                        label = {
                            Text(
                                text = mode.displayName,
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.Center
                            )
                        }
                    )
                }
            }

            val servicesEnabled = shiftState.mode == ShiftMode.BUSINESS && !shiftState.isTracking
            Column(
                modifier = Modifier.padding(top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                platformRows.forEach { (left, right) ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(left, right).forEach { platform ->
                            val chipLabel = if (platform == PlatformTag.CUSTOM && customGigName.isNotBlank()) {
                                customGigName
                            } else {
                                platform.displayName
                            }
                            FilterChip(
                                selected = shiftState.mode == ShiftMode.BUSINESS && shiftState.platformTag == platform,
                                onClick = { if (servicesEnabled) onPlatformSelected(platform) },
                                enabled = servicesEnabled || (shiftState.isTracking && shiftState.mode == ShiftMode.BUSINESS && shiftState.platformTag == platform),
                                modifier = Modifier.weight(1f),
                                label = {
                                    Text(
                                        text = chipLabel,
                                        modifier = Modifier.fillMaxWidth(),
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            )
                        }
                    }
                }
                if (shiftState.platformTag == PlatformTag.CUSTOM && !shiftState.isTracking) {
                    OutlinedTextField(
                        value = customGigName,
                        onValueChange = onCustomGigNameChange,
                        enabled = shiftState.mode == ShiftMode.BUSINESS,
                        label = { Text("Custom gig service name") },
                        placeholder = { Text("e.g., Instacart, Amazon Flex") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            if (needsPlatformPick && !shiftState.isTracking) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Pick a gig service above before starting a business shift.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            shiftState.statusMessage?.let { message ->
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (shiftState.isTracking) {
                Button(
                    onClick = onStopShift,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text(
                        if (shiftState.mode == ShiftMode.BUSINESS) "Stop & Save Business Shift"
                        else "Stop Personal Shift"
                    )
                }
            } else {
                Button(
                    onClick = onStartShift,
                    enabled = !needsPlatformPick,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (needsPlatformPick) "Select a Platform to Start"
                        else "Start ${shiftState.mode.displayName} Shift"
                    )
                }
            }
        }
    }
}

@Composable
private fun TaxComparisonCard(
    year: Int,
    comparison: TaxEngine.TaxComparisonResult,
    avgDollarsPerMile: Double?,
    totalGrossEarnings: Double,
    onEditMileage: (() -> Unit)?
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "$year IRS Deductions",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(16.dp))
            Column(
                modifier = if (onEditMileage != null) {
                    Modifier
                        .fillMaxWidth()
                        .clickable(onClickLabel = "Edit miles", onClick = onEditMileage)
                } else {
                    Modifier.fillMaxWidth()
                }
            ) {
                Text(
                    text = if (onEditMileage != null) "Miles (tap to edit)" else "Miles",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = if (year == 2026) {
                        "H1: ${formatMiles(comparison.h1Miles)} mi (@$0.725)\n" +
                            "H2: ${formatMiles(comparison.h2Miles)} mi (@$0.76)"
                    } else {
                        "Total: ${formatMiles(comparison.totalMiles)} mi (@$0.765)"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            MetricRow("Standard Mileage Total", currencyFormat.format(comparison.standardMethodTotal))
            MetricRow("Actual Expenses Total", currencyFormat.format(comparison.actualMethodTotal))
            MetricRow(
                "Standalone + Tolls/Parking",
                currencyFormat.format(comparison.standaloneDeductible + comparison.tollsAndParking)
            )
            MetricRow(
                "Avg Earnings / Mile (${currencyFormat.format(totalGrossEarnings)} gross)",
                avgDollarsPerMile?.let { String.format(Locale.US, "$%.2f/mi", it) } ?: "—"
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            val recommendedLabel = when (comparison.recommendedMethod) {
                TaxEngine.DeductionMethod.STANDARD_MILEAGE -> "Standard Mileage"
                TaxEngine.DeductionMethod.ACTUAL_EXPENSES -> "Actual Expenses"
            }
            MetricRow(
                label = "Best: $recommendedLabel",
                value = "+${currencyFormat.format(comparison.advantageAmount)}",
                emphasize = true
            )
        }
    }
}

@Composable
private fun CaliforniaStatusCard(
    year: Int,
    comparison: TaxEngine.TaxComparisonResult,
    totalGrossEarnings: Double,
    benefitWeek: BenefitWeekHelper.BenefitWeek,
    eddEstimate: EddCalculator.EddEstimateResult,
    onEditBenefit: () -> Unit
) {
    val bestDeduction = maxOf(comparison.standardMethodTotal, comparison.actualMethodTotal)
    val estimatedNetProfitOrLoss = totalGrossEarnings - bestDeduction
    val weekRangeFormatter = remember { DateTimeFormatter.ofPattern("MMM d") }
    val weekLabel = "${benefitWeek.startDate.format(weekRangeFormatter)} – ${benefitWeek.endDate.format(weekRangeFormatter)}"

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "California Form 540 • Miles • EDD ($year)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(8.dp))
            MetricRow(
                label = "Form 540 Est. Net Profit / (Loss)",
                value = currencyFormat.format(estimatedNetProfitOrLoss)
            )
            Text(
                text = "Pre-tax estimate ($year gross minus best $year deduction).",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            MetricRow(
                label = "Total Shift Miles",
                value = "${formatMiles(comparison.totalMiles)} mi"
            )
            Text(
                text = "Not Prop 22 engaged miles. Check Uber, Lyft, or DoorDash statements for your Prop 22 earnings guarantee.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            Text(
                text = "EDD Week ($weekLabel, Sun–Sat)",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(4.dp))
            MetricRow("Week Gross Earnings", currencyFormat.format(eddEstimate.grossWeeklyEarnings))
            MetricRow("Disregarded (EDD rule)", currencyFormat.format(eddEstimate.disregardedEarnings))
            MetricRow(
                label = "Est. Benefit (${currencyFormat.format(eddEstimate.weeklyBenefitAmount)} WBA)",
                value = if (eddEstimate.isFullyReduced) "$0.00 (fully reduced)" else currencyFormat.format(eddEstimate.estimatedBenefitPayment),
                emphasize = true
            )
            TextButton(onClick = onEditBenefit) {
                Text("Edit weekly benefit amount")
            }
        }
    }
}

@Composable
private fun ExpenseRowCard(
    expense: ExpenseEntity,
    onViewReceipt: (() -> Unit)?,
    onDelete: () -> Unit
) {
    val dateLabel = Instant.ofEpochMilli(expense.timestamp)
        .atZone(BenefitWeekHelper.CALIFORNIA_ZONE)
        .format(itemDateFormatter)
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${expense.vendor} • ${expense.category}",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "${expense.platformTag.displayName} • ${expense.irsBucket.name.replace('_', ' ')}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val metaText = if (!expense.receiptUri.isNullOrBlank() && onViewReceipt == null) {
                    "$dateLabel • Receipt photo not kept"
                } else {
                    dateLabel
                }
                Text(
                    text = metaText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (onViewReceipt != null) {
                    TextButton(onClick = onViewReceipt, contentPadding = PaddingValues(0.dp)) {
                        Text("View receipt", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = currencyFormat.format(expense.amount),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                TextButton(onClick = onDelete, contentPadding = PaddingValues(0.dp)) {
                    Text("Remove", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun EarningsRowCard(
    earnings: EarningsEntity,
    onDelete: () -> Unit
) {
    val dateLabel = Instant.ofEpochMilli(earnings.tripCompletionTimestamp)
        .atZone(BenefitWeekHelper.CALIFORNIA_ZONE)
        .format(itemDateFormatter)
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = earnings.platformTag.displayName,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = earnings.notes ?: "Gross trip earnings",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = dateLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = currencyFormat.format(earnings.grossAmount),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                TextButton(onClick = onDelete, contentPadding = PaddingValues(0.dp)) {
                    Text("Remove", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun MileageLogRowCard(
    log: MileageLogEntity,
    onDelete: () -> Unit
) {
    val startZoned = Instant.ofEpochMilli(log.timestamp).atZone(BenefitWeekHelper.CALIFORNIA_ZONE)
    val startLabel = startZoned.format(itemDateFormatter)
    val timeLabel = log.endedAtMillis?.let { endMillis ->
        val endZoned = Instant.ofEpochMilli(endMillis).atZone(BenefitWeekHelper.CALIFORNIA_ZONE)
        val endLabel = endZoned.format(itemTimeFormatter)
        val durationMin = ((endMillis - log.timestamp) / 60_000L).coerceAtLeast(0L)
        val durationStr = if (durationMin >= 60L) {
            "${durationMin / 60L}h ${durationMin % 60L}m"
        } else {
            "${durationMin} min"
        }
        "$startLabel – $endLabel ($durationStr)"
    } ?: startLabel

    val periodLabel = when (log.period) {
        MileagePeriod.H1_2026 -> "H1 2026 ($0.725/mi)"
        MileagePeriod.H2_2026 -> "H2 2026 ($0.76/mi)"
        MileagePeriod.Y2027 -> "2027 ($0.765/mi)"
        MileagePeriod.OUTSIDE_2026 -> "Outside 2026–2027"
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = log.platformTag.displayName,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "${log.notes ?: "Business trip"} • $periodLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = timeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = String.format(Locale.US, "%.2f mi", log.miles),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                TextButton(onClick = onDelete, contentPadding = PaddingValues(0.dp)) {
                    Text("Remove", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun ExportCsvCard(
    selectedYear: Int,
    onYearSelected: (Int) -> Unit,
    onExport: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Export expenses, earnings, and mileage as CSV files.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EXPORTABLE_YEARS.forEach { year ->
                    FilterChip(
                        selected = selectedYear == year,
                        onClick = { onYearSelected(year) },
                        modifier = Modifier.weight(1f),
                        label = {
                            Text(
                                text = year.toString(),
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.Center
                            )
                        }
                    )
                }
            }
            Button(onClick = onExport, modifier = Modifier.fillMaxWidth()) {
                Text("Export $selectedYear CSV")
            }
        }
    }
}

@Composable
private fun EmptyStateCard(message: String) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = message,
            modifier = Modifier.padding(16.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun MetricRow(
    label: String,
    value: String,
    emphasize: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = if (emphasize) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall,
            fontWeight = if (emphasize) FontWeight.SemiBold else FontWeight.Normal
        )
        Text(
            text = value,
            style = if (emphasize) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
            fontWeight = if (emphasize) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun AddExpenseDialog(
    onDismiss: () -> Unit,
    onSave: (Double, String, IrsBucket, String, PlatformTag, LocalDate, String?) -> Unit
) {
    var amountText by remember { mutableStateOf("") }
    var vendor by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("") }
    var selectedBucket by remember { mutableStateOf(IrsBucket.STANDALONE_DEDUCTIBLE) }
    var selectedPlatform by remember { mutableStateOf(PlatformTag.SHARED) }
    var receiptUri by remember { mutableStateOf<String?>(null) }
    var date by remember { mutableStateOf(entryToday()) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        receiptUri = uri?.toString()
    }

    val parsedAmount = parseNumber(amountText)
    val canSave = parsedAmount != null && parsedAmount > 0.0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log Expense") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("Amount ($)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                EntryDateButton(date = date, onDateChange = { date = it })
                OutlinedTextField(
                    value = vendor,
                    onValueChange = { vendor = it },
                    label = { Text("Vendor") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it },
                    label = { Text("Category (e.g., Toll, Charging, Phone)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (receiptUri != null) "Receipt Attached (Change)" else "Attach Receipt Photo")
                }
                Text("IRS Bucket", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IrsBucket.entries.forEach { bucket ->
                        FilterChip(
                            selected = selectedBucket == bucket,
                            onClick = { selectedBucket = bucket },
                            label = {
                                Text(
                                    when (bucket) {
                                        IrsBucket.STANDALONE_DEDUCTIBLE -> "Standalone"
                                        IrsBucket.TOLLS_AND_PARKING -> "Tolls/Parking"
                                        IrsBucket.VEHICLE_OPERATING_ACTUAL -> "Vehicle Actual"
                                    }
                                )
                            }
                        )
                    }
                }
                Text("Platform", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PlatformTag.entries.forEach { platform ->
                        FilterChip(
                            selected = selectedPlatform == platform,
                            onClick = { selectedPlatform = platform },
                            label = { Text(platform.displayName) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (parsedAmount != null) {
                        onSave(parsedAmount, category, selectedBucket, vendor, selectedPlatform, date, receiptUri)
                    }
                },
                enabled = canSave
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun AddEarningsDialog(
    onDismiss: () -> Unit,
    onSave: (Double, PlatformTag, String?, LocalDate) -> Unit
) {
    var grossText by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var selectedPlatform by remember { mutableStateOf(PlatformTag.UBER_RIDES) }
    var date by remember { mutableStateOf(entryToday()) }

    val parsedGross = parseNumber(grossText)
    val canSave = parsedGross != null && parsedGross > 0.0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log Gross Earnings") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Gross platform earnings are stored separately from expenses.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = grossText,
                    onValueChange = { grossText = it },
                    label = { Text("Gross Amount ($)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                EntryDateButton(date = date, onDateChange = { date = it })
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Platform", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PlatformTag.entries.forEach { platform ->
                        FilterChip(
                            selected = selectedPlatform == platform,
                            onClick = { selectedPlatform = platform },
                            label = { Text(platform.displayName) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (parsedGross != null) {
                        onSave(parsedGross, selectedPlatform, notes, date)
                    }
                },
                enabled = canSave
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun EditMileageDialog(
    manualH1: Double,
    manualH2: Double,
    loggedH1: Double,
    loggedH2: Double,
    onDismiss: () -> Unit,
    onSave: (Double, Double) -> Unit
) {
    var h1Text by remember { mutableStateOf(if (manualH1 > 0.0) manualH1.toString() else "") }
    var h2Text by remember { mutableStateOf(if (manualH2 > 0.0) manualH2.toString() else "") }
    val h1 = if (h1Text.isBlank()) 0.0 else parseNumber(h1Text)
    val h2 = if (h2Text.isBlank()) 0.0 else parseNumber(h2Text)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("2026 Business Mileage") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Enter only miles that aren't in your Mileage list. Listed miles are added for you.")
                OutlinedTextField(
                    value = h1Text,
                    onValueChange = { h1Text = it },
                    label = { Text("Jan 1 – Jun 30 miles ($0.725/mi)") },
                    supportingText = { Text("Plus ${formatMiles(loggedH1)} mi from your list") },
                    isError = h1 == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = h2Text,
                    onValueChange = { h2Text = it },
                    label = { Text("Jul 1 – Dec 31 miles ($0.76/mi)") },
                    supportingText = { Text("Plus ${formatMiles(loggedH2)} mi from your list") },
                    isError = h2 == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { if (h1 != null && h2 != null) onSave(h1, h2) },
                enabled = h1 != null && h2 != null
            ) {
                Text("Update")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun EditBenefitDialog(
    current: Double,
    onDismiss: () -> Unit,
    onSave: (Double) -> Unit
) {
    var text by remember { mutableStateOf(String.format(Locale.US, "%.2f", current)) }
    val amount = parseNumber(text)?.takeIf { it > 0.0 && it <= EddCalculator.MAX_WEEKLY_BENEFIT_AMOUNT }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Weekly Benefit Amount") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Amount from your EDD award notice") },
                supportingText = { Text("Up to $450") },
                isError = amount == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(onClick = { amount?.let(onSave) }, enabled = amount != null) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

private fun formatMiles(miles: Double): String {
    return String.format(Locale.US, "%.1f", miles)
}

private fun formatElapsedTime(totalSeconds: Long): String {
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}
