package com.example.ui

import android.content.ActivityNotFoundException
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.R
import com.example.auth.signOutUser
import com.example.data.UserPreferencesRepository
import com.example.data.local.MintLedgerDatabase
import com.example.model.CategoryBudget
import com.example.model.Expense
import com.example.model.PaymentSource
import com.example.ui.components.AmbiguousUpiConfirmationDialog
import com.example.ui.components.BudgetEditDialog
import com.example.ui.components.DeviceUpiStatusDialog
import com.example.ui.components.ManualExpenseSheet
import com.example.ui.components.OptionalSignInDialog
import com.example.ui.components.UpiPaySheet
import com.example.ui.screens.AnalyticsScreen
import com.example.ui.screens.BudgetsScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.SettingsScreen
import com.example.upi.UpiLauncherService
import com.example.util.JsonBackupManager
import com.example.viewmodel.ExpenseTrackerViewModel

enum class AppTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    LEDGER(R.string.nav_home, Icons.Rounded.ReceiptLong, Icons.Outlined.ReceiptLong),
    ANALYTICS(R.string.nav_analytics, Icons.Rounded.BarChart, Icons.Outlined.BarChart),
    BUDGETS(R.string.nav_budgets, Icons.Rounded.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet),
    SETTINGS(R.string.nav_settings, Icons.Rounded.Settings, Icons.Outlined.Settings)
}

enum class AppLaunchAction {
    PAY_UPI,
    ADD_CASH
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainAppShell(
    viewModel: ExpenseTrackerViewModel,
    isSignedIn: Boolean,
    userEmail: String?,
    userDisplayName: String?,
    launchAction: AppLaunchAction? = null,
    onConsumeLaunchAction: () -> Unit = {},
    onSignedOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val preferencesRepo = remember(context) { UserPreferencesRepository.getInstance(context) }
    val preferences by preferencesRepo.preferencesFlow.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val expensesState by viewModel.expensesState.collectAsStateWithLifecycle()
    val analyticsControl by viewModel.analyticsControl.collectAsStateWithLifecycle()
    val analyticsSummary by viewModel.analyticsSummary.collectAsStateWithLifecycle()
    val currentMonthSummary by viewModel.currentMonthSummary.collectAsStateWithLifecycle()
    val budgetEvaluations by viewModel.budgetEvaluations.collectAsStateWithLifecycle()
    val dashboardPaymentFilter by viewModel.dashboardPaymentFilter.collectAsStateWithLifecycle()
    val dashboardCategoryFilter by viewModel.dashboardCategoryFilter.collectAsStateWithLifecycle()
    val recurringBills by viewModel.recurringBills.collectAsStateWithLifecycle()
    val recentUpiPayees by viewModel.recentUpiPayees.collectAsStateWithLifecycle()
    val ambiguousUpiPrompt by viewModel.ambiguousUpiPrompt.collectAsStateWithLifecycle()
    val isSaving by viewModel.isSaving.collectAsStateWithLifecycle()
    val isSyncing by viewModel.isSyncing.collectAsStateWithLifecycle()
    val localDao = remember(context) { MintLedgerDatabase.getInstance(context).localLedgerDao() }

    val installedUpiApps = remember(context) { UpiLauncherService.detectUpiApps(context) }

    var activeTab by remember { mutableStateOf(AppTab.LEDGER) }
    var showAccountMenu by remember { mutableStateOf(false) }
    var showDeviceStatusDialog by remember { mutableStateOf(false) }
    var showSignInDialog by remember { mutableStateOf(false) }

    // Modal sheets & dialogs state
    var showManualSheet by remember { mutableStateOf(false) }
    var editingExpense by remember { mutableStateOf<Expense?>(null) }
    var upiSheetInitialSource by remember { mutableStateOf<PaymentSource?>(null) }
    var upiAutoOpenScanner by remember { mutableStateOf(false) }
    var editingBudgetTarget by remember { mutableStateOf<Pair<String, CategoryBudget?>?>(null) }

    val upiActivityLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        viewModel.handleUpiActivityResult(result.resultCode, result.data)
    }

    val createJsonBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            viewModel.exportJsonBackupToUri(
                context = context,
                uri = uri,
                dao = localDao,
                preferencesRepo = preferencesRepo
            )
        }
    }

    val openJsonRestoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.restoreJsonBackupFromUri(
                context = context,
                uri = uri,
                dao = localDao,
                preferencesRepo = preferencesRepo
            )
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(launchAction) {
        when (launchAction) {
            AppLaunchAction.PAY_UPI -> {
                activeTab = AppTab.LEDGER
                showManualSheet = false
                upiAutoOpenScanner = false
                upiSheetInitialSource = preferences.defaultUpiSource
                onConsumeLaunchAction()
            }
            AppLaunchAction.ADD_CASH -> {
                activeTab = AppTab.LEDGER
                upiSheetInitialSource = null
                editingExpense = null
                showManualSheet = true
                onConsumeLaunchAction()
            }
            null -> Unit
        }
    }

    BackHandler(enabled = activeTab != AppTab.LEDGER) {
        activeTab = AppTab.LEDGER
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground
                    ),
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge
                            )
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (isSignedIn) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                                } else {
                                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f)
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isSignedIn) Icons.Rounded.CloudDone else Icons.Rounded.PhoneAndroid,
                                        contentDescription = if (isSignedIn) "Cloud synced" else "Local only",
                                        tint = if (isSignedIn) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        },
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = if (isSignedIn) {
                                            stringResource(R.string.cloud_synced_badge)
                                        } else {
                                            stringResource(R.string.local_only_badge)
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isSignedIn) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        }
                                    )
                                }
                            }
                        }
                    },
                    actions = {
                        if (!isSignedIn) {
                            FilledTonalButton(
                                onClick = { showSignInDialog = true },
                                modifier = Modifier
                                    .padding(end = 4.dp)
                                    .testTag("topbar_sign_in_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.sign_in_short),
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                        Box {
                            IconButton(
                                onClick = { showAccountMenu = true },
                                modifier = Modifier.testTag("account_menu_button")
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isSignedIn) {
                                                MaterialTheme.colorScheme.primaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.surfaceVariant
                                            }
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Person,
                                        contentDescription = "Account menu",
                                        tint = if (isSignedIn) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            DropdownMenu(
                                expanded = showAccountMenu,
                                onDismissRequest = { showAccountMenu = false }
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                ) {
                                    if (isSignedIn) {
                                        if (!userDisplayName.isNullOrBlank()) {
                                            Text(
                                                text = userDisplayName,
                                                style = MaterialTheme.typography.titleSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (!userEmail.isNullOrBlank()) {
                                            Text(
                                                text = userEmail,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    } else {
                                        Text(
                                            text = "Local Mode",
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        Text(
                                            text = "Saved on this device",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (!isSignedIn) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.sign_in_with_google)) },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.Login,
                                                contentDescription = null
                                            )
                                        },
                                        onClick = {
                                            showAccountMenu = false
                                            showSignInDialog = true
                                        },
                                        modifier = Modifier.testTag("menu_sign_in_item")
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("UPI & Device Status") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Smartphone,
                                            contentDescription = null
                                        )
                                    },
                                    onClick = {
                                        showAccountMenu = false
                                        showDeviceStatusDialog = true
                                    },
                                    modifier = Modifier.testTag("device_status_menu_item")
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.nav_settings)) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Settings,
                                            contentDescription = null
                                        )
                                    },
                                    onClick = {
                                        showAccountMenu = false
                                        activeTab = AppTab.SETTINGS
                                    },
                                    modifier = Modifier.testTag("settings_menu_item")
                                )
                                if (isSignedIn) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.sign_out)) },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.Logout,
                                                contentDescription = null
                                            )
                                        },
                                        onClick = {
                                            showAccountMenu = false
                                            signOutUser(
                                                credentialManager = credentialManager,
                                                scope = scope,
                                                onSignOutComplete = onSignedOut
                                            )
                                        },
                                        modifier = Modifier.testTag("sign_out_menu_item")
                                    )
                                }
                            }
                        }
                    }
                )
            },
            bottomBar = {
                if (!useNavigationRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        AppTab.entries.forEach { tab ->
                            val selected = activeTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { activeTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            },
            floatingActionButton = {
                if (activeTab == AppTab.LEDGER) {
                    FloatingActionButton(
                        onClick = {
                            editingExpense = null
                            showManualSheet = true
                        },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.testTag("fab_add_expense")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Add expense"
                        )
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavigationRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(modifier = Modifier.weight(0.1f))
                        AppTab.entries.forEach { tab ->
                            val selected = activeTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { activeTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag("rail_tab_${tab.name.lowercase()}")
                            )
                        }
                        Spacer(modifier = Modifier.weight(1f))
                    }
                    Spacer(modifier = Modifier.width(1.dp))
                }

                Box(modifier = Modifier.weight(1f)) {
                    when (activeTab) {
                        AppTab.LEDGER -> DashboardScreen(
                            expensesState = expensesState,
                            monthSummary = currentMonthSummary,
                            budgetEvaluations = budgetEvaluations,
                            recurringBills = recurringBills,
                            installedUpiApps = installedUpiApps,
                            activePaymentFilter = dashboardPaymentFilter,
                            activeCategoryFilter = dashboardCategoryFilter,
                            onSelectPaymentFilter = viewModel::setDashboardPaymentFilter,
                            onSelectCategoryFilter = viewModel::setDashboardCategoryFilter,
                            onClearFilters = viewModel::clearDashboardFilters,
                            onOpenManualAdd = {
                                editingExpense = null
                                showManualSheet = true
                            },
                            onOpenUpiPay = { source ->
                                upiAutoOpenScanner = false
                                upiSheetInitialSource = source
                            },
                            onOpenQrScanner = {
                                upiAutoOpenScanner = true
                                upiSheetInitialSource = preferences.defaultUpiSource
                            },
                            onLogRecurringBill = viewModel::logRecurringBillNow,
                            onEditExpense = { expense ->
                                editingExpense = expense
                                showManualSheet = true
                            },
                            onNavigateToBudgets = { activeTab = AppTab.BUDGETS },
                            onNavigateToAnalytics = { activeTab = AppTab.ANALYTICS }
                        )

                        AppTab.ANALYTICS -> AnalyticsScreen(
                            controlState = analyticsControl,
                            summary = analyticsSummary,
                            overallBudget = budgetEvaluations.firstOrNull {
                                it.categoryKey == CategoryBudget.BUDGET_OVERALL_KEY
                            },
                            onSelectPeriod = viewModel::setAnalyticsPeriod,
                            onShiftPeriod = viewModel::shiftAnalyticsPeriod,
                            onSelectPaymentFilter = viewModel::setAnalyticsPaymentFilter,
                            onExportCsv = { viewModel.exportSelectedPeriodCsv(context) }
                        )

                        AppTab.BUDGETS -> BudgetsScreen(
                            evaluations = budgetEvaluations,
                            recurringBills = recurringBills,
                            isSaving = isSaving,
                            onEditBudget = { key, existing ->
                                editingBudgetTarget = key to existing
                            },
                            onLogRecurringBill = viewModel::logRecurringBillNow,
                            onEditRecurringExpense = { expense ->
                                editingExpense = expense
                                showManualSheet = true
                            },
                            onStopRecurring = viewModel::stopRecurringBill
                        )

                        AppTab.SETTINGS -> SettingsScreen(
                            preferences = preferences,
                            isSignedIn = isSignedIn,
                            userEmail = userEmail,
                            isSyncing = isSyncing,
                            onSelectThemeMode = preferencesRepo::setThemeMode,
                            onToggleAutoDetectUpi = preferencesRepo::setAutoDetectUpiNotifications,
                            onSelectDefaultUpiSource = preferencesRepo::setDefaultUpiSource,
                            onSelectDefaultCategory = preferencesRepo::setDefaultCategory,
                            onSelectCurrencySymbol = preferencesRepo::setCurrencySymbol,
                            onSimulateUpiNotification = {
                                viewModel.simulateAutoUpiNotification(context)
                            },
                            onSaveJsonBackup = {
                                createJsonBackupLauncher.launch(JsonBackupManager.defaultBackupFileName())
                            },
                            onShareJsonBackup = {
                                viewModel.shareJsonBackup(
                                    context = context,
                                    dao = localDao,
                                    preferencesRepo = preferencesRepo
                                )
                            },
                            onRestoreJsonBackup = {
                                openJsonRestoreLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                            },
                            onExportCsv = {
                                viewModel.exportSelectedPeriodCsv(context)
                            },
                            onSyncWithGoogleNow = {
                                viewModel.syncWithGoogleAccountNow(localDao)
                            },
                            onClearLocalData = {
                                viewModel.clearLocalDeviceData(localDao)
                            },
                            onOpenSignIn = { showSignInDialog = true },
                            onSignOut = {
                                signOutUser(
                                    credentialManager = credentialManager,
                                    scope = scope,
                                    onSignOutComplete = onSignedOut
                                )
                            }
                        )
                    }
                }
            }
        }
    }

    if (showManualSheet) {
        ManualExpenseSheet(
            existingExpense = editingExpense,
            defaultCategory = preferences.defaultCategory,
            isSaving = isSaving,
            onDismiss = {
                showManualSheet = false
                editingExpense = null
            },
            onSave = { existingId, title, amount, category, paymentSource, upiId, note, occurredAt, recurringMonthly ->
                viewModel.saveManualExpense(
                    existingId = existingId,
                    title = title,
                    amount = amount,
                    category = category,
                    paymentSource = paymentSource,
                    upiId = upiId,
                    note = note,
                    occurredAt = occurredAt,
                    recurringMonthly = recurringMonthly,
                    onComplete = {
                        showManualSheet = false
                        editingExpense = null
                    }
                )
            },
            onDelete = { expenseId ->
                viewModel.deleteExpense(
                    expenseId = expenseId,
                    onComplete = {
                        showManualSheet = false
                        editingExpense = null
                    }
                )
            }
        )
    }

    val initialUpiSource = upiSheetInitialSource
    if (initialUpiSource != null) {
        UpiPaySheet(
            initialSource = initialUpiSource,
            installedApps = installedUpiApps,
            recentPayees = recentUpiPayees,
            autoOpenQrScanner = upiAutoOpenScanner,
            onDismiss = {
                upiSheetInitialSource = null
                upiAutoOpenScanner = false
            },
            onLaunchUpiPay = { draft ->
                upiSheetInitialSource = null
                upiAutoOpenScanner = false
                val specificIntent = UpiLauncherService.buildUpiPayIntent(
                    upiId = draft.upiId,
                    payeeName = draft.payeeName,
                    amount = draft.amount,
                    note = draft.note,
                    txnRef = draft.txnRef,
                    targetPackage = draft.paymentSource.packageName
                )
                val fallbackChooserIntent = UpiLauncherService.buildUpiPayIntent(
                    upiId = draft.upiId,
                    payeeName = draft.payeeName,
                    amount = draft.amount,
                    note = draft.note,
                    txnRef = draft.txnRef,
                    targetPackage = null
                )
                try {
                    when {
                        UpiLauncherService.canHandleIntent(context, specificIntent) -> {
                            viewModel.prepareUpiDraft(draft)
                            upiActivityLauncher.launch(specificIntent)
                        }
                        UpiLauncherService.canHandleIntent(context, fallbackChooserIntent) -> {
                            viewModel.prepareUpiDraft(draft)
                            upiActivityLauncher.launch(fallbackChooserIntent)
                        }
                        else -> {
                            viewModel.showNoUpiAppConfirmation(
                                draft = draft,
                                reason = "No UPI app (${draft.paymentSource.displayName} or compatible UPI handler) was found on this device. Would you like to log this transaction manually?"
                            )
                        }
                    }
                } catch (_: ActivityNotFoundException) {
                    viewModel.showNoUpiAppConfirmation(
                        draft = draft,
                        reason = "${draft.paymentSource.displayName} could not be launched on this device. Would you like to log this transaction manually?"
                    )
                } catch (_: SecurityException) {
                    viewModel.showNoUpiAppConfirmation(
                        draft = draft,
                        reason = "Unable to open ${draft.paymentSource.displayName} directly. Would you like to log this transaction manually?"
                    )
                }
            }
        )
    }

    val prompt = ambiguousUpiPrompt
    if (prompt != null) {
        AmbiguousUpiConfirmationDialog(
            prompt = prompt,
            onConfirmLog = viewModel::confirmAmbiguousUpiPayment,
            onDismiss = viewModel::dismissAmbiguousUpiPrompt
        )
    }

    val budgetTarget = editingBudgetTarget
    if (budgetTarget != null) {
        BudgetEditDialog(
            categoryKey = budgetTarget.first,
            existingBudget = budgetTarget.second,
            isSaving = isSaving,
            onDismiss = { editingBudgetTarget = null },
            onSave = { key, limit, threshold, createdAt ->
                viewModel.saveBudget(
                    categoryKey = key,
                    monthlyLimit = limit,
                    alertThresholdPercent = threshold,
                    existingCreatedAt = createdAt,
                    onComplete = { editingBudgetTarget = null }
                )
            },
            onDelete = { key ->
                viewModel.deleteBudget(
                    categoryKey = key,
                    onComplete = { editingBudgetTarget = null }
                )
            }
        )
    }

    if (showDeviceStatusDialog) {
        DeviceUpiStatusDialog(
            appVersion = BuildConfig.VERSION_NAME,
            packageId = BuildConfig.APPLICATION_ID,
            isSignedIn = isSignedIn,
            userEmail = userEmail,
            installedApps = installedUpiApps,
            onDismiss = { showDeviceStatusDialog = false }
        )
    }

    if (showSignInDialog && !isSignedIn) {
        OptionalSignInDialog(
            onDismiss = { showSignInDialog = false },
            onSignedIn = { showSignInDialog = false }
        )
    }
}
