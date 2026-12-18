package com.mobicart.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mobicart.data.model.FollowUpReminder
import com.mobicart.data.model.ReminderCategory
import com.mobicart.ui.theme.MobiColors
import com.mobicart.util.Formatters
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class DateRangePreset(val label: String) {
    ALL("All"),
    TODAY("Today"),
    YESTERDAY("Yesterday"),
    THIS_WEEK("This Week"),
    THIS_MONTH("This Month"),
    CUSTOM("Custom Range")
}

data class DateFilterState(
    val preset: DateRangePreset = DateRangePreset.ALL,
    val customStartMillis: Long? = null,
    val customEndMillis: Long? = null
) {
    fun bounds(nowMillis: Long = System.currentTimeMillis()): Pair<Long, Long>? {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        fun startOfDay(c: Calendar): Long {
            c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0)
            c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
            return c.timeInMillis
        }
        fun endOfDay(c: Calendar): Long {
            c.set(Calendar.HOUR_OF_DAY, 23); c.set(Calendar.MINUTE, 59)
            c.set(Calendar.SECOND, 59); c.set(Calendar.MILLISECOND, 999)
            return c.timeInMillis
        }

        return when (preset) {
            DateRangePreset.ALL -> null
            DateRangePreset.TODAY -> {
                val s = startOfDay(cal.clone() as Calendar)
                val e = endOfDay(cal.clone() as Calendar)
                s to e
            }
            DateRangePreset.YESTERDAY -> {
                val y = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
                startOfDay(y.clone() as Calendar) to endOfDay(y.clone() as Calendar)
            }
            DateRangePreset.THIS_WEEK -> {
                val w = (cal.clone() as Calendar).apply {
                    set(Calendar.DAY_OF_WEEK, firstDayOfWeek)
                }
                val s = startOfDay(w)
                val eCal = (cal.clone() as Calendar)
                s to endOfDay(eCal)
            }
            DateRangePreset.THIS_MONTH -> {
                val m = (cal.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, 1) }
                startOfDay(m) to endOfDay(cal.clone() as Calendar)
            }
            DateRangePreset.CUSTOM -> {
                val cs = customStartMillis ?: return null
                val ce = customEndMillis ?: cs
                val sCal = Calendar.getInstance().apply { timeInMillis = cs }
                val eCal = Calendar.getInstance().apply { timeInMillis = ce }
                startOfDay(sCal) to endOfDay(eCal)
            }
        }
    }

    fun matches(timestamp: Long, nowMillis: Long = System.currentTimeMillis()): Boolean {
        val b = bounds(nowMillis) ?: return true
        return timestamp in b.first..b.second
    }

    fun summaryLabel(): String {
        if (preset != DateRangePreset.CUSTOM) return preset.label
        val s = customStartMillis?.let { Formatters.date(it) } ?: "Start"
        val e = customEndMillis?.let { Formatters.date(it) } ?: s
        return "$s – $e"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateFilterBar(
    state: DateFilterState,
    onStateChange: (DateFilterState) -> Unit,
    modifier: Modifier = Modifier
) {
    var showRangeDialog by remember { mutableStateOf(false) }

    if (showRangeDialog) {
        val rangeState = rememberDateRangePickerState(
            initialSelectedStartDateMillis = state.customStartMillis,
            initialSelectedEndDateMillis = state.customEndMillis
        )
        DatePickerDialog(
            onDismissRequest = { showRangeDialog = false },
            confirmButton = {
                TextButton(
                    enabled = rangeState.selectedStartDateMillis != null,
                    onClick = {
                        onStateChange(
                            DateFilterState(
                                preset = DateRangePreset.CUSTOM,
                                customStartMillis = rangeState.selectedStartDateMillis,
                                customEndMillis = rangeState.selectedEndDateMillis ?: rangeState.selectedStartDateMillis
                            )
                        )
                        showRangeDialog = false
                    }
                ) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { showRangeDialog = false }) { Text("Cancel") }
            }
        ) {
            DateRangePicker(
                state = rangeState,
                modifier = Modifier.height(420.dp)
            )
        }
    }

    Column(modifier = modifier) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(DateRangePreset.entries) { preset ->
                FilterChip(
                    selected = state.preset == preset,
                    onClick = {
                        if (preset == DateRangePreset.CUSTOM) {
                            showRangeDialog = true
                        } else {
                            onStateChange(DateFilterState(preset = preset))
                        }
                    },
                    leadingIcon = if (preset == DateRangePreset.CUSTOM) {
                        { Icon(Icons.Default.DateRange, contentDescription = null, modifier = Modifier.size(15.dp)) }
                    } else null,
                    label = {
                        Text(
                            if (preset == DateRangePreset.CUSTOM && state.preset == DateRangePreset.CUSTOM)
                                state.summaryLabel()
                            else preset.label
                        )
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReusableDateField(
    label: String,
    millis: Long,
    enabled: Boolean = true,
    onDateSelected: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var showPicker by remember { mutableStateOf(false) }

    if (showPicker) {
        val safeMillis = millis.takeIf { it > 86_400_000L } ?: System.currentTimeMillis()
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = safeMillis)
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { chosenDay ->
                        // Preserve time-of-day from previous millis
                        val prev = Calendar.getInstance().apply { timeInMillis = safeMillis }
                        val next = Calendar.getInstance().apply {
                            timeInMillis = chosenDay
                            set(Calendar.HOUR_OF_DAY, prev.get(Calendar.HOUR_OF_DAY))
                            set(Calendar.MINUTE, prev.get(Calendar.MINUTE))
                        }
                        onDateSelected(next.timeInMillis)
                    }
                    showPicker = false
                }) { Text("Select") }
            },
            dismissButton = { TextButton(onClick = { showPicker = false }) { Text("Cancel") } }
        ) {
            DatePicker(state = pickerState)
        }
    }

    OutlinedTextField(
        value = Formatters.date(millis),
        onValueChange = {},
        readOnly = true,
        enabled = enabled,
        label = { Text(label) },
        trailingIcon = {
            IconButton(enabled = enabled, onClick = { showPicker = true }) {
                Icon(Icons.Default.CalendarToday, contentDescription = "Pick Date")
            }
        },
        modifier = modifier.clickable(enabled = enabled) { showPicker = true },
        singleLine = true
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReusableDateTimeField(
    label: String,
    millis: Long?,
    enabled: Boolean = true,
    allowClear: Boolean = true,
    onDateTimeSelected: (Long?) -> Unit,
    modifier: Modifier = Modifier
) {
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var useKeyboardTimeInput by remember { mutableStateOf(false) }
    var tempDateMillis by remember(millis) {
        mutableStateOf(millis?.takeIf { it > 86_400_000L } ?: (System.currentTimeMillis() + 86_400_000L))
    }

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = tempDateMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { selectedDay ->
                        val prev = Calendar.getInstance().apply { timeInMillis = tempDateMillis }
                        val next = Calendar.getInstance().apply {
                            timeInMillis = selectedDay
                            set(Calendar.HOUR_OF_DAY, prev.get(Calendar.HOUR_OF_DAY))
                            set(Calendar.MINUTE, prev.get(Calendar.MINUTE))
                            set(Calendar.SECOND, 0)
                            set(Calendar.MILLISECOND, 0)
                        }
                        tempDateMillis = next.timeInMillis
                    }
                    showDatePicker = false
                    showTimePicker = true
                }) { Text("Next: Time") }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Cancel") } }
        ) {
            DatePicker(state = pickerState)
        }
    }

    if (showTimePicker) {
        val initCal = remember(tempDateMillis) {
            Calendar.getInstance().apply { timeInMillis = tempDateMillis }
        }
        val timeState = rememberTimePickerState(
            initialHour = initCal.get(Calendar.HOUR_OF_DAY).coerceIn(0, 23),
            initialMinute = initCal.get(Calendar.MINUTE).coerceIn(0, 59)
        )
        Dialog(
            onDismissRequest = { showTimePicker = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .widthIn(min = 300.dp, max = 420.dp),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Select Reminder Time", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        IconButton(onClick = { useKeyboardTimeInput = !useKeyboardTimeInput }) {
                            Icon(
                                imageVector = if (useKeyboardTimeInput) Icons.Default.AccessTime else Icons.Default.Keyboard,
                                contentDescription = "Switch Time Input Mode"
                            )
                        }
                    }
                    if (useKeyboardTimeInput) {
                        TimeInput(state = timeState)
                    } else {
                        TimePicker(state = timeState)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = { showTimePicker = false }) { Text("Cancel") }
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = {
                            val out = Calendar.getInstance().apply {
                                timeInMillis = tempDateMillis
                                set(Calendar.HOUR_OF_DAY, timeState.hour.coerceIn(0, 23))
                                set(Calendar.MINUTE, timeState.minute.coerceIn(0, 59))
                                set(Calendar.SECOND, 0)
                                set(Calendar.MILLISECOND, 0)
                            }
                            onDateTimeSelected(out.timeInMillis)
                            showTimePicker = false
                        }) { Text("Confirm") }
                    }
                }
            }
        }
    }

    OutlinedTextField(
        value = if (millis != null) Formatters.dateTime(millis) else "Not scheduled",
        onValueChange = {},
        readOnly = true,
        enabled = enabled,
        label = { Text(label) },
        trailingIcon = {
            Row {
                if (allowClear && millis != null && enabled) {
                    IconButton(onClick = { onDateTimeSelected(null) }) {
                        Icon(Icons.Default.Clear, contentDescription = "Clear")
                    }
                }
                IconButton(enabled = enabled, onClick = { showDatePicker = true }) {
                    Icon(Icons.Default.Event, contentDescription = "Schedule Date & Time")
                }
            }
        },
        modifier = modifier.clickable(enabled = enabled) { showDatePicker = true },
        singleLine = true
    )
}

@Composable
fun MonthlyCalendarGrid(
    reminders: List<FollowUpReminder>,
    selectedDayMillis: Long?,
    onSelectDay: (Long?) -> Unit,
    modifier: Modifier = Modifier
) {
    var displayedMonth by remember {
        mutableStateOf(
            Calendar.getInstance().apply {
                set(Calendar.DAY_OF_MONTH, 1)
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }.timeInMillis
        )
    }

    val monthFormat = remember { SimpleDateFormat("MMMM yyyy", Locale.getDefault()) }
    val monthCal = remember(displayedMonth) {
        Calendar.getInstance().apply { timeInMillis = displayedMonth }
    }
    val daysInMonth = monthCal.getActualMaximum(Calendar.DAY_OF_MONTH)
    val firstDayOffset = (monthCal.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY).coerceAtLeast(0)
    val now = System.currentTimeMillis()
    val todayCal = Calendar.getInstance().apply { timeInMillis = now }
    val selCal = selectedDayMillis?.let { Calendar.getInstance().apply { timeInMillis = it } }

    ElevatedCard(modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = {
                    val prev = (monthCal.clone() as Calendar).apply { add(Calendar.MONTH, -1) }
                    displayedMonth = prev.timeInMillis
                }) {
                    Icon(Icons.Default.ChevronLeft, contentDescription = "Prev Month")
                }
                Text(
                    monthFormat.format(Date(displayedMonth)),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                IconButton(onClick = {
                    val next = (monthCal.clone() as Calendar).apply { add(Calendar.MONTH, 1) }
                    displayedMonth = next.timeInMillis
                }) {
                    Icon(Icons.Default.ChevronRight, contentDescription = "Next Month")
                }
            }

            Row(modifier = Modifier.fillMaxWidth()) {
                listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat").forEach { d ->
                    Text(
                        d,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelSmall,
                        color = MobiColors.TextMuted,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            val totalCells = firstDayOffset + daysInMonth
            val rows = (totalCells + 6) / 7
            for (r in 0 until rows) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    for (c in 0 until 7) {
                        val idx = r * 7 + c
                        val dayNum = idx - firstDayOffset + 1
                        if (dayNum in 1..daysInMonth) {
                            val cellCal = (monthCal.clone() as Calendar).apply {
                                set(Calendar.DAY_OF_MONTH, dayNum)
                            }
                            val dayStart = cellCal.timeInMillis
                            val dayEnd = (cellCal.clone() as Calendar).apply {
                                set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59); set(Calendar.SECOND, 59)
                            }.timeInMillis

                            val dayReminders = reminders.filter { !it.completed && it.scheduledAt in dayStart..dayEnd }
                            val hasOverdue = dayReminders.any { it.scheduledAt < now }
                            val hasUpcoming = dayReminders.any { it.scheduledAt >= now }

                            val isToday = todayCal.get(Calendar.YEAR) == cellCal.get(Calendar.YEAR) &&
                                todayCal.get(Calendar.DAY_OF_YEAR) == cellCal.get(Calendar.DAY_OF_YEAR)
                            val isSelected = selCal != null &&
                                selCal.get(Calendar.YEAR) == cellCal.get(Calendar.YEAR) &&
                                selCal.get(Calendar.DAY_OF_YEAR) == cellCal.get(Calendar.DAY_OF_YEAR)

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(2.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        when {
                                            isSelected -> MobiColors.IndigoPrimary
                                            isToday -> MobiColors.IndigoPrimary.copy(alpha = 0.12f)
                                            else -> Color.Transparent
                                        }
                                    )
                                    .border(
                                        width = if (isToday && !isSelected) 1.dp else 0.dp,
                                        color = if (isToday && !isSelected) MobiColors.IndigoPrimary else Color.Transparent,
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                    .clickable {
                                        onSelectDay(if (isSelected) null else dayStart)
                                    }
                                    .padding(vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    dayNum.toString(),
                                    color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Normal
                                )
                                Spacer(Modifier.height(2.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    if (hasOverdue) {
                                        Box(Modifier.size(5.dp).background(MobiColors.RoseDanger, CircleShape))
                                    }
                                    if (hasUpcoming) {
                                        Box(
                                            Modifier.size(5.dp).background(
                                                if (isSelected) Color.White else MobiColors.TealAccent,
                                                CircleShape
                                            )
                                        )
                                    }
                                }
                            }
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TransactionReminderToggleBlock(
    title: String,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    note: String,
    onNoteChange: (String) -> Unit,
    noteLabel: String,
    scheduledAt: Long?,
    onDateTimeSelected: (Long?) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onToggle(!enabled) },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = enabled, onCheckedChange = onToggle)
            Text(title, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
        }
        if (enabled) {
            OutlinedTextField(
                value = note,
                onValueChange = onNoteChange,
                label = { Text(noteLabel) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            ReusableDateTimeField(
                label = "Reminder Date & Time *",
                millis = scheduledAt,
                allowClear = false,
                onDateTimeSelected = onDateTimeSelected,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun ActiveNotificationCard(
    reminder: FollowUpReminder,
    branchLabel: String,
    canComplete: Boolean,
    onMarkCompleted: () -> Unit,
    modifier: Modifier = Modifier
) {
    val now = System.currentTimeMillis()
    val isOverdue = !reminder.completed && reminder.scheduledAt < now
    val catColor = when (reminder.category) {
        ReminderCategory.MISSING_ACCESSORY_COLLECT,
        ReminderCategory.MISSING_ACCESSORY_HANDOVER -> MobiColors.AmberWarning
        ReminderCategory.PARTIAL_PAYMENT -> MobiColors.IndigoPrimary
        else -> MobiColors.TealAccent
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = (if (isOverdue) MobiColors.RoseDanger else catColor).copy(alpha = 0.08f)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = catColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        "${reminder.module} • ${reminder.category}",
                        color = catColor,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Text(
                    if (isOverdue) "OVERDUE" else "Scheduled",
                    color = if (isOverdue) MobiColors.RoseDanger else MobiColors.TealAccent,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(reminder.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
            Text(
                "${Formatters.dateTime(reminder.scheduledAt)} • $branchLabel",
                style = MaterialTheme.typography.labelSmall,
                color = if (isOverdue) MobiColors.RoseDanger else MobiColors.TextMuted
            )
            if (reminder.partyName.isNotBlank() || reminder.notes.isNotBlank()) {
                Text(
                    listOfNotNull(
                        reminder.partyName.takeIf { it.isNotBlank() },
                        reminder.partyPhone.takeIf { it.isNotBlank() },
                        reminder.notes.takeIf { it.isNotBlank() }
                    ).joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MobiColors.TextMuted
                )
            }
            if (canComplete && !reminder.completed) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    FilledTonalButton(onClick = onMarkCompleted) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Mark Completed")
                    }
                }
            }
        }
    }
}
