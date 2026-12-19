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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    val pendingUsers by vm.pendingUsers.collectAsState()
    val activeReminders by vm.activeReminders.collectAsState()

    val canBuy = activeRole.hasModulePermission(AppModuleKey.BUY_PHONE, PermissionAction.VIEW)
    val canDealerBuy = activeRole.hasModulePermission(AppModuleKey.DEALER_BUY, PermissionAction.VIEW)
    val canSell = activeRole.hasModulePermission(AppModuleKey.SELL_PHONE, PermissionAction.VIEW)
    val canGuessBuyback = activeRole.hasModulePermission(AppModuleKey.BUY_BACK_GUESS, PermissionAction.VIEW)
    val canPhoneCheck = activeRole.hasModulePermission(AppModuleKey.PHONE_CHECK, PermissionAction.VIEW)
    val canViewInventory = activeRole.hasModulePermission(AppModuleKey.INVENTORY_MANAGEMENT, PermissionAction.VIEW)
    val canEditInventory = activeRole.hasModulePermission(AppModuleKey.INVENTORY_MANAGEMENT, PermissionAction.EDIT)
    val canShareStock = activeRole.hasModulePermission(AppModuleKey.SHARE_STOCK, PermissionAction.VIEW)
    val canTxnHistory = activeRole.hasModulePermission(AppModuleKey.TRANSACTION_HISTORY, PermissionAction.VIEW)
    val canViewAnalytics = !isSeller && activeRole.hasModulePermission(AppModuleKey.DASHBOARD_ANALYTICS, PermissionAction.VIEW)
    val canViewPurchase = activeRole.allowsFinancial(FinancialFieldPermission.PURCHASE_AMOUNT)
    val canViewSelling = activeRole.allowsFinancial(FinancialFieldPermission.SELLING_PRICE)
    val canViewDues = activeRole.allowsFinancial(FinancialFieldPermission.OUTSTANDING_DUES)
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

            // Overview Pipeline & Financial Summary Cards (Net Profit kept exclusively in Reports)
            val salesVal = if (showMonthMetrics) metrics.monthlySales else metrics.todaySales
            val soldCount = if (showMonthMetrics) metrics.monthlySoldCount else metrics.todaySoldCount
            val buyVal = if (showMonthMetrics) metrics.monthlyPurchases else metrics.todayPurchases
            val buyCount = if (showMonthMetrics) metrics.monthlyPurchaseCount else metrics.todayPurchaseCount

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val isWide = maxWidth >= 600.dp
                if (isWide) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OverviewPipelineCard(
                            title = "Total Sales",
                            subtitle = "Revenue",
                            value = if (canViewSelling) Formatters.currency(salesVal) else "$soldCount Sold",
                            foot = "$soldCount unit(s)",
                            icon = Icons.Default.ShoppingBag,
                            accent = Color(0xFF134E35),
                            containerColor = Color(0xFFECFDF5),
                            onClick = { onNavigate(Routes.SOLD) },
                            modifier = Modifier.weight(1f)
                        )
                        OverviewPipelineCard(
                            title = "Total Buy",
                            subtitle = "Purchases",
                            value = if (canViewPurchase && !isSeller) Formatters.currency(buyVal) else "$buyCount Bought",
                            foot = "$buyCount unit(s)",
                            icon = Icons.Default.Inventory2,
                            accent = Color(0xFF0D9488),
                            containerColor = Color(0xFFF0FDFA),
                            onClick = { onNavigate(Routes.BUY_PHONE) },
                            modifier = Modifier.weight(1f)
                        )
                        OverviewPipelineCard(
                            title = "Pipeline Value",
                            subtitle = "Under Repair",
                            value = if (canViewPurchase && !isSeller) Formatters.currency(metrics.pipelineRepairValue)
                            else "${metrics.pipelineRepairCount} Units",
                            foot = "${metrics.pipelineRepairCount} in repair",
                            icon = Icons.Default.Build,
                            accent = Color(0xFFD97706),
                            containerColor = Color(0xFFFFFBEB),
                            onClick = { onNavigate(if (isSeller) Routes.READY_STOCK else Routes.OVERALL_STOCK) },
                            modifier = Modifier.weight(1f)
                        )
                        OverviewPipelineCard(
                            title = "Cash Receivable",
                            subtitle = "Pending Dues",
                            value = if (canViewDues) Formatters.currency(metrics.receivableDues) else "Restricted",
                            foot = "Open dues",
                            icon = Icons.Default.CallReceived,
                            accent = if (metrics.receivableDues > 0.0) Color(0xFFE11D48) else Color(0xFF059669),
                            containerColor = if (metrics.receivableDues > 0.0) Color(0xFFFFF1F2) else Color(0xFFF8FAFC),
                            onClick = {
                                if (activeRole.hasModulePermission(AppModuleKey.DUES_MANAGEMENT, PermissionAction.VIEW) ||
                                    activeRole.hasModulePermission(AppModuleKey.PARTIAL_DUE_PAYMENTS, PermissionAction.VIEW)
                                ) {
                                    onNavigate(Routes.DUES)
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OverviewPipelineCard(
                                title = "Total Sales",
                                subtitle = "Revenue",
                                value = if (canViewSelling) Formatters.currency(salesVal) else "$soldCount Sold",
                                foot = "$soldCount unit(s)",
                                icon = Icons.Default.ShoppingBag,
                                accent = Color(0xFF134E35),
                                containerColor = Color(0xFFECFDF5),
                                onClick = { onNavigate(Routes.SOLD) },
                                modifier = Modifier.weight(1f)
                            )
                            OverviewPipelineCard(
                                title = "Total Buy",
                                subtitle = "Purchases",
                                value = if (canViewPurchase && !isSeller) Formatters.currency(buyVal) else "$buyCount Bought",
                                foot = "$buyCount unit(s)",
                                icon = Icons.Default.Inventory2,
                                accent = Color(0xFF0D9488),
                                containerColor = Color(0xFFF0FDFA),
                                onClick = { onNavigate(Routes.BUY_PHONE) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OverviewPipelineCard(
                                title = "Pipeline Value",
                                subtitle = "Under Repair",
                                value = if (canViewPurchase && !isSeller) Formatters.currency(metrics.pipelineRepairValue)
                                else "${metrics.pipelineRepairCount} Units",
                                foot = "${metrics.pipelineRepairCount} in repair",
                                icon = Icons.Default.Build,
                                accent = Color(0xFFD97706),
                                containerColor = Color(0xFFFFFBEB),
                                onClick = { onNavigate(if (isSeller) Routes.READY_STOCK else Routes.OVERALL_STOCK) },
                                modifier = Modifier.weight(1f)
                            )
                            OverviewPipelineCard(
                                title = "Cash Receivable",
                                subtitle = "Pending Dues",
                                value = if (canViewDues) Formatters.currency(metrics.receivableDues) else "Restricted",
                                foot = "Open dues",
                                icon = Icons.Default.CallReceived,
                                accent = if (metrics.receivableDues > 0.0) Color(0xFFE11D48) else Color(0xFF059669),
                                containerColor = if (metrics.receivableDues > 0.0) Color(0xFFFFF1F2) else Color(0xFFF8FAFC),
                                onClick = {
                                    if (activeRole.hasModulePermission(AppModuleKey.DUES_MANAGEMENT, PermissionAction.VIEW) ||
                                        activeRole.hasModulePermission(AppModuleKey.PARTIAL_DUE_PAYMENTS, PermissionAction.VIEW)
                                    ) {
                                        onNavigate(Routes.DUES)
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // QUICK TRADE — Select workflow (Featured Hero Card + 7 Operational Tools Grid + Sell Out)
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

            // Featured Card: Assess Phone Health & Buyback
            if (canGuessBuyback || canPhoneCheck) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable {
                            onNavigate(if (canGuessBuyback) Routes.BUYBACK_CALC else Routes.DIAGNOSTICS)
                        },
                    shape = RoundedCornerShape(18.dp),
                    shadowElevation = 3.dp
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Brush.horizontalGradient(listOf(NavyTop, Color(0xFF134E35))))
                            .padding(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(46.dp)
                                        .background(GlassCardBg, RoundedCornerShape(12.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.FactCheck, contentDescription = null, tint = Color(0xFF34D399), modifier = Modifier.size(24.dp))
                                }
                                Column {
                                    Text(
                                        "Assess Phone Health & Buyback",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color.White
                                    )
                                    Text(
                                        "13-point diagnostics, stock health & Gemini AI offer",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFFCBD5E1)
                                    )
                                }
                            }
                            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = Color.White)
                        }
                    }
                }
            }

            // Row 1: Buy & Dealer Buy (Side by side)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TradeMatrixTile(
                    title = "Buy",
                    subtitle = "Customer KYC",
                    icon = Icons.Default.PersonAdd,
                    containerColor = BuyCustomerBg,
                    iconBg = Color(0xFF10B981),
                    enabled = canBuy,
                    onClick = { onNavigate(Routes.BUY_PHONE) },
                    modifier = Modifier.weight(1f)
                )
                TradeMatrixTile(
                    title = "Dealer Buy",
                    subtitle = "Bulk B2B",
                    icon = Icons.Default.LocalShipping,
                    containerColor = BuyDealerBg,
                    iconBg = Color(0xFF0D9488),
                    enabled = canDealerBuy,
                    onClick = { onNavigate(Routes.DEALER_BUY) },
                    modifier = Modifier.weight(1f)
                )
            }

            // Row 2: Sell & Dealer Sell (Side by side)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TradeMatrixTile(
                    title = "Sell",
                    subtitle = "Retail POS",
                    icon = Icons.Default.ShoppingBag,
                    containerColor = SellCustomerBg,
                    iconBg = Color(0xFF4F46E5),
                    enabled = canSell,
                    onClick = { onNavigate("${Routes.SELL_PHONE}?saleChannel=Customer") },
                    modifier = Modifier.weight(1f)
                )
                TradeMatrixTile(
                    title = "Dealer Sell",
                    subtitle = "B2B Lot",
                    icon = Icons.Default.Inventory,
                    containerColor = SellDealerBg,
                    iconBg = Color(0xFF0F172A),
                    enabled = canSell,
                    onClick = { onNavigate("${Routes.SELL_PHONE}?saleChannel=Dealer") },
                    modifier = Modifier.weight(1f)
                )
            }

            // Row 3: Inventory & Management Shortcuts (Unified Square-Shaped 2x2 Section)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = Color.White,
                shadowElevation = 2.dp
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Inventory & Management",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = MobiColors.TextPrimary
                        )
                        Text(
                            "4 quick actions",
                            style = MaterialTheme.typography.labelSmall,
                            color = MobiColors.TextMuted
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        InventoryQuadrantTile(
                            title = "Ready to Sell",
                            subtitle = "Catalog & Share",
                            icon = Icons.Default.Share,
                            containerColor = Color(0xFFECFDF5),
                            iconBg = Color(0xFF059669),
                            enabled = canViewInventory || canShareStock,
                            onClick = { onNavigate(Routes.READY_STOCK) },
                            modifier = Modifier.weight(1f)
                        )
                        InventoryQuadrantTile(
                            title = "Inventory Management",
                            subtitle = "Master ledger",
                            icon = Icons.Default.Smartphone,
                            containerColor = Color(0xFFF0FDFA),
                            iconBg = Color(0xFF0F766E),
                            enabled = canViewInventory && !isSeller,
                            onClick = { onNavigate(Routes.OVERALL_STOCK) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        InventoryQuadrantTile(
                            title = "Dealer Phone Grading",
                            subtitle = "Grades & refurb",
                            icon = Icons.Default.Grade,
                            containerColor = Color(0xFFFFFBEB),
                            iconBg = Color(0xFFD97706),
                            enabled = canEditInventory && !isSeller,
                            onClick = { onNavigate(Routes.DEALER_GRADING) },
                            modifier = Modifier.weight(1f)
                        )
                        InventoryQuadrantTile(
                            title = "Stock Audit",
                            subtitle = "Shelf IMEI scan",
                            icon = Icons.Default.QrCodeScanner,
                            containerColor = Color(0xFFEEF2FF),
                            iconBg = Color(0xFF0F172A),
                            enabled = canEditInventory && !isSeller,
                            onClick = { onNavigate(Routes.STOCK_AUDIT) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            if (canTxnHistory) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onNavigate(Routes.SALES_HISTORY) },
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .background(Color(0xFFEEF2FF), RoundedCornerShape(10.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.ReceiptLong, contentDescription = null, tint = Color(0xFF4F46E5), modifier = Modifier.size(20.dp))
                            }
                            Column {
                                Text("Transaction History", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold)
                                Text("View sales, purchases & photo log", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                            }
                        }
                        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MobiColors.TextMuted)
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

            Spacer(Modifier.height(8.dp))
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
            .heightIn(min = 104.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = if (enabled) containerColor else Color(0xFFF1F5F9)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .background(if (enabled) iconBg else Color(0xFFCBD5E1), RoundedCornerShape(11.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
            }
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.ExtraBold,
                color = if (enabled) MobiColors.TextPrimary else Color(0xFF94A3B8),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = MobiColors.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun InventoryQuadrantTile(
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
            .heightIn(min = 108.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (enabled) containerColor else Color(0xFFF1F5F9)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .background(if (enabled) iconBg else Color(0xFFCBD5E1), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.height(8.dp))
            Text(
                title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.ExtraBold,
                color = if (enabled) MobiColors.TextPrimary else Color(0xFF94A3B8),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MobiColors.TextMuted,
                textAlign = TextAlign.Center,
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

@Composable
private fun OverviewPipelineCard(
    title: String,
    subtitle: String,
    value: String,
    foot: String,
    icon: ImageVector,
    accent: Color,
    containerColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .heightIn(min = 126.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = Color.White,
        shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.sp, lineHeight = 17.sp),
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF0F172A),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, lineHeight = 14.sp),
                        color = Color(0xFF64748B),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .background(containerColor, RoundedCornerShape(9.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(17.dp))
                }
            }
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val baseSp = when {
                    value.length >= 11 -> 20f
                    value.length >= 9 -> 24f
                    value.length >= 7 -> 26f
                    else -> 30f
                }
                val widthCappedSp = if (maxWidth < 140.dp && value.length >= 7) minOf(baseSp, 22f) else baseSp
                Text(
                    text = value,
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontSize = widthCappedSp.sp,
                        lineHeight = (widthCappedSp * 1.15f).sp,
                        fontFeatureSettings = "tnum"
                    ),
                    fontWeight = FontWeight.Bold,
                    color = accent,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip
                )
            }
            Text(
                foot,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 15.sp),
                color = Color(0xFF64748B),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
