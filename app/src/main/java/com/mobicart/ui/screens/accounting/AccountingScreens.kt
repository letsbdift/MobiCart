package com.mobicart.ui.screens.accounting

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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.mobicart.data.model.*
import com.mobicart.ui.components.DataTableColumn
import com.mobicart.ui.components.DateFilterBar
import com.mobicart.ui.components.DateFilterState
import com.mobicart.ui.components.DateRangePreset
import com.mobicart.ui.components.DropdownField
import com.mobicart.ui.components.FullScreenPhotoDialog
import com.mobicart.ui.components.PhotoGalleryStrip
import com.mobicart.ui.components.ReusableDateField
import com.mobicart.ui.components.ReusableDateTimeField
import com.mobicart.ui.components.StandardDataTable
import com.mobicart.ui.components.StatusBadge
import com.mobicart.ui.components.TableCellText
import com.mobicart.ui.theme.MobiColors
import com.mobicart.ui.viewmodel.MobiCartViewModel
import com.mobicart.util.Formatters

@Composable
fun DealersLedgerScreen(
    vm: MobiCartViewModel,
    onRequestPin: (() -> Unit) -> Unit
) {
    val dealers by vm.dealers.collectAsState()
    val ledgerEntries by vm.ledgerEntries.collectAsState()

    var showAddDealer by remember { mutableStateOf(false) }
    var paymentDealer by remember { mutableStateOf<Dealer?>(null) }
    var selectedDealerFilter by remember { mutableStateOf<Dealer?>(null) }

    if (showAddDealer) {
        var shopName by remember { mutableStateOf("") }
        var contact by remember { mutableStateOf("") }
        var phone by remember { mutableStateOf("") }
        var gstin by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showAddDealer = false },
            title = { Text("Add B2B Dealer", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = shopName, onValueChange = { shopName = it }, label = { Text("Shop / Firm Name *") }, singleLine = true)
                    OutlinedTextField(value = contact, onValueChange = { contact = it }, label = { Text("Contact Person") }, singleLine = true)
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone *") }, singleLine = true)
                    OutlinedTextField(value = gstin, onValueChange = { gstin = it }, label = { Text("GSTIN (Optional)") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (shopName.isBlank() || phone.isBlank()) {
                        vm.showMessage("Enter dealer shop name and phone.")
                        return@Button
                    }
                    vm.saveDealer(Dealer(shopName = shopName, contactPerson = contact, phone = phone, gstin = gstin)) {
                        showAddDealer = false
                    }
                }) { Text("Save Dealer") }
            },
            dismissButton = { TextButton(onClick = { showAddDealer = false }) { Text("Cancel") } }
        )
    }

    paymentDealer?.let { d ->
        var amtText by remember { mutableStateOf(d.currentBalance.toLong().toString()) }
        var mode by remember { mutableStateOf(PaymentMode.BANK) }
        var note by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { paymentDealer = null },
            title = { Text("Record Dealer Payment", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Dealer: ${d.shopName}", fontWeight = FontWeight.SemiBold)
                    Text("Outstanding Balance: ${Formatters.currency(d.currentBalance)}", color = MobiColors.RoseDanger)
                    OutlinedTextField(
                        value = amtText,
                        onValueChange = { amtText = it.filter { c -> c.isDigit() || c == '.' } },
                        label = { Text("Payment Amount (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                    DropdownField("Mode", mode, PaymentMode.ALL, { mode = it })
                    OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Reference / UTR Note") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val amt = amtText.toDoubleOrNull() ?: 0.0
                    if (amt > 0) {
                        onRequestPin {
                            vm.recordDealerPayment(d, amt, mode, note)
                            paymentDealer = null
                        }
                    }
                }) { Text("Confirm Payment") }
            },
            dismissButton = { TextButton(onClick = { paymentDealer = null }) { Text("Cancel") } }
        )
    }

    val dealerLedger = remember(ledgerEntries, selectedDealerFilter) {
        val base = ledgerEntries.filter { it.partyType == "Dealer" }
        selectedDealerFilter?.let { d -> base.filter { it.partyId == d.id } } ?: base
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Dealers & Ledger", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            FilledTonalButton(onClick = {
                onRequestPin { showAddDealer = true }
            }) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add Dealer")
            }
        }
        Spacer(Modifier.height(10.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(dealers, key = { it.id }) { dealer ->
                ElevatedCard(
                    onClick = { selectedDealerFilter = if (selectedDealerFilter?.id == dealer.id) null else dealer },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(dealer.shopName, fontWeight = FontWeight.Bold)
                                Text("${dealer.contactPerson} • ${dealer.phone}", style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("Payable", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                                Text(
                                    Formatters.currency(dealer.currentBalance),
                                    fontWeight = FontWeight.Bold,
                                    color = if (dealer.currentBalance > 0) MobiColors.RoseDanger else MobiColors.EmeraldSuccess
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Bought: ${Formatters.currency(dealer.totalPurchased)} | Paid: ${Formatters.currency(dealer.totalPaid)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MobiColors.TextMuted
                            )
                            Row {
                                if (!dealer.isVerifiedDealer) {
                                    TextButton(onClick = { onRequestPin { vm.verifyDealer(dealer) } }) {
                                        Text("Verify B2B")
                                    }
                                } else {
                                    Text(
                                        "Verified ✓",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MobiColors.EmeraldSuccess,
                                        modifier = Modifier.padding(end = 8.dp, top = 12.dp)
                                    )
                                }
                                TextButton(onClick = { paymentDealer = dealer }) { Text("Record Pay") }
                            }
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(6.dp))
                Text(
                    selectedDealerFilter?.let { "Ledger: ${it.shopName}" } ?: "Recent Dealer Ledger Entries",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }

            items(dealerLedger, key = { it.id }) { entry ->
                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(entry.partyName, fontWeight = FontWeight.SemiBold)
                            Text(entry.description, style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
                            Text("${entry.paymentMode} • ${Formatters.dateTime(entry.timestamp)}", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            val isDebit = entry.entryType == "Debit"
                            Text(
                                (if (isDebit) "- " else "+ ") + Formatters.currency(entry.amount),
                                fontWeight = FontWeight.Bold,
                                color = if (isDebit) MobiColors.EmeraldSuccess else MobiColors.AmberWarning
                            )
                            Text(entry.entryType, style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DuesManagementScreen(
    vm: MobiCartViewModel,
    onRequestPin: (() -> Unit) -> Unit
) {
    val ledgerEntries by vm.ledgerEntries.collectAsState()
    val activeRole by vm.activeRole.collectAsState()
    val canPartialPay = activeRole.hasModulePermission(AppModuleKey.PARTIAL_DUE_PAYMENTS, PermissionAction.CREATE)
    val canApproveDue = activeRole.hasModulePermission(AppModuleKey.DUES_MANAGEMENT, PermissionAction.APPROVE)
    val canEditDue = activeRole.hasModulePermission(AppModuleKey.DUES_MANAGEMENT, PermissionAction.EDIT)
    val canCreateReminder = activeRole.calendarPermissions.allows(CalendarPermissionAction.CREATE_REMINDER)
    val canSeeDues = activeRole.allowsFinancial(FinancialFieldPermission.OUTSTANDING_DUES)

    var tabIndex by remember { mutableStateOf(0) } // 0 = Customer Receivables, 1 = Dealer Payables
    var dateFilter by remember { mutableStateOf(DateFilterState(DateRangePreset.ALL)) }
    var partialPayTarget by remember { mutableStateOf<LedgerEntry?>(null) }
    var editDueTarget by remember { mutableStateOf<LedgerEntry?>(null) }

    partialPayTarget?.let { entry ->
        var paidText by remember(entry.id) { mutableStateOf((entry.amount / 2.0).toLong().coerceAtLeast(1L).coerceAtMost(entry.amount.toLong().coerceAtLeast(1L)).toString()) }
        var paymentDate by remember(entry.id) { mutableStateOf(System.currentTimeMillis()) }
        var mode by remember(entry.id) { mutableStateOf(PaymentMode.UPI) }
        var nextDueDate by remember(entry.id) { mutableStateOf(System.currentTimeMillis() + 7L * 86_400_000L) }
        var reminderAt by remember(entry.id) { mutableStateOf<Long?>(System.currentTimeMillis() + 7L * 86_400_000L) }
        val enteredAmt = paidText.toDoubleOrNull()
        val isAmtValid = enteredAmt != null && enteredAmt > 0.0 && enteredAmt <= entry.amount + 0.01
        val previewRemaining = (entry.amount - (enteredAmt ?: 0.0)).coerceAtLeast(0.0).let { if (it < 0.01) 0.0 else it }

        AlertDialog(
            onDismissRequest = { partialPayTarget = null },
            title = { Text("Record Partial Due Payment", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("${entry.partyName} • Outstanding: ${Formatters.currency(entry.amount)}", fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(
                        value = paidText,
                        onValueChange = { paidText = it.filter { c -> c.isDigit() || c == '.' } },
                        label = { Text("Payment Amount (₹) *") },
                        isError = paidText.isNotBlank() && !isAmtValid,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (paidText.isNotBlank() && !isAmtValid) {
                        Text(
                            "Enter an amount between ₹1 and ${Formatters.currency(entry.amount)}",
                            color = MobiColors.RoseDanger,
                            style = MaterialTheme.typography.labelSmall
                        )
                    } else {
                        Text(
                            if (previewRemaining <= 0.0) "Status after save: Fully Settled"
                            else "Remaining Balance: ${Formatters.currency(previewRemaining)}",
                            color = if (previewRemaining <= 0.0) MobiColors.EmeraldSuccess else MobiColors.IndigoPrimary,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    DropdownField("Payment Mode", mode, listOf(PaymentMode.CASH, PaymentMode.UPI, PaymentMode.BANK), { mode = it })
                    ReusableDateField("Payment Date", paymentDate, true, { paymentDate = it }, modifier = Modifier.fillMaxWidth())
                    if (previewRemaining > 0.0) {
                        ReusableDateField("Next Due Date (if balance left)", nextDueDate, true, { nextDueDate = it }, modifier = Modifier.fillMaxWidth())
                        if (canCreateReminder) {
                            ReusableDateTimeField("Collection Reminder (Opt)", reminderAt, onDateTimeSelected = { reminderAt = it }, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = isAmtValid,
                    onClick = {
                        val amt = enteredAmt ?: return@Button
                        if (amt <= 0.0 || amt > entry.amount + 0.01) {
                            vm.showMessage("Enter a valid payment up to ${Formatters.currency(entry.amount)}")
                            return@Button
                        }
                        val nextRem = if (previewRemaining > 0.0) reminderAt else null
                        vm.recordPartialDuePayment(entry, amt.coerceAtMost(entry.amount), paymentDate, mode, nextDueDate, nextRem)
                        partialPayTarget = null
                    }
                ) { Text("Save Payment") }
            },
            dismissButton = { TextButton(onClick = { partialPayTarget = null }) { Text("Cancel") } }
        )
    }

    editDueTarget?.let { entry ->
        var updatedDueDate by remember(entry.id) {
            mutableStateOf(if (entry.dueDate > 0L) entry.dueDate else System.currentTimeMillis() + 7L * 86_400_000L)
        }
        var reminderAt by remember(entry.id) { mutableStateOf<Long?>(updatedDueDate) }
        AlertDialog(
            onDismissRequest = { editDueTarget = null },
            title = { Text("Update Due Date & Reminder", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(entry.partyName, fontWeight = FontWeight.SemiBold)
                    ReusableDateField("Due Date", updatedDueDate, true, { updatedDueDate = it })
                    if (canCreateReminder) {
                        ReusableDateTimeField("Collection Reminder (Opt)", reminderAt, onDateTimeSelected = { reminderAt = it })
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.updateDueDate(entry, updatedDueDate)
                    reminderAt?.let { remTime ->
                        vm.saveFollowUp(
                            FollowUpReminder(
                                branchId = entry.branchId,
                                module = "Dues Management",
                                title = "Due Reminder: ${entry.partyName} (${Formatters.currency(entry.amount)})",
                                partyName = entry.partyName,
                                partyPhone = entry.partyPhone,
                                imei = entry.imei,
                                referenceId = entry.id,
                                scheduledAt = remTime,
                                notes = entry.description
                            )
                        )
                    }
                    editDueTarget = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editDueTarget = null }) { Text("Cancel") } }
        )
    }

    val receivables = remember(ledgerEntries, dateFilter) {
        ledgerEntries.filter { !it.settled && it.partyType == "Customer" && dateFilter.matches(if (it.dueDate > 0) it.dueDate else it.timestamp) }
    }
    val payables = remember(ledgerEntries, dateFilter) {
        ledgerEntries.filter { !it.settled && it.partyType != "Customer" && it.entryType == "Credit" && dateFilter.matches(if (it.dueDate > 0) it.dueDate else it.timestamp) }
    }
    val totalReceivable = remember(receivables) { receivables.sumOf { it.amount } }
    val totalPayable = remember(payables) { payables.sumOf { it.amount } }
    val list = if (tabIndex == 0) receivables else payables
    val now = System.currentTimeMillis()

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("Dues & Partial Payments", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ElevatedCard(modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text("Owed to You", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                    Text(
                        if (canSeeDues) Formatters.currency(totalReceivable) else "Restricted",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MobiColors.EmeraldSuccess
                    )
                }
            }
            ElevatedCard(modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text("You Owe (Suppliers)", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                    Text(
                        if (canSeeDues) Formatters.currency(totalPayable) else "Restricted",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (totalPayable > 0.0) MobiColors.RoseDanger else MobiColors.TextPrimary
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        DateFilterBar(state = dateFilter, onStateChange = { dateFilter = it })
        Spacer(Modifier.height(8.dp))

        TabRow(selectedTabIndex = tabIndex) {
            Tab(selected = tabIndex == 0, onClick = { tabIndex = 0 }, text = { Text("Receivables (${receivables.size})") })
            Tab(selected = tabIndex == 1, onClick = { tabIndex = 1 }, text = { Text("Payables (${payables.size})") })
        }
        Spacer(Modifier.height(10.dp))

        if (!canSeeDues) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text("Restricted: Your role does not have permission to view outstanding dues.", modifier = Modifier.padding(16.dp), color = MobiColors.RoseDanger)
            }
        } else if (list.isEmpty()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text("No pending dues in this category!", modifier = Modifier.padding(16.dp))
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(list, key = { it.id }) { entry ->
                    val overdue = entry.dueDate > 0L && entry.dueDate < now
                    ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(entry.partyName, fontWeight = FontWeight.Bold)
                                    Text(entry.description, style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
                                    Text(
                                        "Due: ${Formatters.date(entry.dueDate)}" +
                                            (if (overdue) " (OVERDUE)" else "") +
                                            (if (entry.paidTowardDue > 0) " • Paid so far: ${Formatters.currency(entry.paidTowardDue)}" else ""),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (overdue) MobiColors.RoseDanger else MobiColors.TextMuted,
                                        fontWeight = if (overdue) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                                Text(Formatters.currency(entry.amount), fontWeight = FontWeight.Bold, color = MobiColors.IndigoPrimary)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (canPartialPay) {
                                    FilledTonalButton(onClick = { partialPayTarget = entry }) { Text("Partial Pay") }
                                }
                                if (canEditDue) {
                                    OutlinedButton(onClick = { editDueTarget = entry }) { Text("Due Date") }
                                }
                                if (canApproveDue) {
                                    TextButton(onClick = { onRequestPin { vm.settleDue(entry) } }) { Text("Settle Full") }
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
fun PendingItemsScreen(vm: MobiCartViewModel) {
    val pendingItems by vm.pendingItems.collectAsState()
    var filterCat by remember { mutableStateOf("All") }
    var showAddDialog by remember { mutableStateOf(false) }

    if (showAddDialog) {
        var deviceTitle by remember { mutableStateOf("") }
        var imei by remember { mutableStateOf("") }
        var category by remember { mutableStateOf(PendingCategory.REPAIR_PARTS) }
        var desc by remember { mutableStateOf("") }
        var estCost by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Add Pending Item", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DropdownField("Category", category, PendingCategory.ALL, { category = it })
                    OutlinedTextField(value = deviceTitle, onValueChange = { deviceTitle = it }, label = { Text("Device Model *") }, singleLine = true)
                    OutlinedTextField(value = imei, onValueChange = { imei = it }, label = { Text("IMEI") }, singleLine = true)
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Pending Reason *") })
                    OutlinedTextField(
                        value = estCost,
                        onValueChange = { estCost = it.filter { c -> c.isDigit() } },
                        label = { Text("Estimated Cost (₹)") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (deviceTitle.isBlank() || desc.isBlank()) return@Button
                    vm.addPendingItem(
                        PendingItem(
                            deviceTitle = deviceTitle,
                            imei = imei,
                            category = category,
                            description = desc,
                            estimatedCost = estCost.toDoubleOrNull() ?: 0.0
                        )
                    )
                    showAddDialog = false
                }) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("Cancel") } }
        )
    }

    val filtered = remember(pendingItems, filterCat) {
        pendingItems.filter { !it.resolved && (filterCat == "All" || it.category == filterCat) }
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Pending Items (${filtered.size})", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            FilledTonalButton(onClick = { showAddDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add")
            }
        }
        Spacer(Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(listOf("All") + PendingCategory.ALL) { cat ->
                FilterChip(selected = filterCat == cat, onClick = { filterCat = cat }, label = { Text(cat) })
            }
        }
        Spacer(Modifier.height(8.dp))

        val pendingCols = remember {
            listOf(
                DataTableColumn("cat", "Category", 120.dp, sortable = false),
                DataTableColumn("device", "Device Name", 160.dp, sortable = false),
                DataTableColumn("imei", "IMEI", 130.dp, sortable = false),
                DataTableColumn("desc", "Issue / Missing Item", 190.dp, sortable = false),
                DataTableColumn("cost", "Est. Cost", 100.dp, sortable = false, alignEnd = true),
                DataTableColumn("actions", "Action", 115.dp, sortable = false)
            )
        }
        StandardDataTable(
            items = filtered,
            columns = pendingCols,
            keySelector = { it.id },
            modifier = Modifier.weight(1f)
        ) { item, col ->
            when (col.id) {
                "cat" -> TableCellText(item.category, bold = true, color = MobiColors.AmberWarning)
                "device" -> TableCellText(item.deviceTitle, bold = true)
                "imei" -> TableCellText(item.imei.ifBlank { "-" }, tabular = true)
                "desc" -> TableCellText(item.description, maxLines = 2)
                "cost" -> TableCellText(if (item.estimatedCost > 0) Formatters.currency(item.estimatedCost) else "-", tabular = true)
                "actions" -> FilledTonalButton(
                    onClick = { vm.resolvePendingItem(item) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.heightIn(min = 36.dp)
                ) { Text("Resolve", maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
fun KycManagementScreen(vm: MobiCartViewModel) {
    val devices by vm.devices.collectAsState()
    val activeRole by vm.activeRole.collectAsState()
    val canCreateReminder = activeRole.calendarPermissions.allows(CalendarPermissionAction.CREATE_REMINDER)
    val canEditKyc = activeRole.hasModulePermission(AppModuleKey.KYC_REGISTER, PermissionAction.EDIT)
    var search by remember { mutableStateOf("") }
    var dateFilter by remember { mutableStateOf(DateFilterState(DateRangePreset.ALL)) }
    var scheduleKycDevice by remember { mutableStateOf<PhoneDevice?>(null) }
    var zoomedKycPhoto by remember { mutableStateOf<Triple<String, String, List<String>>?>(null) }

    zoomedKycPhoto?.let { (url, title, urls) ->
        FullScreenPhotoDialog(
            url = url,
            title = title,
            galleryUrls = urls,
            onDismiss = { zoomedKycPhoto = null }
        )
    }

    scheduleKycDevice?.let { dev ->
        var reminderAt by remember(dev.id) { mutableStateOf<Long?>(System.currentTimeMillis() + 86_400_000L) }
        var note by remember(dev.id) { mutableStateOf("Verify ID proof & agreement for ${dev.customerName}") }
        AlertDialog(
            onDismissRequest = { scheduleKycDevice = null },
            title = { Text("Schedule KYC Verification", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${dev.customerName} • ${dev.displayTitle()}", fontWeight = FontWeight.SemiBold)
                    ReusableDateTimeField("Verification Date & Time", reminderAt, allowClear = false, onDateTimeSelected = { reminderAt = it })
                    OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Notes") })
                }
            },
            confirmButton = {
                Button(enabled = reminderAt != null, onClick = {
                    vm.saveFollowUp(
                        FollowUpReminder(
                            branchId = dev.branchId,
                            module = "KYC Register",
                            title = "KYC Check: ${dev.customerName} (${dev.displayTitle()})",
                            partyName = dev.customerName,
                            partyPhone = dev.customerPhone,
                            imei = dev.imei,
                            referenceId = dev.id,
                            scheduledAt = reminderAt!!,
                            notes = note
                        )
                    ) { scheduleKycDevice = null }
                }) { Text("Schedule") }
            },
            dismissButton = { TextButton(onClick = { scheduleKycDevice = null }) { Text("Cancel") } }
        )
    }

    val kycDevices = remember(devices, search, dateFilter) {
        devices.filter {
            val subDate = if (it.kycSubmittedAt > 0L) it.kycSubmittedAt else it.purchasedAt
            it.sourceType == "Customer" && dateFilter.matches(subDate) && (search.isBlank() ||
                it.customerName.contains(search, ignoreCase = true) ||
                it.customerPhone.contains(search) ||
                it.imei.contains(search) ||
                it.kycDocNumber.contains(search, ignoreCase = true))
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("KYC Register (${kycDevices.size})", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        DateFilterBar(state = dateFilter, onStateChange = { dateFilter = it })
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("Search customer, phone, ID #, or IMEI...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))

        val kycCols = remember(canEditKyc, canCreateReminder) {
            listOf(
                DataTableColumn("customer", "Seller / Customer", 145.dp, sortable = false),
                DataTableColumn("phone", "Phone", 115.dp, sortable = false),
                DataTableColumn("device", "Device Name", 160.dp, sortable = false),
                DataTableColumn("imei", "IMEI", 135.dp, sortable = false),
                DataTableColumn("idDoc", "KYC ID", 145.dp, sortable = false),
                DataTableColumn("status", "KYC Status", 115.dp, sortable = false),
                DataTableColumn("date", "Submitted", 105.dp, sortable = false),
                DataTableColumn("actions", "Actions", 230.dp, sortable = false)
            )
        }
        StandardDataTable(
            items = kycDevices,
            columns = kycCols,
            keySelector = { it.id },
            modifier = Modifier.weight(1f)
        ) { dev, col ->
            val subDate = if (dev.kycSubmittedAt > 0L) dev.kycSubmittedAt else dev.purchasedAt
            val combinedUrls = (dev.kycImageUrls.orEmpty() + dev.devicePhotoUrls.orEmpty() + listOfNotNull(dev.sellerSignatureUrl.takeIf { it.isNotBlank() }))
                .filter { it.isNotBlank() }
            when (col.id) {
                "customer" -> TableCellText(dev.customerName.ifBlank { "Walk-in" }, bold = true)
                "phone" -> TableCellText(dev.customerPhone.ifBlank { "-" }, tabular = true)
                "device" -> TableCellText(dev.displayTitle())
                "imei" -> TableCellText(dev.imei, tabular = true)
                "idDoc" -> TableCellText("${dev.kycDocType}: ${dev.kycDocNumber.ifBlank { "-" }}")
                "status" -> StatusBadge(if (dev.kycComplete) "KYC Verified" else "Pending")
                "date" -> TableCellText(Formatters.date(subDate), tabular = true, color = MobiColors.TextMuted)
                "actions" -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (combinedUrls.isNotEmpty()) {
                        OutlinedButton(
                            onClick = { zoomedKycPhoto = Triple(combinedUrls.first(), dev.customerName.ifBlank { "KYC" }, combinedUrls) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.heightIn(min = 36.dp)
                        ) { Text("Photos (${combinedUrls.size})", maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold) }
                    }
                    if (!dev.kycComplete && canEditKyc) {
                        FilledTonalButton(
                            onClick = { vm.updateDevice(dev.copy(kycComplete = true), "KYC marked verified", AppModuleKey.KYC_REGISTER) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.heightIn(min = 36.dp)
                        ) { Text("Verify", maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold) }
                    }
                    if (canCreateReminder) {
                        TextButton(
                            onClick = { scheduleKycDevice = dev },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.heightIn(min = 36.dp)
                        ) { Text("Follow-up", maxLines = 1, softWrap = false) }
                    }
                }
            }
        }
    }
}
