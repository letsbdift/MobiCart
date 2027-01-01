package com.mobicart.ui.navigation

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import com.mobicart.BuildConfig
import com.mobicart.data.model.AppModuleKey
import com.mobicart.data.model.CalendarPermissionAction
import com.mobicart.data.model.PermissionAction
import com.mobicart.data.model.UserRole
import com.mobicart.ui.components.ActiveNotificationCard
import com.mobicart.ui.components.BranchSwitcherMenu
import com.mobicart.ui.components.StaffPinDialog
import com.mobicart.ui.screens.accounting.*
import com.mobicart.ui.screens.auth.LoginScreen
import com.mobicart.ui.screens.calendar.CalendarFollowUpsScreen
import com.mobicart.ui.screens.dashboard.DashboardScreen
import com.mobicart.ui.screens.diagnostics.BuybackCalculatorScreen
import com.mobicart.ui.screens.diagnostics.PhoneCheckScreen
import com.mobicart.ui.screens.diagnostics.ToolsHubScreen
import com.mobicart.ui.screens.purchasing.BuyPhoneScreen
import com.mobicart.ui.screens.purchasing.DealerBuyScreen
import com.mobicart.ui.screens.reports.ReportsScreen
import com.mobicart.ui.screens.sales.SalesHistoryScreen
import com.mobicart.ui.screens.sales.SellPhoneScreen
import com.mobicart.ui.screens.sales.SimSaleScreen
import com.mobicart.ui.screens.sales.SoldPhonesScreen
import com.mobicart.ui.screens.settings.CustomerDirectoryScreen
import com.mobicart.ui.screens.settings.MyShopAndBranchesScreen
import com.mobicart.ui.screens.settings.RolePermissionsScreen
import com.mobicart.ui.screens.settings.SecuritySettingsScreen
import com.mobicart.ui.screens.settings.UserSecurityDialog
import com.mobicart.ui.screens.stock.*
import com.mobicart.ui.theme.MobiColors
import com.mobicart.ui.viewmodel.MobiCartViewModel
import kotlinx.coroutines.launch

object Routes {
    const val LOGIN = "login"
    const val DASHBOARD = "dashboard"
    const val REPORTS = "reports"
    const val BUY_PHONE = "buy_phone"
    const val DEALER_BUY = "dealer_buy"
    const val BUYBACK_CALC = "buyback_calc"
    const val DIAGNOSTICS = "diagnostics"
    const val TOOLS_HUB = "tools_hub"
    const val READY_STOCK = "ready_stock"
    const val OVERALL_STOCK = "overall_stock"
    const val DEALER_GRADING = "dealer_grading"
    const val STOCK_AUDIT = "stock_audit"
    const val SELL_PHONE = "sell_phone"
    const val SOLD = "sold_phones"
    const val SIM_SALE = "sim_sale"
    const val SALES_HISTORY = "sales_history"
    const val DEALERS_LEDGER = "dealers_ledger"
    const val DUES = "dues"
    const val PENDING_ITEMS = "pending_items"
    const val KYC_MANAGEMENT = "kyc_management"
    const val CALENDAR_FOLLOWUPS = "calendar_followups"
    const val CUSTOMERS = "customers"
    const val ROLE_PERMISSIONS = "role_permissions"
    const val SECURITY_SETTINGS = "security_settings"
    const val MY_SHOP = "my_shop"
}

private data class NavEntry(val route: String, val label: String, val icon: ImageVector)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MobiCartAppRoot(vm: MobiCartViewModel = hiltViewModel()) {
    val navController = rememberNavController()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val currentUser by vm.currentUser.collectAsState()
    val isSessionChecking by vm.isSessionChecking.collectAsState()
    val isSessionVerified by vm.isSessionVerified.collectAsState()
    val pendingSessionConflict by vm.pendingSessionConflict.collectAsState()
    val sessionEndedNotice by vm.sessionEndedNotice.collectAsState()
    val activeRole by vm.activeRole.collectAsState()
    val isSeller by vm.isSellerRole.collectAsState()
    val branches by vm.branches.collectAsState()
    val selectedBranchId by vm.selectedBranchId.collectAsState()
    val isBranchLocked by vm.isBranchLocked.collectAsState()
    val isPinUnlocked by vm.isPinUnlocked.collectAsState()
    val pendingUserCount by vm.pendingUserCount.collectAsState()
    val activeReminders by vm.activeReminders.collectAsState()
    val appNotifications by vm.appNotifications.collectAsState()
    val unreadNotifications by vm.unreadAppNotifications.collectAsState()
    val totalNotifCount = activeReminders.size + unreadNotifications.size
    val snackbarMessage by vm.snackbarMessage.collectAsState()

    var pendingPinAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var showPinDialog by remember { mutableStateOf(false) }
    var showFeaturePicker by remember { mutableStateOf(false) }
    var showNotificationsSheet by remember { mutableStateOf(false) }
    var showMySecurityDialog by remember { mutableStateOf(false) }

    fun requestPin(action: () -> Unit) {
        if (isSeller) {
            vm.showMessage("Restricted to Admin / Owner accounts.")
            return
        }
        if (isPinUnlocked) {
            action()
        } else {
            pendingPinAction = action
            showPinDialog = true
        }
    }

    LaunchedEffect(snackbarMessage) {
        snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            vm.clearMessage()
        }
    }

    if (showPinDialog) {
        StaffPinDialog(
            onVerify = { pin -> vm.verifyPin(pin) },
            onUnlocked = {
                showPinDialog = false
                pendingPinAction?.invoke()
                pendingPinAction = null
            },
            onDismiss = {
                showPinDialog = false
                pendingPinAction = null
            }
        )
    }

    val startRoute = if (currentUser != null) Routes.DASHBOARD else Routes.LOGIN
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route?.substringBefore("?") ?: startRoute

    fun navigateTo(route: String) {
        if (!vm.canAccessRoute(route)) {
            vm.showMessage("Access Denied for role ${activeRole.name}.")
            return
        }
        scope.launch { drawerState.close() }
        runCatching {
            navController.navigate(route) {
                launchSingleTop = true
            }
        }
    }

    val allFeatureEntries = remember(activeRole, isSeller) {
        buildList {
            if (activeRole.hasModulePermission(AppModuleKey.BUY_PHONE, PermissionAction.VIEW))
                add(NavEntry(Routes.BUY_PHONE, "Buy", Icons.Default.AddShoppingCart))
            if (activeRole.hasModulePermission(AppModuleKey.SELL_PHONE, PermissionAction.VIEW))
                add(NavEntry(Routes.SELL_PHONE, "Sell", Icons.Default.PointOfSale))
            if (vm.canAccessRoute(Routes.SOLD))
                add(NavEntry(Routes.SOLD, "Sold", Icons.Default.CheckCircle))
            if (activeRole.hasModulePermission(AppModuleKey.INVENTORY_MANAGEMENT, PermissionAction.VIEW))
                add(NavEntry(Routes.OVERALL_STOCK, "Overall Stock", Icons.Default.Smartphone))
            if (activeRole.hasModulePermission(AppModuleKey.DEALER_BUY, PermissionAction.VIEW))
                add(NavEntry(Routes.DEALER_BUY, "Dealer Buy", Icons.Default.LocalShipping))
            if (activeRole.calendarPermissions.allows(CalendarPermissionAction.VIEW_CALENDAR) ||
                activeRole.hasModulePermission(AppModuleKey.NOTIFICATIONS_FOLLOWUPS, PermissionAction.VIEW)
            ) {
                add(NavEntry(Routes.CALENDAR_FOLLOWUPS, "Calendar & Follow-ups", Icons.Default.CalendarMonth))
            }
            if (!isSeller && activeRole.hasModulePermission(AppModuleKey.INVENTORY_MANAGEMENT, PermissionAction.EDIT)) {
                add(NavEntry(Routes.DEALER_GRADING, "Dealer Grading", Icons.Default.Grade))
                add(NavEntry(Routes.STOCK_AUDIT, "Stock Audit", Icons.Default.QrCodeScanner))
            }
            if (activeRole.hasModulePermission(AppModuleKey.TRANSACTION_HISTORY, PermissionAction.VIEW))
                add(NavEntry(Routes.SALES_HISTORY, "Transaction History", Icons.Default.ReceiptLong))
            if (activeRole.hasModulePermission(AppModuleKey.DUES_MANAGEMENT, PermissionAction.VIEW) &&
                !activeRole.name.equals(UserRole.CASHIER, ignoreCase = true)
            ) {
                add(NavEntry(Routes.DEALERS_LEDGER, "Dealers & Ledger", Icons.Default.AccountBalance))
            }
            if (activeRole.hasModulePermission(AppModuleKey.DUES_MANAGEMENT, PermissionAction.VIEW) ||
                activeRole.hasModulePermission(AppModuleKey.PARTIAL_DUE_PAYMENTS, PermissionAction.VIEW)
            ) {
                add(NavEntry(Routes.DUES, "Dues & Partial Payments", Icons.Default.AccountBalanceWallet))
            }
            if (!isSeller) add(NavEntry(Routes.PENDING_ITEMS, "Pending Items", Icons.Default.Build))
            if (activeRole.hasModulePermission(AppModuleKey.KYC_REGISTER, PermissionAction.VIEW))
                add(NavEntry(Routes.KYC_MANAGEMENT, "KYC Register", Icons.Default.Badge))
            if (!isSeller) {
                add(NavEntry(Routes.CUSTOMERS, "Customers", Icons.Default.People))
                if (UserRole.isAdminOrOwner(activeRole.name)) {
                    add(NavEntry(Routes.ROLE_PERMISSIONS, "Roles & Permissions", Icons.Default.AdminPanelSettings))
                }
                add(NavEntry(Routes.MY_SHOP, "My Shop & Backup", Icons.Default.Store))
            }
        }
    }

    if (showNotificationsSheet) {
        var broadcastTitle by remember { mutableStateOf("") }
        var broadcastBody by remember { mutableStateOf("") }
        val canBroadcast = !isSeller && (
            activeRole.hasModulePermission(AppModuleKey.NOTIFICATIONS_FOLLOWUPS, PermissionAction.CREATE) ||
                UserRole.isAdminOrOwner(activeRole.name)
            )
        ModalBottomSheet(onDismissRequest = { showNotificationsSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                ) {
                    Text(
                        "Notifications ($totalNotifCount)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (unreadNotifications.isNotEmpty()) {
                            TextButton(onClick = { vm.markAllAppNotificationsRead() }) { Text("Mark All Read") }
                        }
                        if (!isSeller && activeRole.calendarPermissions.allows(CalendarPermissionAction.VIEW_CALENDAR)) {
                            TextButton(onClick = {
                                showNotificationsSheet = false
                                navigateTo(Routes.CALENDAR_FOLLOWUPS)
                            }) { Text("Calendar") }
                        }
                    }
                }

                if (canBroadcast) {
                    ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Notify All Users (Push + In-App)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            OutlinedTextField(
                                value = broadcastTitle,
                                onValueChange = { broadcastTitle = it },
                                label = { Text("Alert Title *") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = broadcastBody,
                                onValueChange = { broadcastBody = it },
                                label = { Text("Message *") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = {
                                    vm.broadcastNotificationToAllUsers(broadcastTitle, broadcastBody) {
                                        broadcastTitle = ""
                                        broadcastBody = ""
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                            ) {
                                Icon(Icons.Default.Campaign, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Send Push & In-App Alert", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                if (appNotifications.isNotEmpty()) {
                    Text(
                        "Team Alerts (${unreadNotifications.size} unread)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    appNotifications.take(12).forEach { notif ->
                        val isUnread = unreadNotifications.any { it.id == notif.id }
                        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                                ) {
                                    Text(
                                        notif.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = if (isUnread) FontWeight.ExtraBold else FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (isUnread) {
                                        TextButton(onClick = { vm.markAppNotificationRead(notif) }) { Text("Mark Read") }
                                    }
                                }
                                Text(notif.message, style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
                                Text(
                                    "${notif.createdBy.ifBlank { "System" }} • ${com.mobicart.util.Formatters.dateTime(notif.createdAt)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MobiColors.TextMuted
                                )
                            }
                        }
                    }
                }

                Text(
                    "Active Reminders (${activeReminders.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                if (activeReminders.isEmpty()) {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "No active reminders. All accessory and payment follow-ups are completed!",
                            modifier = Modifier.padding(16.dp),
                            color = MobiColors.TextMuted
                        )
                    }
                } else {
                    activeReminders.forEach { rem ->
                        val canComplete = activeRole.calendarPermissions.allows(CalendarPermissionAction.COMPLETE_APPROVE) ||
                            (rem.module == "Buy Phone" && activeRole.hasModulePermission(AppModuleKey.BUY_PHONE, PermissionAction.CREATE)) ||
                            (rem.module == "Sell Phone" && activeRole.hasModulePermission(AppModuleKey.SELL_PHONE, PermissionAction.CREATE))
                        ActiveNotificationCard(
                            reminder = rem,
                            branchLabel = vm.branchName(rem.branchId),
                            canComplete = canComplete,
                            onMarkCompleted = { vm.completeFollowUp(rem) }
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
            }
        }
    }

    if (showFeaturePicker && !isSeller) {
        ModalBottomSheet(onDismissRequest = { showFeaturePicker = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Feature Picker (+)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                allFeatureEntries.chunked(2).forEach { pair ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { entry ->
                            OutlinedButton(
                                onClick = {
                                    showFeaturePicker = false
                                    navigateTo(entry.route)
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(entry.icon, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(entry.label, maxLines = 1, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    val drawerSections = remember(activeRole, isSeller, pendingUserCount) {
        if (isSeller) {
            listOf(
                "Seller Operations" to listOf(
                    NavEntry(Routes.DASHBOARD, "DashBoard", Icons.Default.Home),
                    NavEntry(Routes.BUY_PHONE, "Buy", Icons.Default.AddShoppingCart),
                    NavEntry(Routes.SELL_PHONE, "Sell", Icons.Default.PointOfSale),
                    NavEntry(Routes.READY_STOCK, "Stock", Icons.Default.Inventory2),
                    NavEntry(Routes.SOLD, "Sold", Icons.Default.CheckCircle)
                )
            )
        } else {
            buildList {
                add(
                    "Workspace & Reports" to buildList {
                        add(NavEntry(Routes.DASHBOARD, "DashBoard", Icons.Default.Home))
                        if (activeRole.hasModulePermission(AppModuleKey.DASHBOARD_ANALYTICS, PermissionAction.VIEW))
                            add(NavEntry(Routes.REPORTS, "Reports", Icons.Default.Analytics))
                        if (activeRole.calendarPermissions.allows(CalendarPermissionAction.VIEW_CALENDAR))
                            add(NavEntry(Routes.CALENDAR_FOLLOWUPS, "Calendar & Follow-ups", Icons.Default.CalendarMonth))
                        add(NavEntry(Routes.CUSTOMERS, "Customer Directory", Icons.Default.People))
                        if (UserRole.isAdminOrOwner(activeRole.name)) {
                            add(
                                NavEntry(
                                    Routes.ROLE_PERMISSIONS,
                                    if (pendingUserCount > 0) "Roles & Approvals ($pendingUserCount)" else "Roles & Permissions",
                                    Icons.Default.AdminPanelSettings
                                )
                            )
                            add(NavEntry(Routes.SECURITY_SETTINGS, "Security & Sessions", Icons.Default.Security))
                        }
                        add(NavEntry(Routes.MY_SHOP, "My Shop, Backup & Plan", Icons.Default.Store))
                    }
                )
                add(
                    "Purchasing" to buildList {
                        if (activeRole.hasModulePermission(AppModuleKey.BUY_PHONE, PermissionAction.VIEW))
                            add(NavEntry(Routes.BUY_PHONE, "Buy", Icons.Default.AddShoppingCart))
                        if (activeRole.hasModulePermission(AppModuleKey.DEALER_BUY, PermissionAction.VIEW))
                            add(NavEntry(Routes.DEALER_BUY, "Dealer Buy", Icons.Default.LocalShipping))
                    }
                )
                if (activeRole.hasModulePermission(AppModuleKey.INVENTORY_MANAGEMENT, PermissionAction.VIEW)) {
                    add(
                        "Stock & Grading" to listOf(
                            NavEntry(Routes.READY_STOCK, "Ready to Sell & Share", Icons.Default.Inventory2),
                            NavEntry(Routes.OVERALL_STOCK, "Inventory Management", Icons.Default.Smartphone),
                            NavEntry(Routes.DEALER_GRADING, "Dealer Phone Grading", Icons.Default.Grade),
                            NavEntry(Routes.STOCK_AUDIT, "Stock Audit", Icons.Default.QrCodeScanner)
                        )
                    )
                }
                add(
                    "Sales & Accounting" to buildList {
                        if (activeRole.hasModulePermission(AppModuleKey.SELL_PHONE, PermissionAction.VIEW))
                            add(NavEntry(Routes.SELL_PHONE, "Sell", Icons.Default.PointOfSale))
                        if (vm.canAccessRoute(Routes.SOLD))
                            add(NavEntry(Routes.SOLD, "Sold", Icons.Default.CheckCircle))
                        if (activeRole.hasModulePermission(AppModuleKey.TRANSACTION_HISTORY, PermissionAction.VIEW))
                            add(NavEntry(Routes.SALES_HISTORY, "Transaction History", Icons.Default.History))
                        if (activeRole.hasModulePermission(AppModuleKey.DUES_MANAGEMENT, PermissionAction.VIEW) &&
                            !activeRole.name.equals(UserRole.CASHIER, ignoreCase = true)
                        ) {
                            add(NavEntry(Routes.DEALERS_LEDGER, "Dealers & Ledger", Icons.Default.AccountBalance))
                        }
                        if (activeRole.hasModulePermission(AppModuleKey.DUES_MANAGEMENT, PermissionAction.VIEW) ||
                            activeRole.hasModulePermission(AppModuleKey.PARTIAL_DUE_PAYMENTS, PermissionAction.VIEW)
                        ) {
                            add(NavEntry(Routes.DUES, "Dues & Partial Payments", Icons.Default.AccountBalanceWallet))
                        }
                        add(NavEntry(Routes.PENDING_ITEMS, "Pending Items", Icons.Default.Build))
                        if (activeRole.hasModulePermission(AppModuleKey.KYC_REGISTER, PermissionAction.VIEW))
                            add(NavEntry(Routes.KYC_MANAGEMENT, "KYC Register", Icons.Default.Badge))
                    }
                )
            }.filter { it.second.isNotEmpty() }
        }
    }

    if (showMySecurityDialog) {
        UserSecurityDialog(vm = vm, onDismiss = { showMySecurityDialog = false })
    }

    if (currentUser == null || !isSessionVerified) {
        if (isSessionChecking) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MobiColors.SlateSurface
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = androidx.compose.ui.Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(color = MobiColors.IndigoPrimary)
                        Text(
                            "Loading MobiCart...",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MobiColors.IndigoPrimary
                        )
                    }
                }
            }
            return
        }
        Scaffold(snackbarHost = { SnackbarHost(snackbarHostState) }) { padding ->
            Box(Modifier.padding(padding)) {
                LoginScreen(
                    onLogin = { email, pass, onSuccess, onError -> vm.login(email, pass, onSuccess, onError) },
                    onForgotPassword = { vm.sendPasswordReset(it) },
                    onDemoRolePick = { vm.switchDemoRole(it) },
                    onAuthenticated = {},
                    pendingConflict = pendingSessionConflict,
                    onConfirmReplaceSession = { ok, err -> vm.confirmReplaceSession(ok, err) },
                    onCancelConflict = { vm.cancelPendingSessionConflict() },
                    sessionEndedNotice = sessionEndedNotice,
                    onDismissNotice = { vm.dismissSessionEndedNotice() }
                )
            }
        }
        return
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(modifier = Modifier.width(300.dp)) {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 12.dp)
                ) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text("MobiCart", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MobiColors.IndigoPrimary)
                        Text(
                            "${currentUser?.name ?: ""} (${activeRole.name})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MobiColors.TextMuted
                        )
                        if (BuildConfig.IS_DEMO) {
                            Spacer(Modifier.height(4.dp))
                            Text("DEMO MODE", style = MaterialTheme.typography.labelSmall, color = MobiColors.TealAccent, fontWeight = FontWeight.Bold)
                        }
                    }
                    HorizontalDivider()

                    drawerSections.forEach { (sectionTitle, items) ->
                        Text(
                            sectionTitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MobiColors.TextMuted,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                        items.forEach { entry ->
                            NavigationDrawerItem(
                                label = { Text(entry.label) },
                                icon = { Icon(entry.icon, contentDescription = null) },
                                selected = currentRoute == entry.route,
                                onClick = { navigateTo(entry.route) },
                                modifier = Modifier.padding(horizontal = 10.dp)
                            )
                        }
                    }

                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    NavigationDrawerItem(
                        label = { Text("My Security & Sessions") },
                        icon = { Icon(Icons.Default.Security, contentDescription = null) },
                        selected = false,
                        onClick = {
                            scope.launch { drawerState.close() }
                            showMySecurityDialog = true
                        },
                        modifier = Modifier.padding(horizontal = 10.dp)
                    )
                    NavigationDrawerItem(
                        label = { Text("Sign Out") },
                        icon = { Icon(Icons.Default.Logout, contentDescription = null) },
                        selected = false,
                        onClick = {
                            scope.launch { drawerState.close() }
                            vm.logout()
                        },
                        modifier = Modifier.padding(horizontal = 10.dp)
                    )
                }
            }
        }
    ) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        BranchSwitcherMenu(
                            branches = branches,
                            selectedBranchId = selectedBranchId,
                            isLocked = isBranchLocked,
                            onSelectBranch = { vm.selectBranch(it) }
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Default.Menu, contentDescription = "Menu")
                        }
                    },
                    actions = {
                        IconButton(onClick = { showNotificationsSheet = true }) {
                            BadgedBox(
                                badge = {
                                    if (totalNotifCount > 0) {
                                        Badge {
                                            Text(if (totalNotifCount > 99) "99+" else totalNotifCount.toString())
                                        }
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = if (totalNotifCount > 0) Icons.Default.NotificationsActive else Icons.Default.Notifications,
                                    contentDescription = "Notifications",
                                    tint = if (totalNotifCount > 0) MobiColors.AmberWarning else LocalContentColor.current
                                )
                            }
                        }
                        if (!isSeller) {
                            if (activeRole.calendarPermissions.allows(CalendarPermissionAction.VIEW_CALENDAR)) {
                                IconButton(onClick = { navigateTo(Routes.CALENDAR_FOLLOWUPS) }) {
                                    Icon(Icons.Default.CalendarMonth, contentDescription = "Calendar")
                                }
                            }
                            IconButton(onClick = {
                                if (isPinUnlocked) vm.lockPin() else requestPin {}
                            }) {
                                Icon(
                                    if (isPinUnlocked) Icons.Default.LockOpen else Icons.Default.Lock,
                                    contentDescription = "Staff PIN",
                                    tint = if (isPinUnlocked) MobiColors.EmeraldSuccess else MobiColors.TextMuted
                                )
                            }
                            IconButton(onClick = { navigateTo(Routes.MY_SHOP) }) {
                                Icon(Icons.Default.Settings, contentDescription = "My Shop")
                            }
                        } else {
                            IconButton(onClick = { vm.logout() }) {
                                Icon(Icons.Default.Logout, contentDescription = "Sign Out")
                            }
                        }
                    }
                )
            },
            bottomBar = {
                val navColors = NavigationBarItemDefaults.colors(
                    selectedIconColor = androidx.compose.ui.graphics.Color(0xFF134E35),
                    selectedTextColor = androidx.compose.ui.graphics.Color(0xFF134E35),
                    indicatorColor = androidx.compose.ui.graphics.Color(0xFFD1FAE5)
                )
                NavigationBar(containerColor = androidx.compose.ui.graphics.Color.White) {
                    if (isSeller) {
                        val sellerTabs = listOf(
                            NavEntry(Routes.DASHBOARD, "Home", Icons.Default.Home),
                            NavEntry(Routes.BUY_PHONE, "Buy", Icons.Default.AddShoppingCart),
                            NavEntry(Routes.SELL_PHONE, "Sell", Icons.Default.PointOfSale),
                            NavEntry(Routes.READY_STOCK, "Stock", Icons.Default.Inventory2),
                            NavEntry(Routes.SOLD, "Sold", Icons.Default.CheckCircle)
                        )
                        sellerTabs.forEach { item ->
                            NavigationBarItem(
                                selected = currentRoute == item.route,
                                onClick = { navigateTo(item.route) },
                                icon = { Icon(item.icon, contentDescription = item.label) },
                                label = { Text(item.label) },
                                colors = navColors
                            )
                        }
                    } else {
                        NavigationBarItem(
                            selected = currentRoute == Routes.DASHBOARD,
                            onClick = { navigateTo(Routes.DASHBOARD) },
                            icon = { Icon(Icons.Default.Home, contentDescription = "Home") },
                            label = { Text("Home", maxLines = 1, softWrap = false) },
                            colors = navColors
                        )
                        NavigationBarItem(
                            selected = currentRoute == Routes.READY_STOCK || currentRoute == Routes.OVERALL_STOCK,
                            onClick = { navigateTo(Routes.READY_STOCK) },
                            icon = { Icon(Icons.Default.Inventory2, contentDescription = "Stock") },
                            label = { Text("Stock", maxLines = 1, softWrap = false) },
                            colors = navColors
                        )
                        NavigationBarItem(
                            selected = currentRoute == Routes.SALES_HISTORY,
                            onClick = { navigateTo(Routes.SALES_HISTORY) },
                            icon = { Icon(Icons.Default.ReceiptLong, contentDescription = "Transaction History") },
                            label = { Text("History", maxLines = 1, softWrap = false) },
                            colors = navColors
                        )
                        NavigationBarItem(
                            selected = currentRoute == Routes.REPORTS,
                            onClick = { navigateTo(Routes.REPORTS) },
                            icon = { Icon(Icons.Default.Analytics, contentDescription = "Reports") },
                            label = { Text("Reports", maxLines = 1, softWrap = false) },
                            colors = navColors
                        )
                        NavigationBarItem(
                            selected = showFeaturePicker,
                            onClick = { showFeaturePicker = true },
                            icon = { Icon(Icons.Default.MoreHoriz, contentDescription = "More") },
                            label = { Text("More", maxLines = 1, softWrap = false) },
                            colors = navColors
                        )
                    }
                }
            }
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = Routes.DASHBOARD,
                modifier = Modifier.padding(innerPadding)
            ) {
                composable(Routes.DASHBOARD) {
                    DashboardScreen(vm = vm, onNavigate = ::navigateTo)
                }
                composable(Routes.REPORTS) {
                    if (vm.canAccessRoute(Routes.REPORTS)) {
                        ReportsScreen(vm = vm, onNavigate = ::navigateTo, onRequestPin = ::requestPin)
                    } else AccessDeniedScreen()
                }
                composable(Routes.BUY_PHONE) {
                    if (vm.canAccessRoute(Routes.BUY_PHONE)) {
                        BuyPhoneScreen(vm = vm, onPurchased = {
                            navigateTo(if (isSeller) Routes.READY_STOCK else Routes.OVERALL_STOCK)
                        })
                    } else AccessDeniedScreen()
                }
                composable(Routes.DEALER_BUY) {
                    if (vm.canAccessRoute(Routes.DEALER_BUY)) {
                        DealerBuyScreen(vm = vm, onCompleted = { navigateTo(Routes.OVERALL_STOCK) })
                    } else AccessDeniedScreen()
                }
                composable(Routes.BUYBACK_CALC) {
                    if (vm.canAccessRoute(Routes.BUYBACK_CALC)) {
                        BuybackCalculatorScreen(vm = vm, onProceedToBuyPhone = { navigateTo(Routes.BUY_PHONE) })
                    } else AccessDeniedScreen()
                }
                composable(Routes.DIAGNOSTICS) {
                    if (vm.canAccessRoute(Routes.DIAGNOSTICS)) {
                        PhoneCheckScreen(vm = vm, onProceedToBuyPhone = { navigateTo(Routes.BUY_PHONE) })
                    } else AccessDeniedScreen()
                }
                composable(Routes.TOOLS_HUB) {
                    if (vm.canAccessRoute(Routes.TOOLS_HUB)) {
                        ToolsHubScreen(vm = vm, onNavigate = ::navigateTo)
                    } else AccessDeniedScreen()
                }
                composable(Routes.READY_STOCK) {
                    if (vm.canAccessRoute(Routes.READY_STOCK)) {
                        ReadyStockScreen(
                            vm = vm,
                            onSellDevice = { dev -> navigateTo("${Routes.SELL_PHONE}?deviceId=${dev.id}") },
                            onRequestPin = ::requestPin
                        )
                    } else AccessDeniedScreen()
                }
                composable(Routes.OVERALL_STOCK) {
                    if (vm.canAccessRoute(Routes.OVERALL_STOCK)) {
                        OverallStockScreen(vm = vm, onRequestPin = ::requestPin)
                    } else AccessDeniedScreen()
                }
                composable(Routes.DEALER_GRADING) {
                    if (vm.canAccessRoute(Routes.DEALER_GRADING)) DealerGradingScreen(vm = vm) else AccessDeniedScreen()
                }
                composable(Routes.STOCK_AUDIT) {
                    if (vm.canAccessRoute(Routes.STOCK_AUDIT)) StockAuditScreen(vm = vm) else AccessDeniedScreen()
                }
                composable(
                    route = "${Routes.SELL_PHONE}?deviceId={deviceId}&saleChannel={saleChannel}",
                    arguments = listOf(
                        navArgument("deviceId") {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        },
                        navArgument("saleChannel") {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        }
                    )
                ) { entry ->
                    if (vm.canAccessRoute(Routes.SELL_PHONE)) {
                        val devId = entry.arguments?.getString("deviceId")
                        val channel = entry.arguments?.getString("saleChannel")
                        SellPhoneScreen(
                            vm = vm,
                            preselectedDeviceId = devId,
                            preselectedSaleChannel = channel,
                            onRequestPin = ::requestPin,
                            onOpenSold = { navigateTo(Routes.SOLD) }
                        )
                    } else AccessDeniedScreen()
                }
                composable(Routes.SOLD) {
                    if (vm.canAccessRoute(Routes.SOLD)) {
                        SoldPhonesScreen(vm = vm, onRequestPin = ::requestPin)
                    } else AccessDeniedScreen()
                }
                composable(Routes.SIM_SALE) {
                    if (vm.canAccessRoute(Routes.SIM_SALE)) SimSaleScreen(vm = vm) else AccessDeniedScreen()
                }
                composable(Routes.SALES_HISTORY) {
                    if (vm.canAccessRoute(Routes.SALES_HISTORY)) {
                        SalesHistoryScreen(vm = vm, onRequestPin = ::requestPin)
                    } else AccessDeniedScreen()
                }
                composable(Routes.DEALERS_LEDGER) {
                    if (vm.canAccessRoute(Routes.DEALERS_LEDGER)) {
                        DealersLedgerScreen(vm = vm, onRequestPin = ::requestPin)
                    } else AccessDeniedScreen()
                }
                composable(Routes.DUES) {
                    if (vm.canAccessRoute(Routes.DUES)) {
                        DuesManagementScreen(vm = vm, onRequestPin = ::requestPin)
                    } else AccessDeniedScreen()
                }
                composable(Routes.PENDING_ITEMS) {
                    if (vm.canAccessRoute(Routes.PENDING_ITEMS)) PendingItemsScreen(vm = vm) else AccessDeniedScreen()
                }
                composable(Routes.KYC_MANAGEMENT) {
                    if (vm.canAccessRoute(Routes.KYC_MANAGEMENT)) KycManagementScreen(vm = vm) else AccessDeniedScreen()
                }
                composable(Routes.CALENDAR_FOLLOWUPS) {
                    if (vm.canAccessRoute(Routes.CALENDAR_FOLLOWUPS)) CalendarFollowUpsScreen(vm = vm) else AccessDeniedScreen()
                }
                composable(Routes.CUSTOMERS) {
                    if (vm.canAccessRoute(Routes.CUSTOMERS)) CustomerDirectoryScreen(vm = vm) else AccessDeniedScreen()
                }
                composable(Routes.ROLE_PERMISSIONS) {
                    if (vm.canAccessRoute(Routes.ROLE_PERMISSIONS)) RolePermissionsScreen(vm = vm) else AccessDeniedScreen()
                }
                composable(Routes.SECURITY_SETTINGS) {
                    if (vm.canAccessRoute(Routes.SECURITY_SETTINGS)) SecuritySettingsScreen(vm = vm) else AccessDeniedScreen()
                }
                composable(Routes.MY_SHOP) {
                    if (vm.canAccessRoute(Routes.MY_SHOP)) {
                        MyShopAndBranchesScreen(
                            vm = vm,
                            onRequestPin = ::requestPin,
                            onLogout = { vm.logout() }
                        )
                    } else AccessDeniedScreen()
                }
            }
        }
    }
}

@Composable
private fun AccessDeniedScreen() {
    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = androidx.compose.ui.Alignment.Center) {
        Text("Access Denied: Your role does not have permission for this module.", color = MobiColors.RoseDanger, fontWeight = FontWeight.Bold)
    }
}
