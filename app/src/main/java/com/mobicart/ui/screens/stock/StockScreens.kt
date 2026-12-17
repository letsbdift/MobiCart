package com.mobicart.ui.screens.stock

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mobicart.data.model.*
import com.mobicart.ui.components.*
import com.mobicart.ui.theme.MobiColors
import com.mobicart.ui.viewmodel.MobiCartViewModel
import com.mobicart.util.DocumentExporter
import com.mobicart.util.ExcelXlsxExporter
import com.mobicart.util.Formatters

@Composable
fun ReadyStockScreen(
    vm: MobiCartViewModel,
    onSellDevice: (PhoneDevice) -> Unit
) {
    val devices by vm.devices.collectAsState()
    val branches by vm.branches.collectAsState()
    val shopConfig by vm.shopConfig.collectAsState()
    val isSeller by vm.isSellerRole.collectAsState()
    val isPinUnlocked by vm.isPinUnlocked.collectAsState()
    val activeRole by vm.activeRole.collectAsState()
    val canShareStock = activeRole.hasModulePermission(AppModuleKey.SHARE_STOCK, PermissionAction.VIEW) ||
        activeRole.hasModulePermission(AppModuleKey.SHARE_STOCK, PermissionAction.CREATE)
    val context = LocalContext.current

    var search by remember { mutableStateOf("") }
    var selectedGrade by remember { mutableStateOf("All") }
    var readyFilter by remember { mutableStateOf("Ready") } // "Ready", "Not Ready", "All"
    var showShareDialog by remember { mutableStateOf(false) }
    var shareDate by remember { mutableStateOf(System.currentTimeMillis()) }
    var shareExpiryDate by remember { mutableStateOf(System.currentTimeMillis() + 7L * 86_400_000L) }
    var previewPdfUri by remember { mutableStateOf<Uri?>(null) }

    previewPdfUri?.let { uri ->
        PdfPreviewDialog(pdfUri = uri, title = "Ready to Sell Stock (Table PDF)", onDismiss = { previewPdfUri = null })
    }

    val activeStock = remember(devices) { devices.filter { it.status != DeviceStatus.SOLD } }
    val filtered = remember(activeStock, search, selectedGrade, readyFilter) {
        activeStock.filter { d ->
            val matchReady = when (readyFilter) {
                "Ready" -> d.readyStatusLabel() == "Ready"
                "Not Ready" -> d.readyStatusLabel() == "Not Ready"
                else -> true
            }
            val matchGrade = selectedGrade == "All" || d.grade == selectedGrade
            val matchSearch = search.isBlank() ||
                d.displayTitle().contains(search, ignoreCase = true) ||
                d.imei.contains(search)
            matchReady && matchGrade && matchSearch
        }
    }

    if (showShareDialog) {
        AlertDialog(
            onDismissRequest = { showShareDialog = false },
            title = { Text("Share Ready Stock (${filtered.size} Units)", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Columns included: IMEI Number | Model Name | Storage | RAM | Selling Price",
                        style = MaterialTheme.typography.bodySmall,
                        color = MobiColors.TextMuted
                    )
                    ReusableDateField(
                        label = "Share Date",
                        millis = shareDate,
                        onDateSelected = { shareDate = it },
                        modifier = Modifier.fillMaxWidth()
                    )
                    ReusableDateField(
                        label = "Stock Offer Expiry Date",
                        millis = shareExpiryDate,
                        onDateSelected = { shareExpiryDate = it },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    showShareDialog = false
                    ExcelXlsxExporter.exportReadyStockXlsx(context, filtered)
                        .onSuccess { uri ->
                            DocumentExporter.shareUri(
                                context,
                                uri,
                                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                "Share Stock Excel (.xlsx)"
                            )
                        }
                        .onFailure { vm.showMessage("Excel export failed: ${it.message}") }
                }) {
                    Icon(Icons.Default.TableChart, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Excel (.xlsx)")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = {
                    showShareDialog = false
                    DocumentExporter.exportReadyStockTablePdf(context, filtered, shopConfig)
                        .onSuccess { uri -> previewPdfUri = uri }
                        .onFailure { vm.showMessage("PDF error: ${it.message}") }
                }) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("View / Share PDF")
                }
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        // Header with Share Stock right beside Ready to Sell Stock
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Ready to Sell Stock", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("${filtered.size} phones • Grade & Status view", style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
            }
            if (canShareStock) {
                FilledTonalButton(onClick = { showShareDialog = true }) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share Stock")
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("Search model or IMEI...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))

        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(listOf("Ready", "Not Ready", "All")) { st ->
                FilterChip(selected = readyFilter == st, onClick = { readyFilter = st }, label = { Text(st) })
            }
            items(listOf("All") + DeviceGrade.ALL) { gr ->
                if (gr != "All") {
                    FilterChip(selected = selectedGrade == gr, onClick = { selectedGrade = if (selectedGrade == gr) "All" else gr }, label = { Text(gr) })
                }
            }
        }
        Spacer(Modifier.height(8.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(filtered, key = { it.id }) { dev ->
                ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(dev.displayTitle(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                StatusBadge(dev.readyStatusLabel())
                                GradeBadge(dev.grade)
                            }
                        }
                        Text(
                            "IMEI: ${dev.imei} • ${dev.ram}/${dev.storage} • ${branches.firstOrNull { it.id == dev.branchId }?.name ?: dev.branchId}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MobiColors.TextMuted
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Sell: ${Formatters.currency(dev.targetSellPrice)}", fontWeight = FontWeight.Bold, color = MobiColors.IndigoPrimary)
                                if (dev.minSellingPrice > 0) {
                                    Text("Min Price: ${Formatters.currency(dev.minSellingPrice)}", style = MaterialTheme.typography.labelSmall, color = MobiColors.AmberWarning)
                                }
                                if (!isSeller && isPinUnlocked) {
                                    Text("Unit Cost (incl. repair): ${Formatters.currency(dev.totalCost())}", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                                }
                            }
                            if (dev.status == DeviceStatus.IN_STOCK || dev.status == DeviceStatus.RESERVED) {
                                Button(onClick = { onSellDevice(dev) }) {
                                    Icon(Icons.Default.PointOfSale, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Sell")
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
fun OverallStockScreen(
    vm: MobiCartViewModel,
    onRequestPin: (() -> Unit) -> Unit
) {
    val devices by vm.devices.collectAsState()
    val stockTransfers by vm.stockTransfers.collectAsState()
    val branches by vm.branches.collectAsState()
    val isPinUnlocked by vm.isPinUnlocked.collectAsState()
    val isSeller by vm.isSellerRole.collectAsState()
    val activeRole by vm.activeRole.collectAsState()
    val canEditStock = activeRole.hasModulePermission(AppModuleKey.INVENTORY_MANAGEMENT, PermissionAction.EDIT)
    val canDeleteStock = activeRole.hasModulePermission(AppModuleKey.INVENTORY_MANAGEMENT, PermissionAction.DELETE)

    var search by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf("All") }
    var gradeFilter by remember { mutableStateOf("All") }
    var dateFilter by remember { mutableStateOf(DateFilterState(DateRangePreset.ALL)) }
    var showMovements by remember { mutableStateOf(false) }
    var activeDevice by remember { mutableStateOf<PhoneDevice?>(null) }
    var transferDevice by remember { mutableStateOf<PhoneDevice?>(null) }

    val filtered = remember(devices, search, statusFilter, gradeFilter, dateFilter) {
        devices.filter { d ->
            val ms = statusFilter == "All" || d.status == statusFilter
            val mg = gradeFilter == "All" || d.grade == gradeFilter
            val relevantDate = if (d.status == DeviceStatus.SOLD && d.soldAt > 0L) d.soldAt else d.purchasedAt
            val md = dateFilter.matches(relevantDate)
            val mq = search.isBlank() ||
                d.displayTitle().contains(search, ignoreCase = true) ||
                d.imei.contains(search) ||
                d.customerName.contains(search, ignoreCase = true)
            ms && mg && md && mq
        }
    }
    val filteredMovements = remember(stockTransfers, dateFilter) {
        stockTransfers.filter { dateFilter.matches(it.timestamp) }
    }

    activeDevice?.let { dev ->
        var editRepairText by remember(dev.id) { mutableStateOf(dev.repairCost.toLong().toString()) }
        var editBuyText by remember(dev.id) { mutableStateOf(dev.buyPrice.toLong().toString()) }
        var editSellText by remember(dev.id) { mutableStateOf(dev.targetSellPrice.toLong().toString()) }
        var editMinPriceText by remember(dev.id) { mutableStateOf(dev.minSellingPrice.toLong().toString()) }
        var editStatus by remember(dev.id) { mutableStateOf(dev.status) }
        var editGrade by remember(dev.id) { mutableStateOf(dev.grade) }

        AlertDialog(
            onDismissRequest = { activeDevice = null },
            title = { Text(dev.displayTitle(), fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("IMEI: ${dev.imei}", style = MaterialTheme.typography.bodySmall)
                    Text("Branch: ${vm.branchName(dev.branchId)}", style = MaterialTheme.typography.bodySmall)
                    Text("Source: ${dev.sourceType} (${dev.dealerName.ifBlank { dev.customerName }})", style = MaterialTheme.typography.bodySmall)

                    DropdownField("Status", editStatus, DeviceStatus.ALL, { editStatus = it })
                    DropdownField("Grade", editGrade, DeviceGrade.ALL, { editGrade = it })

                    OutlinedTextField(
                        value = editSellText,
                        onValueChange = { editSellText = it.filter { c -> c.isDigit() } },
                        label = { Text("Target Selling Price (₹)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (!isSeller) {
                        OutlinedTextField(
                            value = editMinPriceText,
                            onValueChange = { editMinPriceText = it.filter { c -> c.isDigit() } },
                            label = { Text("Admin Minimum Selling Price (₹)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = editRepairText,
                            onValueChange = { editRepairText = it.filter { c -> c.isDigit() } },
                            label = { Text("Repair Cost (Added to Unit Cost ₹)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (isPinUnlocked) {
                            OutlinedTextField(
                                value = editBuyText,
                                onValueChange = { editBuyText = it.filter { c -> c.isDigit() } },
                                label = { Text("Buy Price (₹) [Unlocked]") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            TextButton(onClick = { onRequestPin {} }) {
                                Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Unlock PIN to edit Buy Price or Delete")
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                activeDevice = null
                                transferDevice = dev
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Transfer")
                        }
                        if (!isSeller && isPinUnlocked && canDeleteStock) {
                            OutlinedButton(
                                onClick = {
                                    vm.deleteDevice(dev)
                                    activeDevice = null
                                },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MobiColors.RoseDanger)
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (canEditStock) {
                    Button(onClick = {
                        val updated = dev.copy(
                            status = editStatus,
                            grade = editGrade,
                            targetSellPrice = editSellText.toDoubleOrNull() ?: dev.targetSellPrice,
                            minSellingPrice = if (!isSeller) (editMinPriceText.toDoubleOrNull() ?: dev.minSellingPrice) else dev.minSellingPrice,
                            repairCost = if (!isSeller) (editRepairText.toDoubleOrNull() ?: dev.repairCost) else dev.repairCost,
                            buyPrice = if (!isSeller && isPinUnlocked) (editBuyText.toDoubleOrNull() ?: dev.buyPrice) else dev.buyPrice,
                            readyToSell = editStatus == DeviceStatus.IN_STOCK && dev.diagnosticPassed
                        )
                        vm.updateDevice(updated)
                        activeDevice = null
                    }) { Text("Save") }
                }
            },
            dismissButton = { TextButton(onClick = { activeDevice = null }) { Text("Close") } }
        )
    }

    transferDevice?.let { dev ->
        val otherBranches = branches.filter { it.id != dev.branchId }
        var targetBranch by remember(dev.id) { mutableStateOf(otherBranches.firstOrNull()) }
        var xferNote by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { transferDevice = null },
            title = { Text("Inter-Branch Stock Transfer", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Device: ${dev.displayTitle()} (${dev.imei.takeLast(6)})", style = MaterialTheme.typography.bodySmall)
                    Text("From: ${vm.branchName(dev.branchId)}", style = MaterialTheme.typography.bodySmall)
                    if (otherBranches.isEmpty()) {
                        Text("Add another branch in My Shop & Branches to transfer stock.", color = MobiColors.RoseDanger)
                    } else {
                        DropdownField(
                            label = "Destination Branch",
                            selected = targetBranch?.name ?: "",
                            options = otherBranches.map { it.name },
                            onSelected = { name -> targetBranch = otherBranches.firstOrNull { it.name == name } }
                        )
                        OutlinedTextField(
                            value = xferNote,
                            onValueChange = { xferNote = it },
                            label = { Text("Transfer Notes") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = targetBranch != null,
                    onClick = {
                        targetBranch?.let { tb -> vm.transferDevice(dev, tb, xferNote) }
                        transferDevice = null
                    }
                ) { Text("Confirm Transfer") }
            },
            dismissButton = { TextButton(onClick = { transferDevice = null }) { Text("Cancel") } }
        )
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Inventory (${filtered.size})", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            FilterChip(
                selected = showMovements,
                onClick = { showMovements = !showMovements },
                label = { Text("Movements (${filteredMovements.size})") }
            )
        }
        Spacer(Modifier.height(6.dp))
        DateFilterBar(state = dateFilter, onStateChange = { dateFilter = it })
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("Search brand, model, IMEI, or customer...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(listOf("All") + DeviceStatus.ALL) { st ->
                FilterChip(selected = statusFilter == st, onClick = { statusFilter = st }, label = { Text(st) })
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(listOf("All") + DeviceGrade.ALL) { gr ->
                FilterChip(selected = gradeFilter == gr, onClick = { gradeFilter = gr }, label = { Text(gr) })
            }
        }
        Spacer(Modifier.height(8.dp))

        if (showMovements) {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(filteredMovements, key = { it.id }) { xfer ->
                    ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("${xfer.deviceTitle} (IMEI: ${xfer.imei.takeLast(6)})", fontWeight = FontWeight.Bold)
                            Text("${xfer.fromBranchName} -> ${xfer.toBranchName}", style = MaterialTheme.typography.bodySmall, color = MobiColors.IndigoPrimary)
                            Text("By ${xfer.transferredBy} • ${Formatters.dateTime(xfer.timestamp)}", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                        }
                    }
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(filtered, key = { it.id }) { dev ->
                    ElevatedCard(
                        onClick = { activeDevice = dev },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(dev.displayTitle(), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    StatusBadge(dev.status)
                                    GradeBadge(dev.grade)
                                }
                            }
                            Text("IMEI: ${dev.imei} • ${vm.branchName(dev.branchId)}", style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                if (!isSeller) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("Unit Cost: ", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                                        PinProtectedAmount(
                                            amount = dev.totalCost(),
                                            isUnlocked = isPinUnlocked,
                                            onRequestUnlock = { onRequestPin {} },
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                } else {
                                    Text("Min: ${Formatters.currency(dev.minSellingPrice)}", style = MaterialTheme.typography.labelSmall, color = MobiColors.AmberWarning)
                                }
                                Text(
                                    "Sell: ${Formatters.currency(dev.targetSellPrice)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MobiColors.IndigoPrimary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DealerGradingScreen(vm: MobiCartViewModel) {
    val devices by vm.devices.collectAsState()
    val dealerDevices = remember(devices) {
        devices.filter { it.sourceType == "Dealer" && it.status != DeviceStatus.SOLD }
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("Dealer Phone Grading (${dealerDevices.size})", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("Update A/B/C condition grades & refurbishment costs", style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
        Spacer(Modifier.height(10.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(dealerDevices, key = { it.id }) { dev ->
                var repairText by remember(dev.id) { mutableStateOf(dev.repairCost.toLong().toString()) }
                ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(Modifier.weight(1f)) {
                                Text(dev.displayTitle(), fontWeight = FontWeight.Bold)
                                Text("Dealer: ${dev.dealerName} • IMEI ${dev.imei.takeLast(6)}", style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
                            }
                            GradeBadge(dev.grade)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DeviceGrade.ALL.forEach { gr ->
                                FilterChip(
                                    selected = dev.grade == gr,
                                    onClick = { vm.updateDevice(dev.copy(grade = gr), "Updated grade to $gr") },
                                    label = { Text(gr) }
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = repairText,
                                onValueChange = { repairText = it.filter { c -> c.isDigit() } },
                                label = { Text("Refurb Cost (₹)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(onClick = {
                                val cost = repairText.toDoubleOrNull() ?: 0.0
                                vm.updateDevice(
                                    dev.copy(repairCost = cost, status = DeviceStatus.IN_STOCK, readyToSell = true, diagnosticPassed = true),
                                    "Graded & marked Ready to Sell"
                                )
                            }) { Text("Mark Ready") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StockAuditScreen(vm: MobiCartViewModel) {
    val devices by vm.devices.collectAsState()
    val audits by vm.stockAudits.collectAsState()
    val selectedBranchId by vm.selectedBranchId.collectAsState()

    val auditBranchId = if (selectedBranchId == "ALL") vm.activeWriteBranchId() else selectedBranchId
    val expectedDevices = remember(devices, auditBranchId) {
        devices.filter { it.branchId == auditBranchId && it.status != DeviceStatus.SOLD }
    }

    var scannedImeis by remember(auditBranchId) { mutableStateOf<Set<String>>(emptySet()) }
    var manualImei by remember { mutableStateOf("") }
    var showScanner by remember { mutableStateOf(false) }

    val expectedImeiSet = remember(expectedDevices) { expectedDevices.map { it.imei }.toSet() }
    val matched = scannedImeis.filter { it in expectedImeiSet }
    val missing = expectedDevices.filter { it.imei !in scannedImeis }
    val unrecorded = scannedImeis.filter { it !in expectedImeiSet }

    if (showScanner) {
        ImeiScannerDialog(
            title = "Rapid Stock Audit Scan",
            onImeiScanned = { imei ->
                scannedImeis = scannedImeis + imei
                showScanner = false
            },
            onDismiss = { showScanner = false }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Stock Audit — ${vm.branchName(auditBranchId)}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = manualImei,
                onValueChange = { manualImei = it.filter { c -> c.isDigit() }.take(15) },
                label = { Text("Enter / Scan Shelf IMEI") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f),
                trailingIcon = {
                    IconButton(enabled = manualImei.length >= 8, onClick = {
                        scannedImeis = scannedImeis + manualImei
                        manualImei = ""
                    }) { Icon(Icons.Default.Add, contentDescription = "Add") }
                }
            )
            FilledTonalButton(onClick = { showScanner = true }) {
                Icon(Icons.Default.QrCodeScanner, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Scan")
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KpiCard("Matched", "${matched.size}/${expectedDevices.size}", Icons.Default.CheckCircle, MobiColors.EmeraldSuccess, Modifier.weight(1f))
            KpiCard("Missing", "${missing.size}", Icons.Default.Warning, MobiColors.AmberWarning, Modifier.weight(1f))
            KpiCard("Unrecorded", "${unrecorded.size}", Icons.Default.Error, MobiColors.RoseDanger, Modifier.weight(1f))
        }

        if (missing.isNotEmpty()) {
            ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Missing from Shelf Scan (${missing.size})", fontWeight = FontWeight.Bold, color = MobiColors.AmberWarning)
                    missing.forEach { d ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("${d.displayTitle()} (${d.imei.takeLast(6)})", style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = { scannedImeis = scannedImeis + d.imei }) { Text("Mark Scanned") }
                        }
                    }
                }
            }
        }

        if (unrecorded.isNotEmpty()) {
            ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Unrecorded / Wrong Branch IMEIs", fontWeight = FontWeight.Bold, color = MobiColors.RoseDanger)
                    unrecorded.forEach { imei -> Text(imei, style = MaterialTheme.typography.bodySmall) }
                }
            }
        }

        Button(
            onClick = {
                vm.saveStockAudit(
                    branchId = auditBranchId,
                    matchedCount = matched.size,
                    missingImeis = missing.map { it.imei },
                    unrecordedImeis = unrecorded,
                    totalExpected = expectedDevices.size
                )
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Save, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Save Audit Report")
        }

        if (audits.isNotEmpty()) {
            Text("Recent Audits", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            audits.take(5).forEach { a ->
                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(a.branchName, fontWeight = FontWeight.SemiBold)
                            Text("By ${a.auditedBy} • ${Formatters.dateTime(a.timestamp)}", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                        }
                        Text("${a.matchedCount}/${a.totalExpected}", fontWeight = FontWeight.Bold, color = MobiColors.IndigoPrimary)
                    }
                }
            }
        }
    }
}
