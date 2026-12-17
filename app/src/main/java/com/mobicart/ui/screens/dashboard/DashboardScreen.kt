package com.mobicart.ui.screens.dashboard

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobicart.data.model.AppModuleKey
import com.mobicart.data.model.CalendarPermissionAction
import com.mobicart.data.model.PermissionAction
import com.mobicart.ui.navigation.Routes
import com.mobicart.ui.theme.MobiColors
import com.mobicart.ui.viewmodel.MobiCartViewModel

/**
 * Clean, minimalist Home Dashboard:
 * - Row 1: Buy, Sell (Buttons, not cards)
 * - Row 2: Buy back guess, Phone check (Buttons, not cards) for permitted roles
 * - Seller role gets ONLY Buy, Sell, and Stock viewing
 */
@Composable
fun DashboardScreen(
    vm: MobiCartViewModel,
    onNavigate: (String) -> Unit
) {
    val isSeller by vm.isSellerRole.collectAsState()
    val currentUser by vm.currentUser.collectAsState()
    val activeRole by vm.activeRole.collectAsState()
    val shopConfig by vm.shopConfig.collectAsState()
    val readyDevices by vm.readyToSellDevices.collectAsState()
    val overdueCount by vm.overdueFollowUpCount.collectAsState()

    val canBuy = activeRole.hasModulePermission(AppModuleKey.BUY_PHONE, PermissionAction.VIEW)
    val canSell = activeRole.hasModulePermission(AppModuleKey.SELL_PHONE, PermissionAction.VIEW)
    val canBuyBackGuess = activeRole.hasModulePermission(AppModuleKey.BUY_BACK_GUESS, PermissionAction.VIEW)
    val canPhoneCheck = activeRole.hasModulePermission(AppModuleKey.PHONE_CHECK, PermissionAction.VIEW)
    val canViewCalendar = activeRole.calendarPermissions.allows(CalendarPermissionAction.VIEW_CALENDAR)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Minimalist Store Status Bar
        ElevatedCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        shopConfig.shopName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "${currentUser?.name ?: "Staff"} • ${activeRole.name}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MobiColors.TextMuted
                    )
                }
                Surface(
                    color = MobiColors.TealAccent.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        "${readyDevices.size} Ready",
                        color = MobiColors.TealAccent,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }

        // 1st Row: Buy, Sell (Buttons, NOT Cards)
        if (canBuy || canSell) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (canBuy) {
                    Button(
                        onClick = { onNavigate(Routes.BUY_PHONE) },
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.AddShoppingCart, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Buy", fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
                if (canSell) {
                    Button(
                        onClick = { onNavigate(Routes.SELL_PHONE) },
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MobiColors.EmeraldSuccess)
                    ) {
                        Icon(Icons.Default.PointOfSale, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Sell", fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }

        // 2nd Row: Buy back guess, Phone check (Buttons, NOT Cards) for permitted roles; View Stock for Seller
        if (!isSeller && (canBuyBackGuess || canPhoneCheck)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (canBuyBackGuess) {
                    FilledTonalButton(
                        onClick = { onNavigate(Routes.BUYBACK_CALC) },
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Calculate, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Buy back guess", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (canPhoneCheck) {
                    FilledTonalButton(
                        onClick = { onNavigate(Routes.DIAGNOSTICS) },
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.FactCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Phone check", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        } else if (isSeller) {
            FilledTonalButton(
                onClick = { onNavigate(Routes.READY_STOCK) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.Inventory2, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("View Stock", fontWeight = FontWeight.SemiBold)
            }
        }

        // Calendar & Follow-up shortcut button for permitted roles
        if (!isSeller && canViewCalendar) {
            OutlinedButton(
                onClick = { onNavigate(Routes.CALENDAR_FOLLOWUPS) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(
                    Icons.Default.CalendarMonth,
                    contentDescription = null,
                    tint = if (overdueCount > 0) MobiColors.RoseDanger else MobiColors.IndigoPrimary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (overdueCount > 0) "Calendar & Follow-ups ($overdueCount Overdue)"
                    else "Calendar & Follow-ups",
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}
