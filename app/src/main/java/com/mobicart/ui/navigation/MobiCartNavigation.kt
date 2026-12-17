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
import com.mobicart.ui.components.BranchSwitcherMenu
import com.mobicart.ui.components.StaffPinDialog
import com.mobicart.ui.screens.accounting.*
import com.mobicart.ui.screens.auth.LoginScreen
import com.mobicart.ui.screens.dashboard.DashboardScreen
import com.mobicart.ui.screens.diagnostics.BuybackCalculatorScreen
import com.mobicart.ui.screens.diagnostics.PhoneCheckScreen
import com.mobicart.ui.screens.purchasing.BuyPhoneScreen
import com.mobicart.ui.screens.purchasing.DealerBuyScreen
import com.mobicart.ui.screens.reports.ReportsScreen
import com.mobicart.ui.screens.sales.SalesHistoryScreen
import com.mobicart.ui.screens.sales.SellPhoneScreen
import com.mobicart.ui.screens.sales.SimSaleScreen
import com.mobicart.ui.screens.settings.CustomerDirectoryScreen
import com.mobicart.ui.screens.settings.MyShopAndBranchesScreen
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
    const val READY_STOCK = "ready_stock"
    const val OVERALL_STOCK = "overall_stock"
    const val DEALER_GRADING = "dealer_grading"
    const val STOCK_AUDIT = "stock_audit"
    const val SELL_PHONE = "sell_phone"
    const val SIM_SALE = "sim_sale"
    const val SALES_HISTORY = "sales_history"
    const val DEALERS_LEDGER = "dealers_ledger"
    const val DUES = "dues"
    const val PENDING_ITEMS = "pending_items"
    const val KYC_MANAGEMENT = "kyc_management"
    const val CUSTOMERS = "customers"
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
    val isSeller by vm.isSellerRole.collectAsState()
    val branches by vm.branches.collectAsState()
    val selectedBranchId by vm.selectedBranchId.collectAsState()
    val isBranchLocked by vm.isBranchLocked.collectAsState()
    val isPinUnlocked by vm.isPinUnlocked.collectAsState()
    val snackbarMessage by vm.snackbarMessage.collectAsState()

    var pendingPinAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var showPinDialog by remember { mutableStateOf(false) }
    var showFeaturePicker by remember { mutableStateOf(false) }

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

    // Seller role restricted strictly to Buy, Sell, and Stock Viewing
    val sellerAllowedRoutes = remember {
        setOf(Routes.DASHBOARD, Routes.BUY_PHONE, Routes.SELL_PHONE, Routes.READY_STOCK)
    }

    fun navigateTo(route: String) {
        val baseRoute = route.substringBefore("?")
        if (isSeller && baseRoute !in sellerAllowedRoutes) {
            vm.showMessage("Seller role has access only to Buy, Sell, and View Stock.")
            return
        }
        scope.launch { drawerState.close() }
        navController.navigate(route) {
            launchSingleTop = true
        }
    }

    val featurePickerEntries = remember {
        listOf(
            NavEntry(Routes.BUY_PHONE, "Buy Phone", Icons.Default.AddShoppingCart),
            NavEntry(Routes.SELL_PHONE, "Sell Phone", Icons.Default.PointOfSale),
            NavEntry(Routes.OVERALL_STOCK, "Overall Stock", Icons.Default.Smartphone),
            NavEntry(Routes.DEALER_BUY, "Dealer Buy", Icons.Default.LocalShipping),
            NavEntry(Routes.BUYBACK_CALC, "BuyBackCalculator", Icons.Default.Calculate),
            NavEntry(Routes.DIAGNOSTICS, "PhoneCheck", Icons.Default.FactCheck),
            NavEntry(Routes.DEALER_GRADING, "Dealer Grading", Icons.Default.Grade),
            NavEntry(Routes.STOCK_AUDIT, "Stock Audit", Icons.Default.QrCodeScanner),
            NavEntry(Routes.SIM_SALE, "SIM Sales", Icons.Default.SimCard),
            NavEntry(Routes.SALES_HISTORY, "Sales & Invoices", Icons.Default.ReceiptLong),
            NavEntry(Routes.DEALERS_LEDGER, "Dealers & Ledger", Icons.Default.AccountBalance),
            NavEntry(Routes.DUES, "Dues", Icons.Default.AccountBalanceWallet),
            NavEntry(Routes.PENDING_ITEMS, "Pending Items", Icons.Default.Build),
            NavEntry(Routes.KYC_MANAGEMENT, "KYC Register", Icons.Default.Badge),
            NavEntry(Routes.CUSTOMERS, "Customers", Icons.Default.People),
            NavEntry(Routes.MY_SHOP, "My Shop & Backup", Icons.Default.Store)
        )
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
                featurePickerEntries.chunked(2).forEach { pair ->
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

    val drawerSections = remember(isSeller) {
        if (isSeller) {
            listOf(
                "Seller Operations" to listOf(
                    NavEntry(Routes.DASHBOARD, "DashBoard", Icons.Default.Home),
                    NavEntry(Routes.BUY_PHONE, "Buy", Icons.Default.AddShoppingCart),
                    NavEntry(Routes.SELL_PHONE, "Sell", Icons.Default.PointOfSale),
                    NavEntry(Routes.READY_STOCK, "Stock", Icons.Default.Inventory2)
                )
            )
        } else {
            listOf(
                "Workspace & Reports" to listOf(
                    NavEntry(Routes.DASHBOARD, "DashBoard", Icons.Default.Home),
                    NavEntry(Routes.REPORTS, "Reports", Icons.Default.Analytics),
                    NavEntry(Routes.CUSTOMERS, "Customer Directory", Icons.Default.People),
                    NavEntry(Routes.MY_SHOP, "My Shop, Backup & Plan", Icons.Default.Store)
                ),
                "Purchasing & Diagnostics" to listOf(
                    NavEntry(Routes.BUY_PHONE, "Buy", Icons.Default.AddShoppingCart),
                    NavEntry(Routes.DEALER_BUY, "Dealer Buy (Bulk B2B)", Icons.Default.LocalShipping),
                    NavEntry(Routes.BUYBACK_CALC, "BuyBackCalculator", Icons.Default.Calculate),
                    NavEntry(Routes.DIAGNOSTICS, "PhoneCheck", Icons.Default.FactCheck)
                ),
                "Stock & Grading" to listOf(
                    NavEntry(Routes.READY_STOCK, "Ready to Sell & Share", Icons.Default.Inventory2),
                    NavEntry(Routes.OVERALL_STOCK, "Overall Stock & Min Price", Icons.Default.Smartphone),
                    NavEntry(Routes.DEALER_GRADING, "Dealer Phone Grading", Icons.Default.Grade),
                    NavEntry(Routes.STOCK_AUDIT, "Stock Audit (IMEI Scan)", Icons.Default.QrCodeScanner)
                ),
                "Sales & Billing" to listOf(
                    NavEntry(Routes.SELL_PHONE, "Sell", Icons.Default.PointOfSale),
                    NavEntry(Routes.SIM_SALE, "SIM Sales Register", Icons.Default.SimCard),
                    NavEntry(Routes.SALES_HISTORY, "Sales & Invoices", Icons.Default.History)
                ),
                "Accounting & Compliance" to listOf(
                    NavEntry(Routes.DEALERS_LEDGER, "Dealers & Ledger", Icons.Default.AccountBalance),
                    NavEntry(Routes.DUES, "Dues Management", Icons.Default.AccountBalanceWallet),
                    NavEntry(Routes.PENDING_ITEMS, "Pending Items", Icons.Default.Build),
                    NavEntry(Routes.KYC_MANAGEMENT, "KYC Register", Icons.Default.Badge)
                )
            )
        }
    }

    if (currentUser == null) {
        Scaffold(snackbarHost = { SnackbarHost(snackbarHostState) }) { padding ->
            Box(Modifier.padding(padding)) {
                LoginScreen(
                    onLogin = { email, pass, onSuccess, onError -> vm.login(email, pass, onSuccess, onError) },
                    onRegister = { n, e, p, pw, onSuccess, onError -> vm.register(n, e, p, pw, onSuccess, onError) },
                    onForgotPassword = { vm.sendPasswordReset(it) },
                    onSendOtp = { ph, act, onSent, onAuto, onErr -> vm.sendMobileOtp(ph, act, onSent, onAuto, onErr) },
                    onVerifyOtp = { ph, otp, onSuccess, onErr -> vm.verifyMobileOtp(ph, otp, onSuccess, onErr) },
                    onDemoRolePick = { vm.switchDemoRole(it) },
                    onAuthenticated = {
                        navController.navigate(Routes.DASHBOARD) {
                            popUpTo(Routes.LOGIN) { inclusive = true }
                        }
                    }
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
                            "${currentUser?.name ?: ""} (${currentUser?.role ?: ""})",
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
                        if (!isSeller) {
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
                NavigationBar {
                    if (isSeller) {
                        val sellerTabs = listOf(
                            NavEntry(Routes.DASHBOARD, "DashBoard", Icons.Default.Home),
                            NavEntry(Routes.BUY_PHONE, "Buy", Icons.Default.AddShoppingCart),
                            NavEntry(Routes.SELL_PHONE, "Sell", Icons.Default.PointOfSale),
                            NavEntry(Routes.READY_STOCK, "Stock", Icons.Default.Inventory2)
                        )
                        sellerTabs.forEach { item ->
                            NavigationBarItem(
                                selected = currentRoute == item.route,
                                onClick = { navigateTo(item.route) },
                                icon = { Icon(item.icon, contentDescription = item.label) },
                                label = { Text(item.label) }
                            )
                        }
                    } else {
                        // Sticky Footer: DashBoard >> Stock >> Reports >> FeaturePicker(+) Button
                        NavigationBarItem(
                            selected = currentRoute == Routes.DASHBOARD,
                            onClick = { navigateTo(Routes.DASHBOARD) },
                            icon = { Icon(Icons.Default.Home, contentDescription = "DashBoard") },
                            label = { Text("DashBoard") }
                        )
                        NavigationBarItem(
                            selected = currentRoute == Routes.READY_STOCK || currentRoute == Routes.OVERALL_STOCK,
                            onClick = { navigateTo(Routes.READY_STOCK) },
                            icon = { Icon(Icons.Default.Inventory2, contentDescription = "Stock") },
                            label = { Text("Stock") }
                        )
                        NavigationBarItem(
                            selected = currentRoute == Routes.REPORTS,
                            onClick = { navigateTo(Routes.REPORTS) },
                            icon = { Icon(Icons.Default.Analytics, contentDescription = "Reports") },
                            label = { Text("Reports") }
                        )
                        NavigationBarItem(
                            selected = showFeaturePicker,
                            onClick = { showFeaturePicker = true },
                            icon = { Icon(Icons.Default.AddCircle, contentDescription = "Feature Picker") },
                            label = { Text("Features") }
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
                    ReportsScreen(vm = vm, onNavigate = ::navigateTo, onRequestPin = ::requestPin)
                }
                composable(Routes.BUY_PHONE) {
                    BuyPhoneScreen(vm = vm, onPurchased = {
                        navigateTo(if (isSeller) Routes.READY_STOCK else Routes.OVERALL_STOCK)
                    })
                }
                composable(Routes.DEALER_BUY) {
                    DealerBuyScreen(vm = vm, onCompleted = { navigateTo(Routes.OVERALL_STOCK) })
                }
                composable(Routes.BUYBACK_CALC) {
                    BuybackCalculatorScreen(vm = vm, onProceedToBuyPhone = { navigateTo(Routes.BUY_PHONE) })
                }
                composable(Routes.DIAGNOSTICS) {
                    PhoneCheckScreen(vm = vm)
                }
                composable(Routes.READY_STOCK) {
                    ReadyStockScreen(
                        vm = vm,
                        onSellDevice = { dev -> navigateTo("${Routes.SELL_PHONE}?deviceId=${dev.id}") }
                    )
                }
                composable(Routes.OVERALL_STOCK) {
                    OverallStockScreen(vm = vm, onRequestPin = ::requestPin)
                }
                composable(Routes.DEALER_GRADING) {
                    DealerGradingScreen(vm = vm)
                }
                composable(Routes.STOCK_AUDIT) {
                    StockAuditScreen(vm = vm)
                }
                composable(
                    route = "${Routes.SELL_PHONE}?deviceId={deviceId}",
                    arguments = listOf(navArgument("deviceId") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    })
                ) { entry ->
                    val devId = entry.arguments?.getString("deviceId")
                    SellPhoneScreen(vm = vm, preselectedDeviceId = devId, onRequestPin = ::requestPin)
                }
                composable(Routes.SELL_PHONE) {
                    SellPhoneScreen(vm = vm, preselectedDeviceId = null, onRequestPin = ::requestPin)
                }
                composable(Routes.SIM_SALE) {
                    SimSaleScreen(vm = vm)
                }
                composable(Routes.SALES_HISTORY) {
                    SalesHistoryScreen(vm = vm, onRequestPin = ::requestPin)
                }
                composable(Routes.DEALERS_LEDGER) {
                    DealersLedgerScreen(vm = vm, onRequestPin = ::requestPin)
                }
                composable(Routes.DUES) {
                    DuesManagementScreen(vm = vm, onRequestPin = ::requestPin)
                }
                composable(Routes.PENDING_ITEMS) {
                    PendingItemsScreen(vm = vm)
                }
                composable(Routes.KYC_MANAGEMENT) {
                    KycManagementScreen(vm = vm)
                }
                composable(Routes.CUSTOMERS) {
                    CustomerDirectoryScreen(vm = vm)
                }
                composable(Routes.MY_SHOP) {
                    MyShopAndBranchesScreen(
                        vm = vm,
                        onRequestPin = ::requestPin,
                        onLogout = { vm.logout() }
                    )
                }
            }
        }
    }
}
