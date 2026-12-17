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
import com.mobicart.ui.navigation.Routes
import com.mobicart.ui.theme.MobiColors
import com.mobicart.ui.viewmodel.MobiCartViewModel

/**
 * Clean, minimalist Home Dashboard:
 * - Row 1: Buy, Sell (Buttons, not cards)
 * - Row 2: BuyBackCalculator, PhoneCheck (Buttons, not cards) for Admin/Owner
 * - Seller role gets ONLY Buy, Sell, and Stock viewing
 */
@Composable
fun DashboardScreen(
    vm: MobiCartViewModel,
    onNavigate: (String) -> Unit
) {
    val isSeller by vm.isSellerRole.collectAsState()
    val currentUser by vm.currentUser.collectAsState()
    val shopConfig by vm.shopConfig.collectAsState()
    val readyDevices by vm.readyToSellDevices.collectAsState()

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
                        "${currentUser?.name ?: "Staff"} • ${currentUser?.role ?: ""}",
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
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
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

        // 2nd Row: BuyBackCalculator, PhoneCheck (Buttons, NOT Cards) for Admin/Owner; View Stock for Seller
        if (!isSeller) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                FilledTonalButton(
                    onClick = { onNavigate(Routes.BUYBACK_CALC) },
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Calculate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("BuyBackCalculator", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                FilledTonalButton(
                    onClick = { onNavigate(Routes.DIAGNOSTICS) },
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.FactCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("PhoneCheck", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        } else {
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
    }
}
