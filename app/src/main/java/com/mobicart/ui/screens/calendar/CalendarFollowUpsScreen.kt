package com.mobicart.ui.screens.calendar

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mobicart.data.model.CalendarPermissionAction
import com.mobicart.data.model.FollowUpReminder
import com.mobicart.ui.components.*
import com.mobicart.ui.theme.MobiColors
import com.mobicart.ui.viewmodel.MobiCartViewModel
import com.mobicart.util.Formatters
import java.util.Calendar

@Composable
fun CalendarFollowUpsScreen(vm: MobiCartViewModel) {
    val followUps by vm.followUps.collectAsState()
    val activeRole by vm.activeRole.collectAsState()

    val canCreate = activeRole.calendarPermissions.allows(CalendarPermissionAction.CREATE_REMINDER)
    val canEdit = activeRole.calendarPermissions.allows(CalendarPermissionAction.EDIT_RESCHEDULE)
    val canComplete = activeRole.calendarPermissions.allows(CalendarPermissionAction.COMPLETE_APPROVE)
    val canDelete = activeRole.calendarPermissions.allows(CalendarPermissionAction.DELETE_REMINDER)

    var selectedDayMillis by remember { mutableStateOf<Long?>(null) }
    var statusFilter by remember { mutableStateOf("Upcoming & Overdue") }
    var dateFilter by remember { mutableStateOf(DateFilterState(DateRangePreset.ALL)) }
    var editingReminder by remember { mutableStateOf<FollowUpReminder?>(null) }

    val now = System.currentTimeMillis()
    val filtered = remember(followUps, selectedDayMillis, statusFilter, dateFilter) {
        followUps.filter { rem ->
            val matchStatus = when (statusFilter) {
                "Overdue" -> !rem.completed && rem.scheduledAt < now
                "Completed" -> rem.completed
                "Upcoming & Overdue" -> !rem.completed
                else -> true
            }
            val matchDay = if (selectedDayMillis != null) {
                val c1 = Calendar.getInstance().apply { timeInMillis = selectedDayMillis!! }
                val c2 = Calendar.getInstance().apply { timeInMillis = rem.scheduledAt }
                c1.get(Calendar.YEAR) == c2.get(Calendar.YEAR) &&
                    c1.get(Calendar.DAY_OF_YEAR) == c2.get(Calendar.DAY_OF_YEAR)
            } else {
                dateFilter.matches(rem.scheduledAt, now)
            }
            matchStatus && matchDay
        }
    }

    editingReminder?.let { rem ->
        val isNew = rem.id.isBlank()
        var title by remember(rem.id) { mutableStateOf(rem.title) }
        var module by remember(rem.id) { mutableStateOf(rem.module) }
        var partyName by remember(rem.id) { mutableStateOf(rem.partyName) }
        var partyPhone by remember(rem.id) { mutableStateOf(rem.partyPhone) }
        var scheduledAt by remember(rem.id) { mutableStateOf<Long?>(rem.scheduledAt) }
        var notes by remember(rem.id) { mutableStateOf(rem.notes) }

        val moduleOptions = listOf(
            "Notifications & Follow-ups",
            "Buy Phone",
            "Sell Phone",
            "Dealer Buy",
            "Dues Management",
            "Partial Due Payments",
            "KYC Register"
        )

        AlertDialog(
            onDismissRequest = { editingReminder = null },
            title = { Text(if (isNew) "Schedule Follow-up Reminder" else "Reschedule / Edit Reminder", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DropdownField("Module", module, moduleOptions, { module = it })
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Reminder Title *") }, singleLine = true)
                    OutlinedTextField(value = partyName, onValueChange = { partyName = it }, label = { Text("Customer / Dealer Name") }, singleLine = true)
                    OutlinedTextField(value = partyPhone, onValueChange = { partyPhone = it }, label = { Text("Phone Number") }, singleLine = true)
                    ReusableDateTimeField(
                        label = "Date & Time *",
                        millis = scheduledAt,
                        allowClear = false,
                        onDateTimeSelected = { scheduledAt = it }
                    )
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") })
                }
            },
            confirmButton = {
                Button(
                    enabled = title.isNotBlank() && scheduledAt != null,
                    onClick = {
                        vm.saveFollowUp(
                            rem.copy(
                                module = module,
                                title = title,
                                partyName = partyName,
                                partyPhone = partyPhone,
                                scheduledAt = scheduledAt!!,
                                notes = notes
                            )
                        ) { editingReminder = null }
                    }
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editingReminder = null }) { Text("Cancel") } }
        )
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Notifications & Follow-ups", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("${followUps.count { !it.completed && it.scheduledAt < now }} overdue • ${followUps.count { !it.completed }} active", style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
            }
            if (canCreate) {
                FilledTonalButton(onClick = {
                    editingReminder = FollowUpReminder(
                        module = "Notifications & Follow-ups",
                        scheduledAt = System.currentTimeMillis() + 3600_000L
                    )
                }) {
                    Icon(Icons.Default.AddAlert, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Schedule")
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                MonthlyCalendarGrid(
                    reminders = followUps,
                    selectedDayMillis = selectedDayMillis,
                    onSelectDay = { selectedDayMillis = it }
                )
            }

            item {
                DateFilterBar(state = dateFilter, onStateChange = {
                    selectedDayMillis = null
                    dateFilter = it
                })
                Spacer(Modifier.height(4.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(listOf("Upcoming & Overdue", "Overdue", "Completed", "All")) { st ->
                        FilterChip(selected = statusFilter == st, onClick = { statusFilter = st }, label = { Text(st) })
                    }
                }
            }

            if (filtered.isEmpty()) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Text("No scheduled reminders for selected filter.", modifier = Modifier.padding(16.dp))
                    }
                }
            } else {
                items(filtered, key = { it.id }) { rem ->
                    val isOverdue = !rem.completed && rem.scheduledAt < now
                    ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "${rem.module} • ${rem.category}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MobiColors.IndigoPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                                Surface(
                                    color = when {
                                        rem.completed -> MobiColors.EmeraldSuccess.copy(alpha = 0.14f)
                                        isOverdue -> MobiColors.RoseDanger.copy(alpha = 0.14f)
                                        else -> MobiColors.TealAccent.copy(alpha = 0.14f)
                                    },
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        when {
                                            rem.completed -> "Completed"
                                            isOverdue -> "OVERDUE"
                                            else -> "Upcoming"
                                        },
                                        color = when {
                                            rem.completed -> MobiColors.EmeraldSuccess
                                            isOverdue -> MobiColors.RoseDanger
                                            else -> MobiColors.TealAccent
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(rem.title, fontWeight = FontWeight.Bold)
                            Text(
                                "${Formatters.dateTime(rem.scheduledAt)} • ${vm.branchName(rem.branchId)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isOverdue) MobiColors.RoseDanger else MobiColors.TextMuted
                            )
                            if (rem.partyName.isNotBlank() || rem.notes.isNotBlank()) {
                                Text("${rem.partyName} ${rem.partyPhone} — ${rem.notes}", style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (!rem.completed && canComplete) {
                                    FilledTonalButton(onClick = { vm.completeFollowUp(rem) }) {
                                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Complete")
                                    }
                                }
                                if (!rem.completed && canEdit) {
                                    OutlinedButton(onClick = { editingReminder = rem }) {
                                        Icon(Icons.Default.EditCalendar, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Reschedule")
                                    }
                                }
                                if (canDelete) {
                                    IconButton(onClick = { vm.deleteFollowUp(rem) }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = MobiColors.RoseDanger)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
