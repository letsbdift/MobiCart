package com.mobicart.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobicart.data.model.Branch
import com.mobicart.data.model.DeviceGrade
import com.mobicart.data.model.DeviceStatus
import com.mobicart.ui.theme.MobiColors
import com.mobicart.ui.viewmodel.DailySeriesPoint
import com.mobicart.util.Formatters

@Composable
fun StaffPinDialog(
    title: String = "Staff PIN Required",
    subtitle: String = "Enter 4-digit Staff PIN to view profit margins or perform sensitive actions.",
    onVerify: (String) -> Boolean,
    onUnlocked: () -> Unit,
    onDismiss: () -> Unit
) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Lock, contentDescription = null, tint = MobiColors.IndigoPrimary) },
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = pin,
                    onValueChange = {
                        pin = it.filter { c -> c.isDigit() }.take(4)
                        error = null
                    },
                    label = { Text("4-Digit PIN (Default: 1234)") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    isError = error != null,
                    modifier = Modifier.fillMaxWidth()
                )
                if (error != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(error!!, color = MobiColors.RoseDanger, style = MaterialTheme.typography.labelSmall)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = pin.length == 4,
                onClick = {
                    if (onVerify(pin)) {
                        onUnlocked()
                    } else {
                        error = "Incorrect PIN. Try again."
                    }
                }
            ) { Text("Unlock") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun PinProtectedAmount(
    amount: Double,
    isUnlocked: Boolean,
    onRequestUnlock: () -> Unit,
    modifier: Modifier = Modifier,
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.titleMedium,
    color: Color = MobiColors.EmeraldSuccess
) {
    Row(
        modifier = modifier.clickable(enabled = !isUnlocked) { onRequestUnlock() },
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isUnlocked) {
            Text(Formatters.currency(amount), style = style, fontWeight = FontWeight.Bold, color = color)
        } else {
            Icon(Icons.Default.Lock, contentDescription = "Locked", modifier = Modifier.size(14.dp), tint = MobiColors.TextMuted)
            Spacer(Modifier.width(4.dp))
            Text("₹ •••••", style = style, fontWeight = FontWeight.Bold, color = MobiColors.TextMuted)
        }
    }
}

@Composable
fun BranchSwitcherMenu(
    branches: List<Branch>,
    selectedBranchId: String,
    isLocked: Boolean,
    onSelectBranch: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val activeName = if (selectedBranchId == "ALL") {
        "All Branches"
    } else {
        branches.firstOrNull { it.id == selectedBranchId }?.name ?: "Select Branch"
    }

    Box {
        AssistChip(
            onClick = { if (!isLocked) expanded = true },
            leadingIcon = {
                Icon(
                    imageVector = if (isLocked) Icons.Default.Lock else Icons.Default.Store,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
            },
            label = {
                Text(
                    activeName,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelMedium
                )
            },
            trailingIcon = if (!isLocked) {
                { Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp)) }
            } else null
        )

        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text("All Branches (Consolidated)", fontWeight = FontWeight.SemiBold) },
                leadingIcon = { Icon(Icons.Default.Dashboard, contentDescription = null) },
                onClick = {
                    expanded = false
                    onSelectBranch("ALL")
                }
            )
            HorizontalDivider()
            branches.forEach { branch ->
                DropdownMenuItem(
                    text = { Text("${branch.name} (${branch.code})") },
                    leadingIcon = {
                        Icon(
                            if (branch.id == selectedBranchId) Icons.Default.CheckCircle else Icons.Default.Storefront,
                            contentDescription = null,
                            tint = if (branch.id == selectedBranchId) MobiColors.TealAccent else LocalContentColor.current
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelectBranch(branch.id)
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DropdownField(
    label: String,
    selected: String,
    options: List<String>,
    onSelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = selected,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .menuAnchor()
                .fillMaxWidth(),
            singleLine = true
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = {
                        onSelected(option)
                        expanded = false
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditableDropdownField(
    label: String,
    value: String,
    options: List<String>,
    onValueChange: (String) -> Unit,
    placeholder: String = "",
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = { onValueChange(it) },
            readOnly = false,
            label = { Text(label) },
            placeholder = if (placeholder.isNotBlank()) ({ Text(placeholder) }) else null,
            trailingIcon = {
                IconButton(onClick = { expanded = !expanded }) {
                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
                }
            },
            modifier = Modifier
                .menuAnchor()
                .fillMaxWidth(),
            singleLine = true
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = {
                        onValueChange(option)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
fun StatusBadge(status: String) {
    val (bg, fg) = when (status) {
        DeviceStatus.IN_STOCK -> Color(0xFFD1FAE5) to Color(0xFF065F46)
        DeviceStatus.IN_REPAIR -> Color(0xFFFEF3C7) to Color(0xFF92400E)
        DeviceStatus.RESERVED -> Color(0xFFDBEAFE) to Color(0xFF1E40AF)
        DeviceStatus.SOLD -> Color(0xFFE2E8F0) to Color(0xFF334155)
        else -> Color(0xFFF1F5F9) to Color(0xFF475569)
    }
    Surface(color = bg, shape = RoundedCornerShape(6.dp)) {
        Text(
            text = status,
            color = fg,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun GradeBadge(grade: String) {
    val (bg, fg) = when (grade) {
        DeviceGrade.A -> Color(0xFFCCFBF1) to Color(0xFF0F766E)
        DeviceGrade.B -> Color(0xFFE0E7FF) to Color(0xFF3730A3)
        else -> Color(0xFFFEE2E2) to Color(0xFF991B1B)
    }
    Surface(color = bg, shape = RoundedCornerShape(6.dp)) {
        Text(
            text = grade,
            color = fg,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun KpiCard(
    title: String,
    value: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null
) {
    ElevatedCard(
        modifier = modifier.then(if (onClick != null) Modifier.clickable { onClick() } else Modifier),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MobiColors.TextPrimary)
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .background(accent.copy(alpha = 0.16f), RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = accent)
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, color = MobiColors.TextMuted)
            }
        }
    }
}

@Composable
fun SalesProfitCanvasChart(
    points: List<DailySeriesPoint>,
    showProfitBars: Boolean,
    modifier: Modifier = Modifier
) {
    val maxVal = (points.maxOfOrNull { maxOf(it.sales, it.profit) } ?: 1.0).coerceAtLeast(1000.0)

    Column(modifier = modifier) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
        ) {
            if (points.isEmpty()) return@Canvas
            val slotWidth = size.width / points.size
            val barWidth = (slotWidth * 0.30f).coerceAtLeast(10f)
            val chartHeight = size.height - 12f

            // Baseline
            drawLine(
                color = Color(0xFFE2E8F0),
                start = Offset(0f, chartHeight),
                end = Offset(size.width, chartHeight),
                strokeWidth = 2f
            )

            points.forEachIndexed { idx, p ->
                val centerX = idx * slotWidth + slotWidth / 2f
                val salesH = ((p.sales / maxVal) * (chartHeight - 10f)).toFloat().coerceAtLeast(4f)
                drawRoundRect(
                    color = Color(0xFF1E3A8A),
                    topLeft = Offset(centerX - barWidth - 2f, chartHeight - salesH),
                    size = Size(barWidth, salesH),
                    cornerRadius = CornerRadius(6f, 6f)
                )

                if (showProfitBars) {
                    val profH = ((p.profit.coerceAtLeast(0.0) / maxVal) * (chartHeight - 10f)).toFloat().coerceAtLeast(4f)
                    drawRoundRect(
                        color = Color(0xFF059669),
                        topLeft = Offset(centerX + 2f, chartHeight - profH),
                        size = Size(barWidth, profH),
                        cornerRadius = CornerRadius(6f, 6f)
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            points.forEach { p ->
                Text(
                    p.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MobiColors.TextMuted
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).background(MobiColors.IndigoPrimary, RoundedCornerShape(3.dp)))
                Spacer(Modifier.width(4.dp))
                Text("Sales", style = MaterialTheme.typography.labelSmall)
            }
            if (showProfitBars) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(MobiColors.EmeraldSuccess, RoundedCornerShape(3.dp)))
                    Spacer(Modifier.width(4.dp))
                    Text("Profit", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}
