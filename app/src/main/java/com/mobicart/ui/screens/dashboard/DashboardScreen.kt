package com.mobicart.ui.screens.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobicart.data.model.AppModuleKey
import com.mobicart.data.model.CalendarPermissionAction
import com.mobicart.data.model.FinancialFieldPermission
import com.mobicart.data.model.PermissionAction
import com.mobicart.data.model.UserRole
import com.mobicart.ui.components.ActiveNotificationCard
import com.mobicart.ui.components.GradeBadge
import com.mobicart.ui.components.StatusBadge
import com.mobicart.ui.navigation.Routes
import com.mobicart.ui.theme.MobiColors
import com.mobicart.ui.viewmodel.MobiCartViewModel
import com.mobicart.util.Formatters
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val MintCanvasBg = Color(0xFFF3FAF6)
private val ForestGreen = Color(0xFF134E35)
private val MintIconTileBg = Color(0xFFECF7F1)
private val MintToggleBg = Color(0xFFE5EFEA)
private val ProYellowBg = Color(0xFFFEF3C7)
private val ProYellowText = Color(0xFFB45309)

private data class QuickTileAction(
    val label: String,
    val icon: ImageVector,
    val route: String,
    val enabled: Boolean
)

@Composable
fun DashboardScreen(
    vm: MobiCartViewModel,
    onNavigate: (String) -> Unit
) {
    val isSeller by vm.isSellerRole.collectAsState()
    val currentUser by vm.currentUser.collectAsState()
    val activeRole by vm.activeRole.collectAsState()
    val shopConfig by vm.shopConfig.collectAsState()
    val metrics by vm.dashboardMetrics.collectAsState()
    val devices by vm.devices.collectAsState()
    val pendingUsers by vm.pendingUsers.collectAsState()
    val activeReminders by vm.activeReminders.collectAsState()

    val canBuy = activeRole.hasModulePermission(AppModuleKey.BUY_PHONE, PermissionAction.VIEW)
    val canSell = activeRole.hasModulePermission(AppModuleKey.SELL_PHONE, PermissionAction.VIEW)
    val canDealerBuy = activeRole.hasModulePermission(AppModuleKey.DEALER_BUY, PermissionAction.VIEW)
    val canDues = activeRole.hasModulePermission(AppModuleKey.DUES_MANAGEMENT, PermissionAction.VIEW) ||
        activeRole.hasModulePermission(AppModuleKey.PARTIAL_DUE_PAYMENTS, PermissionAction.VIEW)
    val canKyc = activeRole.hasModulePermission(AppModuleKey.KYC_REGISTER, PermissionAction.VIEW)
    val canShareStock = activeRole.hasModulePermission(AppModuleKey.SHARE_STOCK, PermissionAction.VIEW) ||
        activeRole.hasModulePermission(AppModuleKey.INVENTORY_MANAGEMENT, PermissionAction.VIEW)
    val canBuyBackCalc = activeRole.hasModulePermission(AppModuleKey.BUY_BACK_GUESS, PermissionAction.VIEW)
    val canPhoneCheck = activeRole.hasModulePermission(AppModuleKey.PHONE_CHECK, PermissionAction.VIEW)
    val canViewAnalytics = !isSeller && activeRole.hasModulePermission(AppModuleKey.DASHBOARD_ANALYTICS, PermissionAction.VIEW)
    val canViewProfit = activeRole.allowsFinancial(FinancialFieldPermission.PROFIT_MARGIN)
    val canViewPurchase = activeRole.allowsFinancial(FinancialFieldPermission.PURCHASE_AMOUNT)
    val canViewSelling = activeRole.allowsFinancial(FinancialFieldPermission.SELLING_PRICE)
    val canViewCalendar = activeRole.calendarPermissions.allows(CalendarPermissionAction.VIEW_CALENDAR)

    var showMonthMetrics by remember { mutableStateOf(true) }
    val syncFormatter = remember { SimpleDateFormat("d MMM, h:mm a", Locale.getDefault()) }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MintCanvasBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Pending User Approval Banner for Admins / Owners
            if (!isSeller && UserRole.isAdminOrOwner(activeRole.name) && pendingUsers.isNotEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MobiColors.AmberWarning.copy(alpha = 0.14f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Default.HowToReg, contentDescription = null, tint = MobiColors.AmberWarning)
                            Column {
                                Text(
                                    "${pendingUsers.size} Signup(s) Pending Approval",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    pendingUsers.firstOrNull()?.name ?: "Tap to review",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MobiColors.TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        FilledTonalButton(onClick = { onNavigate(Routes.ROLE_PERMISSIONS) }) {
                            Text("Review")
                        }
                    }
                }
            }

            // Primary Buy Phone / Sell Actions (keeps daily intake & Seller ops one tap away)
            if (canBuy || canSell) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (canBuy) {
                        Button(
                            onClick = { onNavigate(Routes.BUY_PHONE) },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ForestGreen)
                        ) {
                            Icon(Icons.Default.AddShoppingCart, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Buy phone", fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                    if (canSell) {
                        Button(
                            onClick = { onNavigate(Routes.SELL_PHONE) },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MobiColors.EmeraldSuccess)
                        ) {
                            Icon(Icons.Default.PointOfSale, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Sell", fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }
            }

            if (isSeller) {
                FilledTonalButton(
                    onClick = { onNavigate(Routes.READY_STOCK) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Inventory2, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("View Stock", fontWeight = FontWeight.SemiBold)
                }
            }

            // 1. Quick Actions Row (Top White Rounded Card) for permitted roles
            if (!isSeller) {
                val quickActions = listOf(
                    QuickTileAction("Dealer buy", Icons.Default.LocalShipping, Routes.DEALER_BUY, canDealerBuy),
                    QuickTileAction("Dues", Icons.Default.CurrencyRupee, Routes.DUES, canDues),
                    QuickTileAction("KYC Register", Icons.Default.Description, Routes.KYC_MANAGEMENT, canKyc),
                    QuickTileAction("Share stock", Icons.Default.Share, Routes.READY_STOCK, canShareStock)
                )
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = Color.White,
                    shadowElevation = 2.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        quickActions.forEach { action ->
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(enabled = action.enabled) { onNavigate(action.route) }
                                    .padding(vertical = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(46.dp)
                                        .background(
                                            if (action.enabled) MintIconTileBg else Color(0xFFF1F5F9),
                                            RoundedCornerShape(13.dp)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = action.icon,
                                        contentDescription = action.label,
                                        tint = if (action.enabled) ForestGreen else MobiColors.TextMuted,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                Text(
                                    text = action.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = if (action.enabled) Color(0xFF1F2937) else MobiColors.TextMuted,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // 2. Cloud Sync Status Line
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Default.CloudDone,
                    contentDescription = null,
                    tint = Color(0xFF15803D),
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Saved on cloud • last sync ${syncFormatter.format(Date(metrics.lastSyncedAt))}",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFF15803D),
                    fontWeight = FontWeight.Medium
                )
            }

            // 3. Tools Row (2-Column Cards: Buyback calculator & Phone check PRO)
            if (!isSeller && (canBuyBackCalc || canPhoneCheck)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (canBuyBackCalc) {
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onNavigate(Routes.BUYBACK_CALC) },
                            shape = RoundedCornerShape(16.dp),
                            color = Color.White,
                            shadowElevation = 2.dp
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .background(MintIconTileBg, RoundedCornerShape(10.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Default.Calculate,
                                        contentDescription = null,
                                        tint = ForestGreen,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Text("Buyback calculator", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text("Price to offer", style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
                            }
                        }
                    }
                    if (canPhoneCheck) {
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onNavigate(Routes.DIAGNOSTICS) },
                            shape = RoundedCornerShape(16.dp),
                            color = Color.White,
                            shadowElevation = 2.dp
                        ) {
                            Box(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                                Surface(
                                    color = ProYellowBg,
                                    shape = RoundedCornerShape(999.dp),
                                    modifier = Modifier.align(Alignment.TopEnd)
                                ) {
                                    Text(
                                        "PRO",
                                        color = ProYellowText,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .background(MintIconTileBg, RoundedCornerShape(10.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Default.FactCheck,
                                            contentDescription = null,
                                            tint = ForestGreen,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Text("Phone check", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text("Phone tests itself", style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
                                }
                            }
                        }
                    }
                }
            }

            // 4. Metrics Section ("This month" / "Today" with Today / Month Toggle)
            if (canViewAnalytics) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (showMonthMetrics) "This month" else "Today",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Surface(
                        color = MintToggleBg,
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(3.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            listOf(false to "Today", true to "Month").forEach { (isMonthOpt, label) ->
                                val active = showMonthMetrics == isMonthOpt
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(if (active) ForestGreen else Color.Transparent)
                                        .clickable { showMonthMetrics = isMonthOpt }
                                        .padding(horizontal = 12.dp, vertical = 5.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        label,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (active) Color.White else Color(0xFF4B5563)
                                    )
                                }
                            }
                        }
                    }
                }

                val profitVal = if (showMonthMetrics) metrics.monthlyProfit else metrics.todayProfit
                val salesVal = if (showMonthMetrics) metrics.monthlySales else metrics.todaySales
                val soldCount = if (showMonthMetrics) metrics.monthlySoldCount else metrics.todaySoldCount

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = Color.White,
                    shadowElevation = 2.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                    ) {
                        // Column 1: Dark Forest-Green Profit Cell
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(ForestGreen)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("Profit", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.85f))
                            Text(
                                if (canViewProfit) Formatters.currency(profitVal) else "Restricted",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "$soldCount sold",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.8f)
                            )
                        }

                        // Column 2: Sales
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("Sales", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                            Text(
                                if (canViewSelling) Formatters.currency(salesVal) else "Restricted",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF111827),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "$soldCount phones",
                                style = MaterialTheme.typography.labelSmall,
                                color = MobiColors.TextMuted
                            )
                        }

                        VerticalDivider(color = Color(0xFFE5E7EB))

                        // Column 3: Stock
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("Stock", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                            Text(
                                if (canViewPurchase) Formatters.currency(metrics.stockValuation) else "${metrics.currentStockCount}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF111827),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "${metrics.currentStockCount} phones",
                                style = MaterialTheme.typography.labelSmall,
                                color = MobiColors.TextMuted
                            )
                        }
                    }
                }
            }

            // 5. Stock Breakdown ("Stock • X phones")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Stock • ${metrics.currentStockCount} phones",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "View all",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = ForestGreen,
                    modifier = Modifier.clickable {
                        onNavigate(if (isSeller) Routes.READY_STOCK else Routes.OVERALL_STOCK)
                    }
                )
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = Color.White,
                shadowElevation = 2.dp
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    StockBreakdownRow(
                        dotColor = Color(0xFF10B981),
                        label = "Ready to sell",
                        count = metrics.readyToSellCount,
                        onClick = { onNavigate(Routes.READY_STOCK) }
                    )
                    HorizontalDivider(color = Color(0xFFF3F4F6))
                    StockBreakdownRow(
                        dotColor = Color(0xFFF59E0B),
                        label = "Under repair",
                        count = metrics.inRepairCount,
                        onClick = { onNavigate(if (isSeller) Routes.READY_STOCK else Routes.OVERALL_STOCK) }
                    )
                    HorizontalDivider(color = Color(0xFFF3F4F6))
                    StockBreakdownRow(
                        dotColor = Color(0xFFEF4444),
                        label = "In stock 30+ days",
                        count = metrics.inStockOver30DaysCount,
                        onClick = { onNavigate(if (isSeller) Routes.READY_STOCK else Routes.OVERALL_STOCK) }
                    )
                }
            }

            // Active Reminders / Notifications (visible until marked completed)
            if (activeReminders.isNotEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = Color.White,
                    shadowElevation = 2.dp
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Default.NotificationsActive,
                                    contentDescription = null,
                                    tint = MobiColors.AmberWarning,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    "Active Notifications (${activeReminders.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (!isSeller && canViewCalendar) {
                                TextButton(onClick = { onNavigate(Routes.CALENDAR_FOLLOWUPS) }) {
                                    Text("View All")
                                }
                            }
                        }
                        activeReminders.take(4).forEach { rem ->
                            val canComplete = activeRole.calendarPermissions.allows(CalendarPermissionAction.COMPLETE_APPROVE) ||
                                (rem.module == "Buy Phone" && canBuy) ||
                                (rem.module == "Sell Phone" && canSell)
                            ActiveNotificationCard(
                                reminder = rem,
                                branchLabel = vm.branchName(rem.branchId),
                                canComplete = canComplete,
                                onMarkCompleted = { vm.completeFollowUp(rem) }
                            )
                        }
                    }
                }
            }

            // 6. Recent Activity Section ("Recent")
            Text(
                text = "Recent",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            val recentDevices = remember(devices) {
                devices.sortedByDescending { maxOf(it.purchasedAt, it.soldAt) }.take(5)
            }
            if (recentDevices.isEmpty()) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 136.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = Color.White,
                    shadowElevation = 2.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            "No phones yet",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF111827)
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Tap \"Buy phone\" to add your first purchase.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MobiColors.TextMuted,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    recentDevices.forEach { dev ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onNavigate(if (isSeller) Routes.READY_STOCK else Routes.OVERALL_STOCK) },
                            shape = RoundedCornerShape(14.dp),
                            color = Color.White,
                            shadowElevation = 1.dp
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(dev.displayTitle(), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "IMEI: ${dev.imei} • ${Formatters.date(dev.purchasedAt)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MobiColors.TextMuted
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        GradeBadge(dev.grade)
                                        StatusBadge(dev.status)
                                    }
                                    if (canViewSelling && dev.targetSellPrice > 0.0) {
                                        Text(
                                            Formatters.currency(dev.targetSellPrice),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = ForestGreen
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Store footer signature
            Text(
                "${shopConfig.shopName} • ${currentUser?.name ?: "Staff"} (${activeRole.name})",
                style = MaterialTheme.typography.labelSmall,
                color = MobiColors.TextMuted,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun StockBreakdownRow(
    dotColor: Color,
    label: String,
    count: Int,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .background(dotColor, CircleShape)
            )
            Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                count.toString(),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF111827)
            )
            Icon(
                Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MobiColors.TextMuted,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
