package com.mobicart.ui.screens.reports

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mobicart.ui.components.*
import com.mobicart.ui.navigation.Routes
import com.mobicart.ui.theme.MobiColors
import com.mobicart.ui.viewmodel.MobiCartViewModel
import com.mobicart.util.DocumentExporter
import com.mobicart.util.Formatters

/**
 * Dedicated Reports & Financial Analytics Tab (moved out of Dashboard):
 * - Today's Sales, Today's Profit, Stock Valuation, Sold Stock, Remaining Stock, Stock Under Repair
 * - Daily & Monthly Profit Reports + 7-Day Canvas Chart
 * - Cash & UPI Collection Reports
 * - SIM Sales Register summary
 * - Dues & KYC Register PDF Export
 */
@Composable
fun ReportsScreen(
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
    val simSales by vm.simSales.collectAsState()
    val shopConfig by vm.shopConfig.collectAsState()
    val aiResponse by vm.aiResponse.collectAsState()
    val isAiLoading by vm.isAiLoading.collectAsState()

    var aiQuery by remember { mutableStateOf("") }
    var previewPdf by remember { mutableStateOf<Pair<Uri, String>?>(null) }

    previewPdf?.let { (uri, title) ->
        PdfPreviewDialog(pdfUri = uri, title = title, onDismiss = { previewPdf = null })
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Reports & Analytics", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            TextButton(onClick = { if (isPinUnlocked) vm.lockPin() else onRequestPin {} }) {
                Icon(
                    if (isPinUnlocked) Icons.Default.LockOpen else Icons.Default.Lock,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(if (isPinUnlocked) "Lock" else "Unlock Profit")
            }
        }

        // Core 6 Moved Metrics
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KpiCard(
                title = "Today's Sales",
                value = Formatters.currency(metrics.todaySales),
                icon = Icons.Default.TrendingUp,
                accent = MobiColors.IndigoPrimary,
                subtitle = "Purchases: ${Formatters.currency(metrics.todayPurchases)}",
                modifier = Modifier.weight(1f)
            )
            ElevatedCard(modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)) {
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
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ElevatedCard(modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text("Stock Valuation", style = MaterialTheme.typography.labelMedium, color = MobiColors.TextMuted)
                    Spacer(Modifier.height(6.dp))
                    PinProtectedAmount(
                        amount = metrics.stockValuation,
                        isUnlocked = isPinUnlocked,
                        onRequestUnlock = { onRequestPin {} },
                        color = MobiColors.IndigoPrimary
                    )
                    Text("Buy + Repair cost", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                }
            }
            KpiCard(
                title = "Sold Stock",
                value = "${metrics.soldStockCount} Units",
                icon = Icons.Default.Sell,
                accent = MobiColors.EmeraldSuccess,
                subtitle = "This month: ${metrics.monthlySoldCount}",
                modifier = Modifier.weight(1f),
                onClick = { onNavigate(Routes.SALES_HISTORY) }
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KpiCard(
                title = "Remaining Stock",
                value = "${metrics.currentStockCount} Units",
                icon = Icons.Default.Smartphone,
                accent = MobiColors.TealAccent,
                subtitle = "${metrics.readyToSellCount} Ready • ${metrics.notReadyCount} Not Ready",
                modifier = Modifier.weight(1f),
                onClick = { onNavigate(Routes.OVERALL_STOCK) }
            )
            KpiCard(
                title = "Stock Under Repair",
                value = "${metrics.inRepairCount} Units",
                icon = Icons.Default.Build,
                accent = MobiColors.AmberWarning,
                subtitle = "Awaiting refurb/parts",
                modifier = Modifier.weight(1f),
                onClick = { onNavigate(Routes.PENDING_ITEMS) }
            )
        }

        // Daily & Monthly Profit Report + Cumulative Margin
        val netMarginPct = if (metrics.monthlySales > 0.0) (metrics.monthlyProfit / metrics.monthlySales) * 100.0 else 0.0
        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Profitability & Margin Report", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text("Monthly Sales", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                        Text(Formatters.currency(metrics.monthlySales), fontWeight = FontWeight.Bold)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Monthly Profit (${String.format("%.1f", netMarginPct)}%)", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                        PinProtectedAmount(
                            amount = metrics.monthlyProfit,
                            isUnlocked = isPinUnlocked,
                            onRequestUnlock = { onRequestPin {} }
                        )
                    }
                }
                HorizontalDivider()
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text("Cumulative All-Time Sales", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                        Text(Formatters.currency(metrics.cumulativeSales), fontWeight = FontWeight.SemiBold)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Cumulative Profit (${String.format("%.1f", metrics.cumulativeMarginPercent)}%)", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                        PinProtectedAmount(
                            amount = metrics.cumulativeProfit,
                            isUnlocked = isPinUnlocked,
                            onRequestUnlock = { onRequestPin {} }
                        )
                    }
                }
                HorizontalDivider()
                SalesProfitCanvasChart(points = weeklySeries, showProfitBars = isPinUnlocked)
            }
        }

        // Cash & UPI Collection Reports
        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Cash & UPI Collection Report", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text("Today Cash", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                        Text(Formatters.currency(metrics.todayCashCollection), fontWeight = FontWeight.Bold, color = MobiColors.EmeraldSuccess)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Today UPI", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                        Text(Formatters.currency(metrics.todayUpiCollection), fontWeight = FontWeight.Bold, color = MobiColors.IndigoPrimary)
                    }
                }
                HorizontalDivider()
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text("Monthly Cash", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                        Text(Formatters.currency(metrics.monthlyCashCollection), fontWeight = FontWeight.SemiBold)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Monthly UPI", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                        Text(Formatters.currency(metrics.monthlyUpiCollection), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // Dues & SIM Register Quick Cards
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KpiCard(
                title = "Customer Dues",
                value = Formatters.currency(metrics.receivableDues),
                icon = Icons.Default.CallReceived,
                accent = MobiColors.EmeraldSuccess,
                subtitle = "Payables: ${Formatters.currency(metrics.payableDues)}",
                modifier = Modifier.weight(1f),
                onClick = { onNavigate(Routes.DUES) }
            )
            KpiCard(
                title = "SIM Sales Register",
                value = "${simSales.size} SIMs",
                icon = Icons.Default.SimCard,
                accent = MobiColors.TealAccent,
                subtitle = "Comm: ${Formatters.currency(metrics.simCommissionMonth)}",
                modifier = Modifier.weight(1f),
                onClick = { onNavigate(Routes.SIM_SALE) }
            )
        }

        // Branch Comparison
        if (selectedBranchId == "ALL" && branchRows.isNotEmpty()) {
            ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Branch Comparison", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    branchRows.forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(row.branchName, fontWeight = FontWeight.SemiBold)
                                Text("${row.stockCount} active phones", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(Formatters.currency(row.salesTotal), fontWeight = FontWeight.Bold)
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

        // Exports: P&L PDF, CSV, KYC Register PDF
        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Export & Print Registers", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onRequestPin {
                                DocumentExporter.exportPnLReportTablePdf(
                                    context = context,
                                    shop = shopConfig,
                                    scopeName = vm.branchName(selectedBranchId),
                                    metrics = metrics,
                                    branchRows = branchRows,
                                    devices = devices
                                ).onSuccess { uri ->
                                    previewPdf = uri to "Profit & Stock Table Report"
                                }.onFailure { vm.showMessage("PDF error: ${it.message}") }
                            }
                        }
                    ) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("P&L PDF")
                    }

                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onRequestPin {
                                DocumentExporter.exportTransactionsCsv(context, transactions, includeCostAndProfit = true)
                                    .onSuccess { uri -> DocumentExporter.shareUri(context, uri, "text/csv", "Share Transactions CSV") }
                            }
                        }
                    ) {
                        Icon(Icons.Default.TableView, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("CSV")
                    }
                }
                OutlinedButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        DocumentExporter.exportKycRegisterTablePdf(context, devices, shopConfig)
                            .onSuccess { uri -> previewPdf = uri to "Customer KYC Register (Table)" }
                            .onFailure { vm.showMessage("PDF error: ${it.message}") }
                    }
                ) {
                    Icon(Icons.Default.Badge, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("View / Share KYC Register PDF")
                }
            }
        }

        // Optional Gemini Store Analytics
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
                if (isAiLoading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                if (!aiResponse.isNullOrBlank()) {
                    Surface(color = MobiColors.TealAccent.copy(alpha = 0.08f), shape = RoundedCornerShape(10.dp)) {
                        Text(aiResponse!!, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
                    }
                }
            }
        }
    }
}
