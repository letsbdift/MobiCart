package com.mobicart.ui.screens.dashboard

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mobicart.ui.components.*
import com.mobicart.ui.navigation.Routes
import com.mobicart.ui.theme.MobiColors
import com.mobicart.ui.viewmodel.MobiCartViewModel
import com.mobicart.util.DocumentExporter
import com.mobicart.util.Formatters

private data class QuickShortcut(val label: String, val icon: ImageVector, val route: String)

@Composable
fun DashboardScreen(
    vm: MobiCartViewModel,
    onNavigate: (String) -> Unit,
    onRequestPin: (() -> Unit) -> Unit
) {
    val context = LocalContext.current
    val metrics by vm.dashboardMetrics.collectAsState()
    val weeklySeries by vm.weeklySeries.collectAsState()
    val branchRows by vm.branchComparison.collectAsState()
    val selectedBranchId by vm.selectedBranchId.collectAsState()
    val isPinUnlocked by vm.isPinUnlocked.collectAsState()
    val transactions by vm.transactions.collectAsState()
    val devices by vm.devices.collectAsState()
    val shopConfig by vm.shopConfig.collectAsState()
    val aiResponse by vm.aiResponse.collectAsState()
    val isAiLoading by vm.isAiLoading.collectAsState()

    var aiQuery by remember { mutableStateOf("") }

    val shortcuts = remember {
        listOf(
            QuickShortcut("Buy Phone", Icons.Default.AddShoppingCart, Routes.BUY_PHONE),
            QuickShortcut("Dealer Buy", Icons.Default.LocalShipping, Routes.DEALER_BUY),
            QuickShortcut("Sell Phone", Icons.Default.PointOfSale, Routes.SELL_PHONE),
            QuickShortcut("Phone Check", Icons.Default.FactCheck, Routes.DIAGNOSTICS),
            QuickShortcut("Buyback Calc", Icons.Default.Calculate, Routes.BUYBACK_CALC),
            QuickShortcut("Ready Stock", Icons.Default.Inventory2, Routes.READY_STOCK),
            QuickShortcut("Stock Audit", Icons.Default.QrCodeScanner, Routes.STOCK_AUDIT),
            QuickShortcut("SIM Sale", Icons.Default.SimCard, Routes.SIM_SALE),
            QuickShortcut("Dues", Icons.Default.AccountBalanceWallet, Routes.DUES),
            QuickShortcut("Pending", Icons.Default.Build, Routes.PENDING_ITEMS),
            QuickShortcut("KYC Vault", Icons.Default.Badge, Routes.KYC_MANAGEMENT)
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Quick Action Strip
        Text("Quick Actions", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(shortcuts) { item ->
                ElevatedCard(
                    onClick = { onNavigate(item.route) },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(item.icon, contentDescription = null, tint = MobiColors.IndigoPrimary, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.height(4.dp))
                        Text(item.label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }

        // Today's Overview
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Today's Overview", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            TextButton(onClick = {
                if (isPinUnlocked) vm.lockPin() else onRequestPin {}
            }) {
                Icon(
                    if (isPinUnlocked) Icons.Default.LockOpen else Icons.Default.Lock,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(if (isPinUnlocked) "Lock Margins" else "Unlock Profit")
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ElevatedCard(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text("Today's Profit", style = MaterialTheme.typography.labelMedium, color = MobiColors.TextMuted)
                    Spacer(Modifier.height(6.dp))
                    PinProtectedAmount(
                        amount = metrics.todayProfit,
                        isUnlocked = isPinUnlocked,
                        onRequestUnlock = { onRequestPin {} }
                    )
                    Text("Incl. SIM margin", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                }
            }
            KpiCard(
                title = "Today's Sales",
                value = Formatters.currency(metrics.todaySales),
                icon = Icons.Default.TrendingUp,
                accent = MobiColors.IndigoPrimary,
                subtitle = "Purchases: ${Formatters.currency(metrics.todayPurchases)}",
                modifier = Modifier.weight(1f),
                onClick = { onNavigate(Routes.SALES_HISTORY) }
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KpiCard(
                title = "Current Stock",
                value = "${metrics.currentStockCount} Units",
                icon = Icons.Default.Smartphone,
                accent = MobiColors.TealAccent,
                subtitle = "${metrics.readyToSellCount} Ready • ${metrics.inRepairCount} Repair",
                modifier = Modifier.weight(1f),
                onClick = { onNavigate(Routes.OVERALL_STOCK) }
            )
            ElevatedCard(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text("Stock Valuation", style = MaterialTheme.typography.labelMedium, color = MobiColors.TextMuted)
                    Spacer(Modifier.height(6.dp))
                    PinProtectedAmount(
                        amount = metrics.stockValuation,
                        isUnlocked = isPinUnlocked,
                        onRequestUnlock = { onRequestPin {} },
                        color = MobiColors.IndigoPrimary
                    )
                    Text("Buy + Repair basis", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                }
            }
        }

        // Monthly Overview
        Text("Monthly Overview", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ElevatedCard(modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text("Monthly Profit", style = MaterialTheme.typography.labelMedium, color = MobiColors.TextMuted)
                    Spacer(Modifier.height(6.dp))
                    PinProtectedAmount(
                        amount = metrics.monthlyProfit,
                        isUnlocked = isPinUnlocked,
                        onRequestUnlock = { onRequestPin {} }
                    )
                    Text("SIM Comm: ${Formatters.currency(metrics.simCommissionMonth)}", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                }
            }
            KpiCard(
                title = "Monthly Sales",
                value = Formatters.currency(metrics.monthlySales),
                icon = Icons.Default.CalendarMonth,
                accent = MobiColors.AmberWarning,
                subtitle = "${metrics.monthlySoldCount} phones sold",
                modifier = Modifier.weight(1f)
            )
        }

        // Dues Summary Bar
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KpiCard(
                title = "Customer Receivables",
                value = Formatters.currency(metrics.receivableDues),
                icon = Icons.Default.CallReceived,
                accent = MobiColors.EmeraldSuccess,
                modifier = Modifier.weight(1f),
                onClick = { onNavigate(Routes.DUES) }
            )
            KpiCard(
                title = "Dealer Payables",
                value = Formatters.currency(metrics.payableDues),
                icon = Icons.Default.CallMade,
                accent = MobiColors.RoseDanger,
                modifier = Modifier.weight(1f),
                onClick = { onNavigate(Routes.DUES) }
            )
        }

        // 7-Day Compose Canvas Chart
        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp)) {
                Text("7-Day Sales & Profit Trend", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                SalesProfitCanvasChart(
                    points = weeklySeries,
                    showProfitBars = isPinUnlocked
                )
            }
        }

        // Branch Comparison (shown prominently in All Branches mode)
        if (selectedBranchId == "ALL" && branchRows.isNotEmpty()) {
            ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Branch Comparison", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    branchRows.forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(row.branchName, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                                Text("${row.stockCount} active phones", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(Formatters.currency(row.salesTotal), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                if (isPinUnlocked) {
                                    Text("Profit: ${Formatters.currency(row.profitTotal)}", style = MaterialTheme.typography.labelSmall, color = MobiColors.EmeraldSuccess)
                                }
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }

        // Detailed Report Exports (PIN-gated for full financial reports)
        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Export Detailed Reports", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onRequestPin {
                                val lines = buildList {
                                    add("Scope: ${vm.branchName(selectedBranchId)}")
                                    add("Today Sales: ${Formatters.currency(metrics.todaySales)} | Today Profit: ${Formatters.currency(metrics.todayProfit)}")
                                    add("Monthly Sales: ${Formatters.currency(metrics.monthlySales)} | Monthly Profit: ${Formatters.currency(metrics.monthlyProfit)}")
                                    add("Active Stock: ${metrics.currentStockCount} Units | Valuation: ${Formatters.currency(metrics.stockValuation)}")
                                    add("Receivables: ${Formatters.currency(metrics.receivableDues)} | Payables: ${Formatters.currency(metrics.payableDues)}")
                                    add("--- Branch Breakdown ---")
                                    branchRows.forEach {
                                        add("${it.branchName}: Stock ${it.stockCount}, Sales ${Formatters.currency(it.salesTotal)}, Profit ${Formatters.currency(it.profitTotal)}")
                                    }
                                    add("--- Inventory Valuation ---")
                                    devices.filter { it.status != "Sold" }.forEach {
                                        add("${it.displayTitle()} (${it.imei.takeLast(6)}) | ${it.status} | Cost ${Formatters.currency(it.totalCost())}")
                                    }
                                }
                                DocumentExporter.exportLinesPdf(
                                    context = context,
                                    fileName = "MobiCart_PnL_${System.currentTimeMillis()}.pdf",
                                    title = "${shopConfig.shopName} — Profit & Valuation Report",
                                    subtitle = "Generated ${Formatters.dateTime(System.currentTimeMillis())}",
                                    lines = lines
                                ).onSuccess { uri ->
                                    DocumentExporter.shareUri(context, uri, "application/pdf", "Share P&L Report PDF")
                                }.onFailure { vm.showMessage("Export failed: ${it.message}") }
                            }
                        }
                    ) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("P&L PDF")
                    }

                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onRequestPin {
                                DocumentExporter.exportTransactionsCsv(context, transactions, includeCostAndProfit = true)
                                    .onSuccess { uri ->
                                        DocumentExporter.shareUri(context, uri, "text/csv", "Share Transactions CSV")
                                    }.onFailure { vm.showMessage("CSV failed: ${it.message}") }
                            }
                        }
                    ) {
                        Icon(Icons.Default.TableView, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Export CSV")
                    }
                }
            }
        }

        // Optional Gemini AI Store Analytics Assistant
        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MobiColors.TealAccent)
                    Spacer(Modifier.width(8.dp))
                    Text("Gemini Store Analytics", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
                OutlinedTextField(
                    value = aiQuery,
                    onValueChange = { aiQuery = it },
                    label = { Text("Ask about stock turnover, margins, or dues...") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    trailingIcon = {
                        IconButton(
                            enabled = aiQuery.isNotBlank() && !isAiLoading,
                            onClick = { vm.askGeminiAnalytics(aiQuery) }
                        ) {
                            Icon(Icons.Default.Send, contentDescription = "Ask Gemini")
                        }
                    }
                )
                if (isAiLoading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                if (!aiResponse.isNullOrBlank()) {
                    Surface(
                        color = MobiColors.TealAccent.copy(alpha = 0.08f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            aiResponse!!,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}
