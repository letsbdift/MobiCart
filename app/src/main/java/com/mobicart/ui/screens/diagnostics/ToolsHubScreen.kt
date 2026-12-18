package com.mobicart.ui.screens.diagnostics

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mobicart.data.model.AppModuleKey
import com.mobicart.data.model.PermissionAction
import com.mobicart.ui.navigation.Routes
import com.mobicart.ui.viewmodel.MobiCartViewModel

private data class DiagnosticToolItem(
    val title: String,
    val subtitle: String,
    val route: String,
    val icon: ImageVector,
    val tint: Color,
    val badge: String? = null
)

/**
 * Cordoned-off Diagnostics & Technical Lab screen reachable from the center wrench tab.
 */
@Composable
fun ToolsHubScreen(
    vm: MobiCartViewModel,
    onNavigate: (String) -> Unit
) {
    val activeRole by vm.activeRole.collectAsState()
    val isSeller by vm.isSellerRole.collectAsState()

    val tools = buildList {
        if (activeRole.hasModulePermission(AppModuleKey.PHONE_CHECK, PermissionAction.VIEW)) {
            add(
                DiagnosticToolItem(
                    title = "Phone check",
                    subtitle = "13-point hardware diagnostics & condition verification",
                    route = Routes.DIAGNOSTICS,
                    icon = Icons.Default.Build,
                    tint = Color(0xFF047857),
                    badge = "LAB"
                )
            )
        }
        if (activeRole.hasModulePermission(AppModuleKey.BUY_BACK_GUESS, PermissionAction.VIEW)) {
            add(
                DiagnosticToolItem(
                    title = "Buy back guess",
                    subtitle = "Dual-mode offer estimator & market rate comparison",
                    route = Routes.BUYBACK_CALC,
                    icon = Icons.Default.Calculate,
                    tint = Color(0xFF1D4ED8)
                )
            )
        }
        if (!isSeller && activeRole.hasModulePermission(AppModuleKey.INVENTORY_MANAGEMENT, PermissionAction.EDIT)) {
            add(
                DiagnosticToolItem(
                    title = "Dealer Phone Grading",
                    subtitle = "Assign A/B/C condition grades & refurbishment costs",
                    route = Routes.DEALER_GRADING,
                    icon = Icons.Default.Grade,
                    tint = Color(0xFFB45309)
                )
            )
            add(
                DiagnosticToolItem(
                    title = "Stock Audit Scanner",
                    subtitle = "Rapid physical shelf IMEI reconciliation",
                    route = Routes.STOCK_AUDIT,
                    icon = Icons.Default.QrCodeScanner,
                    tint = Color(0xFF0F172A)
                )
            )
        }
        if (!isSeller) {
            add(
                DiagnosticToolItem(
                    title = "Pending Items & Parts",
                    subtitle = "Track missing accessories, KYC gaps & repair queue",
                    route = Routes.PENDING_ITEMS,
                    icon = Icons.Default.AssignmentLate,
                    tint = Color(0xFFBE123C)
                )
            )
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFFF3FAF6)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Diagnostics & Tools Lab", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                "Technical testing, grading, valuation & physical stock audits — separated from Quick Trade.",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF64748B)
            )

            if (tools.isEmpty()) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "No diagnostic tools assigned to your role.",
                        modifier = Modifier.padding(16.dp),
                        color = Color(0xFF64748B)
                    )
                }
            } else {
                tools.forEach { item ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onNavigate(item.route) },
                        shape = RoundedCornerShape(16.dp),
                        color = Color.White,
                        shadowElevation = 2.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .background(item.tint.copy(alpha = 0.12f), RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(item.icon, contentDescription = null, tint = item.tint, modifier = Modifier.size(22.dp))
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    if (item.badge != null) {
                                        Surface(color = Color(0xFFD1FAE5), shape = RoundedCornerShape(999.dp)) {
                                            Text(
                                                item.badge,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = Color(0xFF065F46),
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                }
                                Text(item.subtitle, style = MaterialTheme.typography.bodySmall, color = Color(0xFF64748B))
                            }
                            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = Color(0xFF94A3B8))
                        }
                    }
                }
            }
        }
    }
}
