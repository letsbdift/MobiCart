package com.mobicart.ui.screens.stock

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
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
    onSellDevice: (PhoneDevice) -> Unit,
    onRequestPin: (() -> Unit) -> Unit = {}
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
    var catalogMode by remember { mutableStateOf("Catalog") } // "Catalog" = Ready to Sell & Share, "Floor" = Operational Shop Floor
    var readyFilter by remember { mutableStateOf("Ready") } // "Ready", "Not Ready", "All"
    var showShareDialog by remember { mutableStateOf(false) }
    var sharePreviewDevice by remember { mutableStateOf<PhoneDevice?>(null) }
    var selectedShareIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var previewPdf by remember { mutableStateOf<Pair<Uri, String>?>(null) }
    var detailDevice by remember { mutableStateOf<PhoneDevice?>(null) }

    val liveDetailDevice = detailDevice?.let { sel -> devices.firstOrNull { it.id == sel.id } ?: sel }
    liveDetailDevice?.let { dev ->
        PurchaseAndDeviceDetailDialog(
            device = dev,
            vm = vm,
            onRequestPin = onRequestPin,
            onDismiss = { detailDevice = null }
        )
    }

    sharePreviewDevice?.let { dev ->
        SingleCustomerSharePreviewDialog(
            device = dev,
            vm = vm,
            onPreviewPdf = { uri, title ->
                sharePreviewDevice = null
                previewPdf = uri to title
            },
            onDismiss = { sharePreviewDevice = null }
        )
    }

    previewPdf?.let { (uri, title) ->
        PdfPreviewDialog(pdfUri = uri, title = title, onDismiss = { previewPdf = null })
    }

    val selectedBranchId by vm.selectedBranchId.collectAsState()
    val localBranchId = if (selectedBranchId == "ALL") vm.activeWriteBranchId() else selectedBranchId
    val activeStock = remember(devices, catalogMode, localBranchId) {
        devices.filter { d ->
            d.status != DeviceStatus.SOLD &&
                (catalogMode == "Catalog" || d.branchId == localBranchId || branches.size <= 1)
        }
    }
    var sortColumn by remember { mutableStateOf<String?>("date") }
    var sortAsc by remember { mutableStateOf(false) }

    val filtered = remember(activeStock, catalogMode, search, selectedGrade, readyFilter, sortColumn, sortAsc) {
        val base = activeStock.filter { d ->
            val matchReady = if (catalogMode == "Catalog") {
                d.status == DeviceStatus.IN_STOCK && (d.readyToSell || d.diagnosticPassed)
            } else {
                when (readyFilter) {
                    "Ready" -> d.readyStatusLabel() == "Ready"
                    "Not Ready" -> d.readyStatusLabel() == "Not Ready"
                    else -> true
                }
            }
            val matchGrade = selectedGrade == "All" || d.grade == selectedGrade
            val matchSearch = search.isBlank() ||
                d.displayTitle().contains(search, ignoreCase = true) ||
                d.imei.contains(search)
            matchReady && matchGrade && matchSearch
        }
        val comparator = when (sortColumn) {
            "name" -> compareBy<PhoneDevice> { it.displayTitle().lowercase() }
            "brand" -> compareBy<PhoneDevice> { it.brand.lowercase() }
            "imei" -> compareBy<PhoneDevice> { it.imei }
            "sell" -> compareBy<PhoneDevice> { it.targetSellPrice }
            "status" -> compareBy<PhoneDevice> { it.readyStatusLabel() }
            else -> compareBy<PhoneDevice> { it.purchasedAt }
        }
        if (sortAsc) base.sortedWith(comparator) else base.sortedWith(comparator.reversed())
    }

    val bulkShareDevices = remember(filtered, selectedShareIds) {
        val picked = filtered.filter { it.id in selectedShareIds }
        picked.ifEmpty { filtered }
    }

    if (showShareDialog) {
        BulkDealerShareDialog(
            devices = bulkShareDevices,
            isFilteredSelection = selectedShareIds.isNotEmpty() && filtered.any { it.id in selectedShareIds },
            vm = vm,
            onPreviewPdf = { uri, title -> previewPdf = uri to title },
            onDismiss = { showShareDialog = false }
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
                Text(
                    if (catalogMode == "Catalog") "Ready to Sell & Share" else "Shop Floor Stock",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    if (catalogMode == "Catalog") "${filtered.size} cleared units • Buyer catalog (no cost data)"
                    else "${filtered.size} phones • ${vm.branchName(localBranchId)} floor",
                    style = MaterialTheme.typography.bodySmall,
                    color = MobiColors.TextMuted
                )
            }
            if (canShareStock && catalogMode == "Catalog") {
                FilledTonalButton(
                    onClick = { showShareDialog = true },
                    modifier = Modifier.heightIn(min = 42.dp)
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share Stock", maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold)
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFFE2E8F0))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf("Catalog" to "Ready Catalog", "Floor" to "Shop Floor").forEach { (key, label) ->
                val selected = catalogMode == key
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) Color.White else Color.Transparent)
                        .clickable { catalogMode = key }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                        color = if (selected) MobiColors.TextPrimary else MobiColors.TextMuted
                    )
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
            if (catalogMode == "Floor") {
                items(listOf("Ready", "Not Ready", "All")) { st ->
                    FilterChip(selected = readyFilter == st, onClick = { readyFilter = st }, label = { Text(st) })
                }
            }
            items(listOf("All") + DeviceGrade.ALL) { gr ->
                if (gr != "All") {
                    FilterChip(selected = selectedGrade == gr, onClick = { selectedGrade = if (selectedGrade == gr) "All" else gr }, label = { Text(gr) })
                }
            }
        }
        Spacer(Modifier.height(8.dp))

        val showCostCol = catalogMode == "Floor" && !isSeller && isPinUnlocked
        val showSelectCol = canShareStock && catalogMode == "Catalog"
        val stockColumns = remember(showCostCol, showSelectCol, canShareStock) {
            buildList {
                if (showSelectCol) add(DataTableColumn("select", "Pick", 58.dp, sortable = false))
                add(DataTableColumn("name", "Device Name", 170.dp))
                add(DataTableColumn("brand", "Brand", 95.dp))
                add(DataTableColumn("model", "Model", 125.dp, sortable = false))
                add(DataTableColumn("imei", "IMEI / Serial", 140.dp))
                add(DataTableColumn("specs", "RAM / Storage", 110.dp, sortable = false))
                add(DataTableColumn("grade", "Grade", 88.dp, sortable = false))
                if (showCostCol) add(DataTableColumn("cost", "Purchase+Repair", 125.dp, sortable = false, alignEnd = true))
                add(DataTableColumn("sell", "Sell Price", 110.dp, alignEnd = true))
                add(DataTableColumn("status", "Status", 105.dp))
                add(DataTableColumn("date", "Date", 105.dp))
                add(DataTableColumn("actions", "Actions", if (canShareStock) 236.dp else 168.dp, sortable = false))
            }
        }

        if (showSelectCol && filtered.isNotEmpty()) {
            val allFilteredSelected = filtered.all { it.id in selectedShareIds }
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = allFilteredSelected,
                        onClick = {
                            selectedShareIds = if (allFilteredSelected) emptySet()
                            else filtered.map { it.id }.toSet()
                        },
                        label = { Text(if (allFilteredSelected) "All Selected (${filtered.size})" else "Select All (${filtered.size})") }
                    )
                    if (selectedShareIds.isNotEmpty()) {
                        FilterChip(
                            selected = false,
                            onClick = { selectedShareIds = emptySet() },
                            label = { Text("Clear") }
                        )
                    }
                }
                if (selectedShareIds.isNotEmpty()) {
                    Text(
                        "${selectedShareIds.size} selected",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MobiColors.EmeraldSuccess
                    )
                }
            }
        }

        StandardDataTable(
            items = filtered,
            columns = stockColumns,
            sortColumnId = sortColumn,
            sortAscending = sortAsc,
            onSortClick = { colId ->
                if (sortColumn == colId) sortAsc = !sortAsc else {
                    sortColumn = colId
                    sortAsc = true
                }
            },
            onRowClick = { detailDevice = it },
            keySelector = { it.id },
            modifier = Modifier.weight(1f)
        ) { dev, col ->
            when (col.id) {
                "select" -> Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clickable {
                            selectedShareIds = if (dev.id in selectedShareIds) {
                                selectedShareIds - dev.id
                            } else {
                                selectedShareIds + dev.id
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Checkbox(
                        checked = dev.id in selectedShareIds,
                        onCheckedChange = { checked ->
                            selectedShareIds = if (checked) selectedShareIds + dev.id else selectedShareIds - dev.id
                        }
                    )
                }
                "name" -> TableCellText(dev.displayTitle(), bold = true)
                "brand" -> TableCellText(dev.brand)
                "model" -> TableCellText(dev.model)
                "imei" -> TableCellText(dev.imei, tabular = true)
                "specs" -> TableCellText("${dev.ram}/${dev.storage}")
                "grade" -> GradeBadge(dev.grade)
                "cost" -> TableCellText(Formatters.currency(dev.totalCost()), tabular = true)
                "sell" -> TableCellText(Formatters.currency(dev.targetSellPrice), bold = true, color = MobiColors.IndigoPrimary, tabular = true)
                "status" -> StatusBadge(dev.readyStatusLabel())
                "date" -> TableCellText(Formatters.date(dev.purchasedAt), tabular = true, color = MobiColors.TextMuted)
                "actions" -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = { detailDevice = dev },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.heightIn(min = 36.dp)
                    ) { Text("View", maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold) }
                    if (canShareStock && dev.readyStatusLabel() == "Ready") {
                        FilledTonalButton(
                            onClick = { sharePreviewDevice = dev },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.heightIn(min = 36.dp)
                        ) { Text("Share", maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold) }
                    }
                    if (dev.status == DeviceStatus.IN_STOCK || dev.status == DeviceStatus.RESERVED) {
                        Button(
                            onClick = { onSellDevice(dev) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.heightIn(min = 36.dp)
                        ) { Text("Sell", maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }

        // Sticky Share Selected action bar when >= 1 item is selected
        if (showSelectCol && selectedShareIds.isNotEmpty()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFF0F172A),
                shadowElevation = 4.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${bulkShareDevices.size} Unit(s) Ready for Dealer Share",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = { showShareDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                        modifier = Modifier.heightIn(min = 42.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Share Selected (${bulkShareDevices.size})", maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold)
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

    var search by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf("All") }
    var gradeFilter by remember { mutableStateOf("All") }
    var branchFilterId by remember { mutableStateOf("ALL") }
    var dateFilter by remember { mutableStateOf(DateFilterState(DateRangePreset.ALL)) }
    var showMovements by remember { mutableStateOf(false) }
    var showImeiTransfer by remember { mutableStateOf(false) }
    var activeDevice by remember { mutableStateOf<PhoneDevice?>(null) }
    var repairDevice by remember { mutableStateOf<PhoneDevice?>(null) }
    var transferDevice by remember { mutableStateOf<PhoneDevice?>(null) }

    var sortCol by remember { mutableStateOf<String?>("date") }
    var sortAsc by remember { mutableStateOf(false) }

    val filtered = remember(devices, search, statusFilter, gradeFilter, branchFilterId, dateFilter, sortCol, sortAsc) {
        val base = devices.filter { d ->
            val mb = branchFilterId == "ALL" || d.branchId == branchFilterId
            val ms = statusFilter == "All" || d.status == statusFilter
            val mg = gradeFilter == "All" || d.grade == gradeFilter
            val relevantDate = if (d.status == DeviceStatus.SOLD && d.soldAt > 0L) d.soldAt else d.purchasedAt
            val md = dateFilter.matches(relevantDate)
            val mq = search.isBlank() ||
                d.displayTitle().contains(search, ignoreCase = true) ||
                d.imei.contains(search) ||
                d.customerName.contains(search, ignoreCase = true)
            mb && ms && mg && md && mq
        }
        val cmp = when (sortCol) {
            "name" -> compareBy<PhoneDevice> { it.displayTitle().lowercase() }
            "brand" -> compareBy<PhoneDevice> { it.brand.lowercase() }
            "imei" -> compareBy<PhoneDevice> { it.imei }
            "buy" -> compareBy<PhoneDevice> { it.buyPrice }
            "sell" -> compareBy<PhoneDevice> { it.targetSellPrice }
            "status" -> compareBy<PhoneDevice> { it.status }
            else -> compareBy<PhoneDevice> { if (it.status == DeviceStatus.SOLD && it.soldAt > 0L) it.soldAt else it.purchasedAt }
        }
        if (sortAsc) base.sortedWith(cmp) else base.sortedWith(cmp.reversed())
    }
    val filteredMovements = remember(stockTransfers, dateFilter) {
        stockTransfers.filter { dateFilter.matches(it.timestamp) }
    }

    val liveActiveDevice = activeDevice?.let { sel -> devices.firstOrNull { it.id == sel.id } ?: sel }
    liveActiveDevice?.let { dev ->
        PurchaseAndDeviceDetailDialog(
            device = dev,
            vm = vm,
            onRequestPin = onRequestPin,
            onRequestTransfer = { d -> transferDevice = d },
            onDismiss = { activeDevice = null }
        )
    }
    repairDevice?.let { dev ->
        CompleteRepairDialog(
            device = dev,
            showFinancials = !isSeller,
            onConfirm = { addedCost, readyForSale, repNotes ->
                vm.completeDeviceRepair(dev, addedCost, readyForSale, repNotes) {
                    repairDevice = null
                }
            },
            onDismiss = { repairDevice = null }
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

    if (showImeiTransfer) {
        val transferable = remember(devices) { devices.filter { it.status != DeviceStatus.SOLD } }
        var imeiQuery by remember { mutableStateOf("") }
        var pickedDev by remember(transferable) { mutableStateOf(transferable.firstOrNull()) }
        val resolvedDev = remember(imeiQuery, pickedDev, transferable) {
            if (imeiQuery.isNotBlank()) transferable.firstOrNull { it.imei.contains(imeiQuery, ignoreCase = true) }
            else pickedDev
        }
        val destOptions = branches.filter { it.id != resolvedDev?.branchId }
        var destBranch by remember(resolvedDev?.id) { mutableStateOf(destOptions.firstOrNull()) }
        var xferNote by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showImeiTransfer = false },
            title = { Text("Transfer by IMEI", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = imeiQuery,
                        onValueChange = { imeiQuery = it.filter { c -> c.isDigit() }.take(15) },
                        label = { Text("Enter IMEI (or pick below)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (imeiQuery.isBlank() && transferable.isNotEmpty()) {
                        DropdownField(
                            label = "Select Active IMEI",
                            selected = pickedDev?.let { "${it.displayTitle()} (${it.imei.takeLast(6)})" } ?: "",
                            options = transferable.map { "${it.displayTitle()} (${it.imei.takeLast(6)})" },
                            onSelected = { label ->
                                pickedDev = transferable.firstOrNull { "${it.displayTitle()} (${it.imei.takeLast(6)})" == label }
                            }
                        )
                    }
                    if (resolvedDev != null) {
                        Text(
                            "${resolvedDev.displayTitle()} • Current: ${vm.branchName(resolvedDev.branchId)}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MobiColors.IndigoPrimary
                        )
                        if (destOptions.isEmpty()) {
                            Text("Add another branch in My Shop to transfer.", color = MobiColors.RoseDanger, style = MaterialTheme.typography.bodySmall)
                        } else {
                            DropdownField(
                                label = "New Assigned Branch",
                                selected = destBranch?.name ?: "",
                                options = destOptions.map { it.name },
                                onSelected = { name -> destBranch = destOptions.firstOrNull { it.name == name } }
                            )
                            OutlinedTextField(
                                value = xferNote,
                                onValueChange = { xferNote = it },
                                label = { Text("Transfer Note") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    } else {
                        Text("No matching active device found for IMEI.", color = MobiColors.RoseDanger, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = resolvedDev != null && destBranch != null,
                    onClick = {
                        if (resolvedDev != null && destBranch != null) {
                            vm.transferDevice(resolvedDev, destBranch!!, xferNote)
                            showImeiTransfer = false
                        }
                    }
                ) { Text("Transfer Branch") }
            },
            dismissButton = { TextButton(onClick = { showImeiTransfer = false }) { Text("Cancel") } }
        )
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Inventory Management (${filtered.size})", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Master Ledger • Lifecycle, costs & branch transfers", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!isSeller && branches.size > 1) {
                    FilledTonalButton(
                        onClick = { showImeiTransfer = true },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.heightIn(min = 38.dp)
                    ) {
                        Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Transfer", maxLines = 1, softWrap = false)
                    }
                }
                FilterChip(
                    selected = showMovements,
                    onClick = { showMovements = !showMovements },
                    label = { Text("Moves (${filteredMovements.size})", maxLines = 1, softWrap = false) }
                )
            }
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
        if (branches.size > 1) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                    FilterChip(selected = branchFilterId == "ALL", onClick = { branchFilterId = "ALL" }, label = { Text("All Branches") })
                }
                items(branches, key = { it.id }) { br ->
                    FilterChip(selected = branchFilterId == br.id, onClick = { branchFilterId = br.id }, label = { Text(br.name) })
                }
            }
        }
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
            val invCols = remember(isSeller) {
                buildList {
                    add(DataTableColumn("name", "Device Name", 170.dp))
                    add(DataTableColumn("brand", "Brand", 95.dp))
                    add(DataTableColumn("model", "Model", 125.dp, sortable = false))
                    add(DataTableColumn("imei", "IMEI / Serial", 140.dp))
                    add(DataTableColumn("branch", "Branch", 115.dp, sortable = false))
                    add(DataTableColumn("grade", "Grade", 88.dp, sortable = false))
                    if (!isSeller) add(DataTableColumn("buy", "Purchase Price", 120.dp, alignEnd = true))
                    add(DataTableColumn("sell", "Selling Price", 115.dp, alignEnd = true))
                    add(DataTableColumn("status", "Status", 105.dp))
                    add(DataTableColumn("date", "Date", 105.dp))
                    add(DataTableColumn("actions", "Actions", 230.dp, sortable = false))
                }
            }
            StandardDataTable(
                items = filtered,
                columns = invCols,
                sortColumnId = sortCol,
                sortAscending = sortAsc,
                onSortClick = { colId ->
                    if (sortCol == colId) sortAsc = !sortAsc else {
                        sortCol = colId
                        sortAsc = true
                    }
                },
                onRowClick = { activeDevice = it },
                keySelector = { it.id },
                modifier = Modifier.weight(1f)
            ) { dev, col ->
                when (col.id) {
                    "name" -> TableCellText(dev.displayTitle(), bold = true)
                    "brand" -> TableCellText(dev.brand)
                    "model" -> TableCellText(dev.model)
                    "imei" -> TableCellText(dev.imei, tabular = true)
                    "branch" -> TableCellText(vm.branchName(dev.branchId), color = MobiColors.TextMuted)
                    "grade" -> GradeBadge(dev.grade)
                    "buy" -> PinProtectedAmount(
                        amount = dev.totalCost(),
                        isUnlocked = isPinUnlocked,
                        onRequestUnlock = { onRequestPin {} },
                        style = MaterialTheme.typography.bodySmall
                    )
                    "sell" -> TableCellText(Formatters.currency(dev.targetSellPrice), bold = true, color = MobiColors.IndigoPrimary, tabular = true)
                    "status" -> StatusBadge(dev.status)
                    "date" -> TableCellText(
                        Formatters.date(if (dev.status == DeviceStatus.SOLD && dev.soldAt > 0L) dev.soldAt else dev.purchasedAt),
                        tabular = true,
                        color = MobiColors.TextMuted
                    )
                    "actions" -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(
                            onClick = { activeDevice = dev },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.heightIn(min = 36.dp)
                        ) { Text("View", maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold) }
                        if (dev.status == DeviceStatus.IN_REPAIR && !isSeller) {
                            FilledTonalButton(
                                onClick = { repairDevice = dev },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.heightIn(min = 36.dp)
                            ) { Text("Repair Done", maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold) }
                        }
                        if (!isSeller && dev.status != DeviceStatus.SOLD && branches.size > 1) {
                            TextButton(
                                onClick = { transferDevice = dev },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier.heightIn(min = 36.dp)
                            ) { Text("Transfer", maxLines = 1, softWrap = false) }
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
    var editTarget by remember { mutableStateOf<PhoneDevice?>(null) }
    var sortCol by remember { mutableStateOf<String?>("name") }
    var sortAsc by remember { mutableStateOf(true) }

    val sortedDealer = remember(dealerDevices, sortCol, sortAsc) {
        val cmp = when (sortCol) {
            "imei" -> compareBy<PhoneDevice> { it.imei }
            "grade" -> compareBy<PhoneDevice> { it.grade }
            "repair" -> compareBy<PhoneDevice> { it.repairCost }
            else -> compareBy<PhoneDevice> { it.displayTitle().lowercase() }
        }
        if (sortAsc) dealerDevices.sortedWith(cmp) else dealerDevices.sortedWith(cmp.reversed())
    }

    editTarget?.let { dev ->
        var selGrade by remember(dev.id) { mutableStateOf(dev.grade) }
        var repairText by remember(dev.id) { mutableStateOf(dev.repairCost.toLong().toString()) }
        AlertDialog(
            onDismissRequest = { editTarget = null },
            title = { Text("Grade & Refurbishment", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${dev.displayTitle()} • IMEI ${dev.imei}", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DeviceGrade.ALL.forEach { gr ->
                            FilterChip(selected = selGrade == gr, onClick = { selGrade = gr }, label = { Text(gr) })
                        }
                    }
                    OutlinedTextField(
                        value = repairText,
                        onValueChange = { repairText = it.filter { c -> c.isDigit() } },
                        label = { Text("Refurb Cost (₹)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val cost = repairText.toDoubleOrNull() ?: 0.0
                    vm.updateDevice(
                        dev.copy(grade = selGrade, repairCost = cost, status = DeviceStatus.IN_STOCK, readyToSell = true, diagnosticPassed = true),
                        "Graded $selGrade & marked Ready to Sell"
                    )
                    editTarget = null
                }) { Text("Save & Mark Ready") }
            },
            dismissButton = { TextButton(onClick = { editTarget = null }) { Text("Cancel") } }
        )
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("Dealer Phone Grading (${dealerDevices.size})", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("Update A/B/C condition grades & refurbishment costs", style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
        Spacer(Modifier.height(10.dp))

        val cols = remember {
            listOf(
                DataTableColumn("name", "Device Name", 170.dp),
                DataTableColumn("imei", "IMEI / Serial", 135.dp),
                DataTableColumn("dealer", "Dealer", 130.dp, sortable = false),
                DataTableColumn("grade", "Grade", 88.dp),
                DataTableColumn("repair", "Refurb Cost", 110.dp, alignEnd = true),
                DataTableColumn("status", "Status", 105.dp, sortable = false),
                DataTableColumn("actions", "Actions", 130.dp, sortable = false)
            )
        }
        StandardDataTable(
            items = sortedDealer,
            columns = cols,
            sortColumnId = sortCol,
            sortAscending = sortAsc,
            onSortClick = { col -> if (sortCol == col) sortAsc = !sortAsc else { sortCol = col; sortAsc = true } },
            onRowClick = { editTarget = it },
            keySelector = { it.id },
            modifier = Modifier.weight(1f)
        ) { dev, col ->
            when (col.id) {
                "name" -> TableCellText(dev.displayTitle(), bold = true)
                "imei" -> TableCellText(dev.imei, tabular = true)
                "dealer" -> TableCellText(dev.dealerName.ifBlank { "-" })
                "grade" -> GradeBadge(dev.grade)
                "repair" -> TableCellText(Formatters.currency(dev.repairCost), tabular = true)
                "status" -> StatusBadge(dev.readyStatusLabel())
                "actions" -> FilledTonalButton(
                    onClick = { editTarget = dev },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.heightIn(min = 36.dp)
                ) { Text("Grade / Ready", maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold) }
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
            Text("Missing from Shelf Scan (${missing.size})", fontWeight = FontWeight.Bold, color = MobiColors.AmberWarning)
            val missingCols = remember {
                listOf(
                    DataTableColumn("name", "Device Name", 180.dp, sortable = false),
                    DataTableColumn("imei", "IMEI", 130.dp, sortable = false),
                    DataTableColumn("status", "Status", 95.dp, sortable = false),
                    DataTableColumn("actions", "Action", 136.dp, sortable = false)
                )
            }
            StandardDataTable(
                items = missing,
                columns = missingCols,
                keySelector = { it.id },
                modifier = Modifier.heightIn(max = 360.dp)
            ) { d, col ->
                when (col.id) {
                    "name" -> TableCellText("${d.displayTitle()} (${d.imei.takeLast(6)})", bold = true)
                    "imei" -> TableCellText(d.imei, tabular = true)
                    "status" -> StatusBadge(d.status)
                    "actions" -> OutlinedButton(
                        onClick = { scannedImeis = scannedImeis + d.imei },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.heightIn(min = 38.dp)
                    ) {
                        Text("Mark Scanned", maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold)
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
