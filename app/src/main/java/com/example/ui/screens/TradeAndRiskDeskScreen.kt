package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.MarketDataRepository
import com.example.domain.CryptoEngine
import com.example.domain.LiquidationRiskLevel
import com.example.domain.MarketType
import com.example.domain.PaperOrder
import com.example.ui.TradingUiState
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CoralBear
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.ElevatedCardBg
import com.example.ui.theme.EmeraldBull
import com.example.ui.theme.PurpleFutures
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.roundToInt

@Composable
fun TradeAndRiskDeskScreen(
    uiState: TradingUiState,
    onUpdateOrderParams: (String, Double, Double, Double, Double, Int, Boolean) -> Unit,
    onExecutePaperOrderWithYes: (String) -> Unit,
    onClosePaperPosition: (PaperOrder) -> Unit
) {
    val symbol = uiState.selectedSymbol
    val (_, marketType) = MarketDataRepository.SYMBOL_CATALOG[symbol] ?: (symbol to MarketType.US_STOCK)

    var entryInput by remember(uiState.customEntryPrice) { mutableStateOf(uiState.customEntryPrice.toString()) }
    var stopInput by remember(uiState.customStopPrice) { mutableStateOf(uiState.customStopPrice.toString()) }
    var targetInput by remember(uiState.customTargetPrice) { mutableStateOf(uiState.customTargetPrice.toString()) }
    var qtyInput by remember(uiState.customQuantity) { mutableStateOf(uiState.customQuantity.toString()) }
    var yesConfirmationInput by remember(uiState.riskReport?.orderFingerprintId) { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Spacer(modifier = Modifier.height(4.dp)) }

        // 1. Position Sizing & Order Inputs Card (Port of trader-budget/size.py)
        item {
            val sizer = uiState.positionSizeResult
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SlateSurface)
                    .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                    .padding(14.dp)
                    .testTag("position_sizer_card")
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "POSITION SIZER (trader-budget/size.py) • $symbol",
                            style = MaterialTheme.typography.labelLarge,
                            color = CyanAccent
                        )
                        StatusPill(
                            text = marketType.badge,
                            bgColor = CyanAccent.copy(alpha = 0.18f),
                            textColor = CyanAccent
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Direction selector
                    val allowedSides = if (marketType == MarketType.CRYPTO_FUTURES) {
                        listOf("LONG", "SHORT")
                    } else {
                        listOf("BUY")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        allowedSides.forEach { sideOption ->
                            FilterChip(
                                selected = uiState.tradeSide.equals(sideOption, ignoreCase = true),
                                onClick = {
                                    onUpdateOrderParams(
                                        sideOption,
                                        uiState.customEntryPrice,
                                        uiState.customStopPrice,
                                        uiState.customTargetPrice,
                                        uiState.customQuantity,
                                        uiState.selectedLeverage,
                                        false
                                    )
                                },
                                label = { Text("$sideOption $symbol") }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = entryInput,
                            onValueChange = {
                                entryInput = it
                                it.toDoubleOrNull()?.let { v ->
                                    onUpdateOrderParams(uiState.tradeSide, v, uiState.customStopPrice, uiState.customTargetPrice, uiState.customQuantity, uiState.selectedLeverage, false)
                                }
                            },
                            label = { Text("Entry ($)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f).testTag("entry_price_input"),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = stopInput,
                            onValueChange = {
                                stopInput = it
                                it.toDoubleOrNull()?.let { v ->
                                    onUpdateOrderParams(uiState.tradeSide, uiState.customEntryPrice, v, uiState.customTargetPrice, uiState.customQuantity, uiState.selectedLeverage, false)
                                }
                            },
                            label = { Text("Stop ($)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f).testTag("stop_price_input"),
                            singleLine = true
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = targetInput,
                            onValueChange = {
                                targetInput = it
                                it.toDoubleOrNull()?.let { v ->
                                    onUpdateOrderParams(uiState.tradeSide, uiState.customEntryPrice, uiState.customStopPrice, v, uiState.customQuantity, uiState.selectedLeverage, false)
                                }
                            },
                            label = { Text("Target ($)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f).testTag("target_price_input"),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = qtyInput,
                            onValueChange = {
                                qtyInput = it
                                it.toDoubleOrNull()?.let { v ->
                                    onUpdateOrderParams(uiState.tradeSide, uiState.customEntryPrice, uiState.customStopPrice, uiState.customTargetPrice, v, uiState.selectedLeverage, false)
                                }
                            },
                            label = { Text(if (marketType == MarketType.US_STOCK) "Shares" else "Units") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f).testTag("quantity_input"),
                            singleLine = true
                        )
                    }

                    if (sizer != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "4-Constraint Exact Floor Calculation (Binding: ${sizer.bindingConstraint}):",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                        Spacer(modifier = Modifier.height(6.dp))

                        sizer.constraints.forEach { c ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${if (c.isBinding) "★ " else "• "}${c.name}: ${c.formulaDesc}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (c.isBinding) AmberWarning else TextSecondary
                                )
                                Text(
                                    text = "${c.maxSharesOrUnits} units",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (c.isBinding) AmberWarning else TextPrimary,
                                    fontWeight = if (c.isBinding) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Recommended: ${sizer.recommendedQty} units • Risk $${sizer.totalRiskDollars} • R:R ${sizer.rewardRiskRatio ?: "--"}:1",
                                style = MaterialTheme.typography.labelLarge,
                                color = EmeraldBull
                            )
                            OutlinedButton(
                                onClick = {
                                    qtyInput = sizer.recommendedQty.toString()
                                    onUpdateOrderParams(
                                        uiState.tradeSide,
                                        uiState.customEntryPrice,
                                        uiState.customStopPrice,
                                        uiState.customTargetPrice,
                                        sizer.recommendedQty,
                                        uiState.selectedLeverage,
                                        true
                                    )
                                },
                                modifier = Modifier.testTag("apply_recommended_qty_button")
                            ) {
                                Text("Use ${sizer.recommendedQty}", color = CyanAccent)
                            }
                        }
                    }
                }
            }
        }

        // 2. Crypto Spot & Futures Engine (Default 1x, Max 20x Leverage, Fees, Slippage, Funding, Liquidation)
        item {
            val est = uiState.cryptoEstimate
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SlateSurface)
                    .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                    .padding(14.dp)
                    .testTag("crypto_futures_engine_card")
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "FEES, SLIPPAGE, FUNDING & LEVERAGE ENGINE",
                            style = MaterialTheme.typography.labelLarge,
                            color = PurpleFutures
                        )
                        StatusPill(
                            text = "${uiState.selectedLeverage}x LEVERAGE (MAX 20x)",
                            bgColor = if (uiState.selectedLeverage >= 10) CoralBear.copy(alpha = 0.2f) else PurpleFutures.copy(alpha = 0.2f),
                            textColor = if (uiState.selectedLeverage >= 10) CoralBear else PurpleFutures
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    if (marketType == MarketType.CRYPTO_FUTURES) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Perp Futures Leverage Slider (Default 1x • Hard Cap 20x):",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary
                            )
                            OutlinedButton(
                                onClick = {
                                    onUpdateOrderParams(
                                        uiState.tradeSide,
                                        uiState.customEntryPrice,
                                        uiState.customStopPrice,
                                        uiState.customTargetPrice,
                                        uiState.customQuantity,
                                        CryptoEngine.DEFAULT_LEVERAGE,
                                        false
                                    )
                                }
                            ) {
                                Text("Reset 1x")
                            }
                        }

                        Slider(
                            value = uiState.selectedLeverage.toFloat(),
                            onValueChange = { raw ->
                                val lev = raw.roundToInt().coerceIn(1, CryptoEngine.MAX_FUTURES_LEVERAGE)
                                onUpdateOrderParams(
                                    uiState.tradeSide,
                                    uiState.customEntryPrice,
                                    uiState.customStopPrice,
                                    uiState.customTargetPrice,
                                    uiState.customQuantity,
                                    lev,
                                    false
                                )
                            },
                            valueRange = 1f..20f,
                            steps = 18,
                            colors = SliderDefaults.colors(
                                thumbColor = if (uiState.selectedLeverage >= 10) CoralBear else PurpleFutures,
                                activeTrackColor = if (uiState.selectedLeverage >= 10) CoralBear else PurpleFutures
                            ),
                            modifier = Modifier.testTag("futures_leverage_slider")
                        )
                    } else {
                        Text(
                            text = "${marketType.displayName} operates at unleveraged 1x cash/spot settlement.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }

                    if (est != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            FrictionStat("Notional", "$${est.notionalValue}")
                            FrictionStat("Init Margin", "$${est.initialMargin}")
                            FrictionStat("Taker Fee", "$${est.takerFeeDollars}")
                            FrictionStat("Slippage (${est.estimatedSlippageBps}bp)", "$${est.estimatedSlippageDollars}")
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            FrictionStat("8h Funding (${est.fundingRate8hPct}%)", "$${est.fundingCostPer8hDollars}")
                            FrictionStat("24h Funding", "$${est.fundingCostPer24hDollars}")
                            FrictionStat("Round-Trip Cost", "$${est.roundTripFrictionDollars}")
                            FrictionStat(
                                "Est. Liquidation",
                                if (est.liquidationPrice != null) "$${est.liquidationPrice} (${est.distanceToLiquidationPct}%)" else "N/A (1x)"
                            )
                        }

                        if (est.warnings.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            est.warnings.forEach { warn ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(vertical = 2.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Warning,
                                        contentDescription = "Leverage Warning",
                                        tint = CoralBear,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = warn,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = CoralBear,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. 14-Point Pre-Trade Risk Management Checklist (Port of trader-risk/check.py)
        item {
            val report = uiState.riskReport
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SlateSurface)
                    .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                    .padding(14.dp)
                    .testTag("risk_checklist_card")
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "14-POINT PRE-TRADE RISK CHECK (check.py)",
                            style = MaterialTheme.typography.labelLarge,
                            color = CyanAccent
                        )
                        if (report != null) {
                            StatusPill(
                                text = if (report.passedAllRequired) "ALL GATES PASS" else "RISK BLOCKED",
                                bgColor = if (report.passedAllRequired) EmeraldBull.copy(alpha = 0.2f) else CoralBear.copy(alpha = 0.2f),
                                textColor = if (report.passedAllRequired) EmeraldBull else CoralBear
                            )
                        }
                    }

                    if (report != null) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "SHA-256 Order Fingerprint ID: #${report.orderFingerprintId}",
                            style = MaterialTheme.typography.labelMedium,
                            color = AmberWarning
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        report.checks.forEach { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(
                                    imageVector = if (item.passed) Icons.Default.CheckCircle else Icons.Default.Error,
                                    contentDescription = if (item.passed) "Passed" else "Failed",
                                    tint = if (item.passed) EmeraldBull else CoralBear,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = item.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (item.passed) TextPrimary else CoralBear
                                    )
                                    Text(
                                        text = item.detail,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. Paper Trading Order Ticket with Explicit Single-Order "yes" Human Approval (Port of trader-broker/ticket.py)
        item {
            val report = uiState.riskReport
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ElevatedCardBg)
                    .border(1.5.dp, if (report?.passedAllRequired == true) EmeraldBull else BorderSubtle, RoundedCornerShape(12.dp))
                    .padding(14.dp)
                    .testTag("paper_order_ticket_card")
            ) {
                Column {
                    Text(
                        text = "PAPER TRADING EXECUTION TICKET (trader-broker/ticket.py)",
                        style = MaterialTheme.typography.labelLarge,
                        color = AmberWarning
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "SAFETY POLICY: Paper Trading ON • Live Trading OFF. Never executes live trades automatically. Type 'yes' or 'yes ${report?.orderFingerprintId ?: ""}' to confirm this single paper ticket.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = yesConfirmationInput,
                            onValueChange = { yesConfirmationInput = it },
                            label = { Text("Type 'yes' to confirm ticket #${report?.orderFingerprintId?.take(6) ?: ""}") },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("yes_confirmation_input"),
                            singleLine = true
                        )

                        Button(
                            onClick = {
                                onExecutePaperOrderWithYes(yesConfirmationInput)
                                yesConfirmationInput = ""
                            },
                            enabled = report?.passedAllRequired == true,
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldBull),
                            modifier = Modifier.testTag("submit_paper_order_button")
                        ) {
                            Text("Execute Paper")
                        }
                    }

                    uiState.orderActionBanner?.let { banner ->
                        Spacer(modifier = Modifier.height(8.dp))
                        val isError = banner.startsWith("REJECTED")
                        Text(
                            text = banner,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (isError) CoralBear else EmeraldBull
                        )
                    }
                }
            }
        }

        // 5. Open & Closed Paper Orders Log
        if (uiState.paperOrders.isNotEmpty()) {
            item {
                Text(
                    text = "PAPER TRADING POSITIONS & ORDER LEDGER (${uiState.paperOrders.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextSecondary
                )
            }

            items(uiState.paperOrders, key = { it.orderId }) { order ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(SlateSurface)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                        .padding(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "${order.side} ${order.qty} ${order.symbol} @ $${order.entryPrice} (${order.leverage}x)",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary
                            )
                            Text(
                                text = "Ticket #${order.orderId} • Stop $${order.stopPrice} • Target $${order.targetPrice}",
                                style = MaterialTheme.typography.labelMedium,
                                color = TextSecondary
                            )
                        }

                        if (order.status == "FILLED") {
                            OutlinedButton(
                                onClick = { onClosePaperPosition(order) },
                                modifier = Modifier.testTag("close_order_${order.orderId}")
                            ) {
                                Text("Close Paper", color = AmberWarning)
                            }
                        } else {
                            StatusPill(
                                text = order.status,
                                bgColor = BorderSubtle,
                                textColor = TextSecondary
                            )
                        }
                    }
                }
            }
        }

        // 6. Berkshire Hathaway 13F Portfolio Weight Allocator (Port of allocate_weights in size.py)
        item {
            val alloc = uiState.berkshireAllocation
            if (alloc != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SlateSurface)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                        .padding(14.dp)
                        .testTag("berkshire_allocator_card")
                ) {
                    Column {
                        Text(
                            text = "PORTFOLIO WEIGHTS ALLOCATOR (Berkshire 13F Top-5 • 30% Cap)",
                            style = MaterialTheme.typography.labelLarge,
                            color = CyanAccent
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Budget $${alloc.budget} • Invested $${alloc.totalInvested} • Residual Cash $${alloc.unallocatedCash}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        alloc.rows.forEach { row ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${row.symbol} (${row.normalizedWeightPct}% -> ${row.cappedWeightPct}%${if (row.wasCapped) " CAPPED" else ""})",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (row.wasCapped) AmberWarning else TextPrimary
                                )
                                Text(
                                    text = "${row.wholeShares} sh @ $${row.price} = $${row.actualDollars}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = EmeraldBull
                                )
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
    }
}

@Composable
private fun FrictionStat(label: String, value: String) {
    Column {
        Text(text = label, style = MaterialTheme.typography.labelMedium, color = TextSecondary)
        Spacer(modifier = Modifier.height(2.dp))
        Text(text = value, style = MaterialTheme.typography.labelLarge, color = TextPrimary)
    }
}
