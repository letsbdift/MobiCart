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
    val filtered = remember(activeStock, catalogMode, search, selectedGrade, readyFilter) {
        activeStock.filter { d ->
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

        val showSelectCol = canShareStock && catalogMode == "Catalog"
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

        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
            items(filtered, key = { it.id }) { dev ->
                ElevatedCard(
                    onClick = { detailDevice = dev },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (showSelectCol) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clickable {
                                            selectedShareIds = if (dev.id in selectedShareIds) {
                                                selectedShareIds - dev.id
                                            } else {
                                                selectedShareIds + dev.id
                                            }
                                        },
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    Checkbox(
                                        checked = dev.id in selectedShareIds,
                                        onCheckedChange = { checked ->
                                            selectedShareIds = if (checked) selectedShareIds + dev.id else selectedShareIds - dev.id
                                        }
                                    )
                                }
                            }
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
                        val tags = dev.inventoryTags.orEmpty()
                        if (tags.isNotEmpty()) {
                            Text(
                                "Tags: ${tags.joinToString(" • ")}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MobiColors.IndigoPrimary
                            )
                        }
                        val photoCount = (dev.devicePhotoUrls.orEmpty().size + dev.kycImageUrls.orEmpty().size)
                        if (photoCount > 0) {
                            Text(
                                "Purchase Date: ${Formatters.date(dev.purchasedAt)} • $photoCount photo(s)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MobiColors.TealAccent
                            )
                        }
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
                                if (catalogMode == "Floor" && !isSeller && isPinUnlocked) {
                                    Text("Unit Cost (incl. repair): ${Formatters.currency(dev.totalCost())}", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (showSelectCol && dev.readyStatusLabel() == "Ready") {
                                    FilledTonalButton(
                                        onClick = { sharePreviewDevice = dev },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier.heightIn(min = 40.dp)
                                    ) {
                                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Share", maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold)
                                    }
                                }
                                OutlinedButton(
                                    onClick = { detailDevice = dev },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.heightIn(min = 40.dp)
                                ) {
                                    Text("Details", maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold)
                                }
                                if (dev.status == DeviceStatus.IN_STOCK || dev.status == DeviceStatus.RESERVED) {
                                    Button(
                                        onClick = { onSellDevice(dev) },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                        modifier = Modifier.heightIn(min = 40.dp)
                                    ) {
                                        Text("Sell", maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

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

    val filtered = remember(devices, search, statusFilter, gradeFilter, branchFilterId, dateFilter) {
        devices.filter { d ->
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
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MobiColors.IndigoPrimary
                                )
                            }
                            if (dev.status == DeviceStatus.IN_REPAIR && !isSeller) {
                                FilledTonalButton(
                                    onClick = { repairDevice = dev },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 44.dp)
                                ) {
                                    Icon(Icons.Default.BuildCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Complete Repair → In Stock", fontWeight = FontWeight.Bold)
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
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Missing from Shelf Scan (${missing.size})", fontWeight = FontWeight.Bold, color = MobiColors.AmberWarning)
                    missing.forEach { d ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${d.displayTitle()} (${d.imei.takeLast(6)})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MobiColors.TextPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 10.dp)
                            )
                            OutlinedButton(
                                onClick = { scannedImeis = scannedImeis + d.imei },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.heightIn(min = 38.dp)
                            ) {
                                Text(
                                    "Mark Scanned",
                                    maxLines = 1,
                                    softWrap = false,
                                    fontWeight = FontWeight.Bold
                                )
                            }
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
