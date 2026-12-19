package com.mobicart.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mobicart.ui.theme.MobiColors

data class DataTableColumn(
    val id: String,
    val title: String,
    val width: Dp,
    val sortable: Boolean = true,
    val alignEnd: Boolean = false
)

/**
 * Standardized responsive Data Table used across all MobiCart device, stock, sold, repair,
 * purchase history, and sales history listings. Supports horizontal scroll on mobile,
 * highlighted header row, sortable columns, zebra row shading, and built-in pagination.
 */
@Composable
fun <T> StandardDataTable(
    items: List<T>,
    columns: List<DataTableColumn>,
    sortColumnId: String? = null,
    sortAscending: Boolean = true,
    onSortClick: ((String) -> Unit)? = null,
    emptyMessage: String = "No records matching filters.",
    onRowClick: ((T) -> Unit)? = null,
    keySelector: ((T) -> Any)? = null,
    modifier: Modifier = Modifier,
    cellContent: @Composable BoxScope.(item: T, column: DataTableColumn) -> Unit
) {
    var pageSize by remember { mutableStateOf(15) }
    var currentPage by remember { mutableStateOf(0) }

    val totalCount = items.size
    val totalPages = ((totalCount + pageSize - 1) / pageSize).coerceAtLeast(1)
    LaunchedEffect(totalCount, pageSize) {
        if (currentPage >= totalPages) currentPage = (totalPages - 1).coerceAtLeast(0)
    }

    val startIdx = (currentPage * pageSize).coerceAtMost(totalCount)
    val endIdx = ((currentPage + 1) * pageSize).coerceAtMost(totalCount)
    val pageItems = remember(items, startIdx, endIdx) {
        if (startIdx < endIdx) items.subList(startIdx, endIdx) else emptyList()
    }

    val hScroll = rememberScrollState()

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (items.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White)
            ) {
                Text(
                    emptyMessage,
                    modifier = Modifier.padding(20.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MobiColors.TextMuted
                )
            }
        } else {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .border(1.dp, Color(0xFFE2E8F0), RoundedCornerShape(14.dp)),
                shape = RoundedCornerShape(14.dp),
                color = Color.White,
                shadowElevation = 2.dp
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .horizontalScroll(hScroll)
                    ) {
                        Column {
                            // Highlighted Sticky Table Header
                            Row(
                                modifier = Modifier
                                    .background(Color(0xFF0F172A))
                                    .padding(horizontal = 8.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                columns.forEach { col ->
                                    val isSorted = sortColumnId == col.id
                                    Row(
                                        modifier = Modifier
                                            .width(col.width)
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable(enabled = col.sortable && onSortClick != null) {
                                                onSortClick?.invoke(col.id)
                                            }
                                            .padding(horizontal = 8.dp, vertical = 2.dp),
                                        horizontalArrangement = if (col.alignEnd) Arrangement.End else Arrangement.Start,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = col.title.uppercase(),
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 11.sp,
                                                letterSpacing = 0.5.sp
                                            ),
                                            fontWeight = FontWeight.ExtraBold,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (col.sortable && onSortClick != null) {
                                            Spacer(Modifier.width(4.dp))
                                            Icon(
                                                imageVector = when {
                                                    isSorted && sortAscending -> Icons.Default.ArrowUpward
                                                    isSorted && !sortAscending -> Icons.Default.ArrowDownward
                                                    else -> Icons.Default.SwapVert
                                                },
                                                contentDescription = null,
                                                tint = if (isSorted) Color(0xFF34D399) else Color(0xFF94A3B8),
                                                modifier = Modifier.size(13.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            // Scrollable Table Rows
                            LazyColumn(modifier = Modifier.fillMaxWidth()) {
                                itemsIndexed(
                                    items = pageItems,
                                    key = { index, item ->
                                        keySelector?.invoke(item) ?: "${startIdx + index}"
                                    }
                                ) { idx, item ->
                                    val rowBg = if (idx % 2 == 0) Color.White else Color(0xFFF8FAFC)
                                    Column {
                                        Row(
                                            modifier = Modifier
                                                .background(rowBg)
                                                .clickable(enabled = onRowClick != null) { onRowClick?.invoke(item) }
                                                .padding(horizontal = 8.dp, vertical = 10.dp)
                                                .heightIn(min = 42.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            columns.forEach { col ->
                                                Box(
                                                    modifier = Modifier
                                                        .width(col.width)
                                                        .padding(horizontal = 8.dp),
                                                    contentAlignment = if (col.alignEnd) Alignment.CenterEnd else Alignment.CenterStart
                                                ) {
                                                    cellContent(item, col)
                                                }
                                            }
                                        }
                                        HorizontalDivider(color = Color(0xFFE2E8F0), thickness = 0.8.dp)
                                    }
                                }
                            }
                        }
                    }

                    // Pagination Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFFF8FAFC))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${startIdx + 1}–$endIdx of $totalCount",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                            color = MobiColors.TextPrimary
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf(15, 30, 50).forEach { sz ->
                                val active = pageSize == sz
                                Surface(
                                    color = if (active) Color(0xFF134E35) else Color.White,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .border(1.dp, if (active) Color(0xFF134E35) else Color(0xFFCBD5E1), RoundedCornerShape(8.dp))
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            pageSize = sz
                                            currentPage = 0
                                        }
                                ) {
                                    Text(
                                        "$sz",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (active) Color.White else MobiColors.TextPrimary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                    )
                                }
                            }
                            IconButton(
                                enabled = currentPage > 0,
                                onClick = { currentPage-- },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.Default.ChevronLeft, contentDescription = "Previous page")
                            }
                            Text(
                                "${currentPage + 1}/$totalPages",
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                            IconButton(
                                enabled = currentPage + 1 < totalPages,
                                onClick = { currentPage++ },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.Default.ChevronRight, contentDescription = "Next page")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TableCellText(
    text: String,
    bold: Boolean = false,
    color: Color = MobiColors.TextPrimary,
    tabular: Boolean = false,
    maxLines: Int = 1
) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall.copy(
            fontSize = 13.sp,
            fontFeatureSettings = if (tabular) "tnum" else null
        ),
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
        color = color,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis
    )
}
