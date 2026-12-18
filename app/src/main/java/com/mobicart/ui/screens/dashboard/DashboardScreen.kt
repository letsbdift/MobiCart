package com.mobicart.ui.screens.dashboard

import androidx.compose.foundation.Image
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobicart.R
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

private val CanvasBg = Color(0xFFF4F7FB)
private val NavyTop = Color(0xFF0F172A)
private val NavyBottom = Color(0xFF1E293B)
private val GlassCardBg = Color(0x1FFFFFFF)
private val BuyCustomerBg = Color(0xFFECFDF5)
private val BuyDealerBg = Color(0xFFF0FDFA)
private val SellCustomerBg = Color(0xFFEEF2FF)
private val SellDealerBg = Color(0xFFF1F5F9)

@Composable
fun DashboardScreen(
    vm: MobiCartViewModel,
    onNavigate: (String) -> Unit
) {
    val isSeller by vm.isSellerRole.collectAsState()
    val activeRole by vm.activeRole.collectAsState()
    val shopConfig by vm.shopConfig.collectAsState()
    val metrics by vm.dashboardMetrics.collectAsState()
    val devices by vm.devices.collectAsState()
    val pendingUsers by vm.pendingUsers.collectAsState()
    val activeReminders by vm.activeReminders.collectAsState()

    val canBuy = activeRole.hasModulePermission(AppModuleKey.BUY_PHONE, PermissionAction.VIEW)
    val canDealerBuy = activeRole.hasModulePermission(AppModuleKey.DEALER_BUY, PermissionAction.VIEW)
    val canSell = activeRole.hasModulePermission(AppModuleKey.SELL_PHONE, PermissionAction.VIEW)
    val canViewAnalytics = !isSeller && activeRole.hasModulePermission(AppModuleKey.DASHBOARD_ANALYTICS, PermissionAction.VIEW)
    val canViewProfit = activeRole.allowsFinancial(FinancialFieldPermission.PROFIT_MARGIN)
    val canViewPurchase = activeRole.allowsFinancial(FinancialFieldPermission.PURCHASE_AMOUNT)
    val canViewSelling = activeRole.allowsFinancial(FinancialFieldPermission.SELLING_PRICE)
    val canViewCalendar = activeRole.calendarPermissions.allows(CalendarPermissionAction.VIEW_CALENDAR)

    var showMonthMetrics by remember { mutableStateOf(false) }
    val syncFormatter = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = CanvasBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Identity Header Card (Official MobiCart Logo + Store + Role + Live Sync)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = Color.White,
                shadowElevation = 1.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.mobicart_logo),
                            contentDescription = "MobiCart",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = shopConfig.shopName.ifBlank { "MobiCart" },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Surface(
                                    color = Color(0xFFEDE9FE),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        activeRole.name.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF5B21B6),
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF10B981))
                                )
                                Text(
                                    "Synced ${syncFormatter.format(Date(metrics.lastSyncedAt))}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF047857),
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                    if (isSeller) {
                        FilledTonalButton(
                            onClick = { onNavigate(Routes.SOLD) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("Sold", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Admin Pending Approvals Alert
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
                                Text("${pendingUsers.size} Signup(s) Pending Approval", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                Text(pendingUsers.firstOrNull()?.name ?: "Review in Roles", style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
                            }
                        }
                        FilledTonalButton(onClick = { onNavigate(Routes.ROLE_PERMISSIONS) }) { Text("Review") }
                    }
                }
            }

            // OVERVIEW Header + Today / This Month Pill Toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "OVERVIEW",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color(0xFF64748B)
                )
                Surface(
                    color = Color(0xFFE2E8F0),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Row(modifier = Modifier.padding(3.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        listOf(false to "Today", true to "This Month").forEach { (isMonth, label) ->
                            val selected = showMonthMetrics == isMonth
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (selected) Color.White else Color.Transparent)
                                    .clickable { showMonthMetrics = isMonth }
                                    .padding(horizontal = 12.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) NavyTop else Color(0xFF475569)
                                )
                            }
                        }
                    }
                }
            }

            // Dark Slate-Navy Overview Hero Card (respecting strict Seller cost/profit concealment)
            val profitVal = if (showMonthMetrics) metrics.monthlyProfit else metrics.todayProfit
            val salesVal = if (showMonthMetrics) metrics.monthlySales else metrics.todaySales
            val soldCount = if (showMonthMetrics) metrics.monthlySoldCount else metrics.todaySoldCount

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                shadowElevation = 4.dp
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Brush.linearGradient(listOf(NavyTop, NavyBottom)))
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (canViewAnalytics && canViewProfit) Icons.Default.TrendingUp else Icons.Default.Inventory2,
                                    contentDescription = null,
                                    tint = Color(0xFF34D399),
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    if (canViewAnalytics && canViewProfit) "Net Profit" else "Ready Stock",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color(0xFFCBD5E1)
                                )
                            }
                            Text(
                                text = if (canViewAnalytics && canViewProfit) {
                                    Formatters.currency(profitVal)
                                } else {
                                    "${metrics.readyToSellCount} Ready"
                                },
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (canViewAnalytics) "$soldCount sold" else "${metrics.currentStockCount} active in branch",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF94A3B8)
                            )
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = GlassCardBg
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 9.dp)
                                ) {
                                    Text("TOTAL SALES", style = MaterialTheme.typography.labelSmall, color = Color(0xFF94A3B8))
                                    Spacer(Modifier.height(2.dp))
                                    Row(
                                        verticalAlignment = Alignment.Bottom,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = if (canViewSelling && canViewAnalytics) Formatters.currency(salesVal) else "$soldCount",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                        Text(
                                            "$soldCount units",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFF94A3B8)
                                        )
                                    }
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = GlassCardBg
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 9.dp)
                                ) {
                                    Text("STOCK VALUE", style = MaterialTheme.typography.labelSmall, color = Color(0xFF94A3B8))
                                    Spacer(Modifier.height(2.dp))
                                    Row(
                                        verticalAlignment = Alignment.Bottom,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = if (canViewPurchase && !isSeller) Formatters.currency(metrics.stockValuation)
                                            else "${metrics.currentStockCount}",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFF34D399)
                                        )
                                        Text(
                                            "${metrics.currentStockCount} unit(s)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFF94A3B8)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // QUICK TRADE — Signature 4-Way Trade Matrix (BUY IN & SELL OUT)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "QUICK TRADE",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color(0xFF64748B)
                )
                Text(
                    "Select workflow",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF94A3B8)
                )
            }

            // 1. BUY IN Matrix Card
            if (canBuy || canDealerBuy) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = Color.White,
                    shadowElevation = 2.dp
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFF10B981)))
                            Text("BUY IN", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.ExtraBold, color = Color(0xFF047857))
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (canBuy) {
                                TradeMatrixTile(
                                    title = "Buy",
                                    subtitle = "Customer walk-in • KYC",
                                    icon = Icons.Default.PersonAdd,
                                    containerColor = BuyCustomerBg,
                                    iconBg = Color(0xFF10B981),
                                    onClick = { onNavigate(Routes.BUY_PHONE) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (canDealerBuy || !isSeller) {
                                TradeMatrixTile(
                                    title = "Buy from Dealer",
                                    subtitle = "B2B wholesale • Bulk",
                                    icon = Icons.Default.LocalShipping,
                                    containerColor = BuyDealerBg,
                                    iconBg = Color(0xFF0D9488),
                                    enabled = canDealerBuy,
                                    onClick = { onNavigate(Routes.DEALER_BUY) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }

            // 2. SELL OUT Matrix Card
            if (canSell) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = Color.White,
                    shadowElevation = 2.dp
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFF4F46E5)))
                            Text("SELL OUT", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.ExtraBold, color = Color(0xFF4338CA))
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TradeMatrixTile(
                                title = "Sell to Customer",
                                subtitle = "Retail checkout",
                                icon = Icons.Default.ShoppingBag,
                                containerColor = SellCustomerBg,
                                iconBg = Color(0xFF4F46E5),
                                onClick = { onNavigate("${Routes.SELL_PHONE}?saleChannel=Customer") },
                                modifier = Modifier.weight(1f)
                            )
                            TradeMatrixTile(
                                title = "Sell to Dealer",
                                subtitle = "B2B lot • Liquidation",
                                icon = Icons.Default.Inventory,
                                containerColor = SellDealerBg,
                                iconBg = Color(0xFF0F172A),
                                onClick = { onNavigate("${Routes.SELL_PHONE}?saleChannel=Dealer") },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // Compact Inventory Pulse Bar
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = Color.White,
                shadowElevation = 1.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StockPulseChip("Ready", metrics.readyToSellCount, Color(0xFF10B981)) { onNavigate(Routes.READY_STOCK) }
                    StockPulseChip("Repair", metrics.inRepairCount, Color(0xFFF59E0B)) {
                        onNavigate(if (isSeller) Routes.READY_STOCK else Routes.OVERALL_STOCK)
                    }
                    StockPulseChip("30+ Days", metrics.inStockOver30DaysCount, Color(0xFFEF4444)) {
                        onNavigate(if (isSeller) Routes.READY_STOCK else Routes.OVERALL_STOCK)
                    }
                    StockPulseChip("Sold", metrics.monthlySoldCount, Color(0xFF4F46E5)) { onNavigate(Routes.SOLD) }
                }
            }

            // Active Reminders / Notifications (visible until completed)
            if (activeReminders.isNotEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = Color.White,
                    shadowElevation = 1.dp
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = MobiColors.AmberWarning, modifier = Modifier.size(18.dp))
                                Text("Active Notifications (${activeReminders.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            }
                            if (!isSeller && canViewCalendar) {
                                TextButton(onClick = { onNavigate(Routes.CALENDAR_FOLLOWUPS) }) { Text("View All") }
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

            // Recent Trade Activity
            Text("Recent", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color(0xFF334155))
            val recentDevices = remember(devices) {
                devices.sortedByDescending { maxOf(it.purchasedAt, it.soldAt) }.take(4)
            }
            if (recentDevices.isEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = Color.White,
                    shadowElevation = 1.dp
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("No phones yet", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(4.dp))
                        Text("Tap \"Buy\" to add your first purchase.", style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    recentDevices.forEach { dev ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onNavigate(if (dev.status == "Sold") Routes.SOLD else if (isSeller) Routes.READY_STOCK else Routes.OVERALL_STOCK) },
                            shape = RoundedCornerShape(14.dp),
                            color = Color.White,
                            shadowElevation = 1.dp
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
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
                                    if (dev.inventoryTags.isNotEmpty()) {
                                        Text(
                                            dev.inventoryTags.joinToString(" • "),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MobiColors.IndigoPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    StatusBadge(dev.status)
                                    GradeBadge(dev.grade)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TradeMatrixTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    containerColor: Color,
    iconBg: Color,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (enabled) containerColor else Color(0xFFF1F5F9)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .background(if (enabled) iconBg else Color(0xFFCBD5E1), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
            }
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = if (enabled) Color(0xFF0F172A) else Color(0xFF94A3B8),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF64748B),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun StockPulseChip(
    label: String,
    count: Int,
    dotColor: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(dotColor))
        Text("$count", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = Color(0xFF64748B))
    }
}
