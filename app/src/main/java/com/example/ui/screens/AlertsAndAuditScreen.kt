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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.example.domain.AlertsAndIntelEngine
import com.example.ui.TradingUiState
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CoralBear
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.ElevatedCardBg
import com.example.ui.theme.EmeraldBull
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun AlertsAndAuditScreen(
    uiState: TradingUiState,
    onAddAlert: (String, String, Double, String) -> Unit,
    onRemoveAlert: (String) -> Unit,
    onUpdateBudgetConfig: (Double, Double, Double, Double, Double) -> Unit
) {
    var alertSymbol by remember(uiState.selectedSymbol) { mutableStateOf(uiState.selectedSymbol) }
    var alertKind by remember { mutableStateOf("above") }
    var alertThreshold by remember { mutableStateOf("370.04") }
    var alertNote by remember { mutableStateOf("Breakout / Target watch") }

    var budgetInput by remember(uiState.portfolioConfig.budget) { mutableStateOf(uiState.portfolioConfig.budget.toString()) }
    var maxLossInput by remember(uiState.portfolioConfig.maxLossPerTrade) { mutableStateOf(uiState.portfolioConfig.maxLossPerTrade.toString()) }
    var maxOrderInput by remember(uiState.portfolioConfig.maxOrderDollars) { mutableStateOf(uiState.portfolioConfig.maxOrderDollars.toString()) }
    var bufferInput by remember(uiState.portfolioConfig.cashBuffer) { mutableStateOf(uiState.portfolioConfig.cashBuffer.toString()) }
    var minRrInput by remember(uiState.portfolioConfig.minRewardRisk) { mutableStateOf(uiState.portfolioConfig.minRewardRisk.toString()) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Spacer(modifier = Modifier.height(4.dp)) }

        // 1. NYSE Session Clock & 2026-2027 Holiday/Early-Close Calendar (Port of trader-alerts/alerts.py)
        item {
            val status = uiState.nyseSessionStatus
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SlateSurface)
                    .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                    .padding(14.dp)
                    .testTag("nyse_calendar_card")
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Schedule,
                                contentDescription = "NYSE Clock",
                                tint = CyanAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "NYSE SESSION CLOCK & CALENDAR (alerts.py)",
                                style = MaterialTheme.typography.labelLarge,
                                color = CyanAccent
                            )
                        }
                        StatusPill(
                            text = status.currentTimeEt,
                            bgColor = CyanAccent.copy(alpha = 0.2f),
                            textColor = CyanAccent
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "${status.sessionState} • Date: ${status.currentDateEt} (Close: ${status.closeTimeEt})",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = status.detailNote,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Upcoming NYSE Holidays & 13:00 ET Early Closes (2026–2027):",
                        style = MaterialTheme.typography.labelMedium,
                        color = AmberWarning
                    )
                    AlertsAndIntelEngine.NYSE_EARLY_CLOSES.entries.take(3).forEach { (date, desc) ->
                        Text(
                            text = "• $date: $desc",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                    }
                }
            }
        }

        // 2. Price, Stop, Target & Opening Bell Alerts Manager (Port of trader-alerts/alerts.py)
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SlateSurface)
                    .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                    .padding(14.dp)
                    .testTag("create_alert_card")
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.NotificationsActive,
                            contentDescription = "Alerts",
                            tint = AmberWarning,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "CREATE PRICE, STOP, TARGET OR BELL ALERT",
                            style = MaterialTheme.typography.labelLarge,
                            color = AmberWarning
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("above", "below", "target", "stop", "pct_move", "opening_bell").forEach { kind ->
                            FilterChip(
                                selected = alertKind == kind,
                                onClick = { alertKind = kind },
                                label = { Text(kind) }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = alertSymbol,
                            onValueChange = { alertSymbol = it },
                            label = { Text("Symbol") },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = alertThreshold,
                            onValueChange = { alertThreshold = it },
                            label = { Text("Price / %") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = alertNote,
                            onValueChange = { alertNote = it },
                            label = { Text("Note") },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                        Button(
                            onClick = {
                                val thresh = alertThreshold.toDoubleOrNull() ?: 0.0
                                if (alertSymbol.isNotBlank()) {
                                    onAddAlert(alertSymbol, alertKind, thresh, alertNote)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = CyanAccent),
                            modifier = Modifier.testTag("add_alert_button")
                        ) {
                            Text("Arm Alert")
                        }
                    }
                }
            }
        }

        // Active Alerts Evaluation List
        items(uiState.alerts, key = { it.id }) { rule ->
            val quote = uiState.quotes.find { it.symbol.equals(rule.symbol, ignoreCase = true) }
            val (fired, statusDetail) = AlertsAndIntelEngine.evaluateAlertRule(rule, quote)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(ElevatedCardBg)
                    .border(1.dp, if (fired) EmeraldBull else BorderSubtle, RoundedCornerShape(10.dp))
                    .padding(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "${rule.symbol} • ${rule.kind.uppercase()} $${rule.threshold}",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            StatusPill(
                                text = if (fired) "FIRE" else "ARMED",
                                bgColor = if (fired) EmeraldBull.copy(alpha = 0.2f) else AmberWarning.copy(alpha = 0.18f),
                                textColor = if (fired) EmeraldBull else AmberWarning
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = statusDetail,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (fired) EmeraldBull else TextSecondary
                        )
                        if (rule.note.isNotBlank()) {
                            Text(
                                text = "Note: ${rule.note}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                        }
                    }

                    IconButton(onClick = { onRemoveAlert(rule.id) }) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Delete Alert",
                            tint = CoralBear
                        )
                    }
                }
            }
        }

        // 3. Portfolio & Budget Risk Guardrail Configurator (Synced to Firestore)
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SlateSurface)
                    .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                    .padding(14.dp)
                    .testTag("budget_config_card")
            ) {
                Column {
                    Text(
                        text = "PORTFOLIO & BUDGET RISK CONFIG (config.example.json)",
                        style = MaterialTheme.typography.labelLarge,
                        color = CyanAccent
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = budgetInput,
                            onValueChange = { budgetInput = it },
                            label = { Text("Budget ($)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = maxLossInput,
                            onValueChange = { maxLossInput = it },
                            label = { Text("Max Loss/Trade ($)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = maxOrderInput,
                            onValueChange = { maxOrderInput = it },
                            label = { Text("Max Order ($)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = bufferInput,
                            onValueChange = { bufferInput = it },
                            label = { Text("Cash Buffer ($)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = minRrInput,
                            onValueChange = { minRrInput = it },
                            label = { Text("Min R:R") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Button(
                        onClick = {
                            onUpdateBudgetConfig(
                                budgetInput.toDoubleOrNull() ?: 5000.0,
                                maxLossInput.toDoubleOrNull() ?: 50.0,
                                maxOrderInput.toDoubleOrNull() ?: 2500.0,
                                bufferInput.toDoubleOrNull() ?: 1000.0,
                                minRrInput.toDoubleOrNull() ?: 1.5
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldBull),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("save_budget_config_button")
                    ) {
                        Text("Save Risk Guardrails to Firestore & Recalculate Sizer")
                    }
                }
            }
        }

        // 4. Repository Audit & Original MIT License Attribution Card
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ElevatedCardBg)
                    .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                    .padding(14.dp)
                    .testTag("mit_license_audit_card")
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.VerifiedUser,
                            contentDescription = "MIT License",
                            tint = EmeraldBull,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "REPOSITORY AUDIT & ORIGINAL MIT LICENSE ATTRIBUTION",
                            style = MaterialTheme.typography.labelLarge,
                            color = EmeraldBull
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Original Source Repository: day-trader-skill (11 Python CLI modules + offline fixture suite)\n" +
                            "MIT License • Copyright (c) 2026 Jake Schincariol\n" +
                            "Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files, to deal in the Software without restriction, subject to the original MIT copyright notice.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary
                    )

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Converted & Integrated Native Android Modules:\n" +
                            "• trader-scanner/scan.py -> ScannerEngine.kt (Wilder RSI-14, 20D Breakout, Bull Flag, MA20 Reclaim, 15m ORB)\n" +
                            "• trader-entry/entry.py & trader-exit/exit.py -> SignalEngine.kt (ORB tape, cent-floor stops, R-targets, 15:55 flat_by)\n" +
                            "• trader-budget/size.py -> PositionSizerEngine.kt (4-cap exact cent floor sizer & Berkshire 13F weight allocator)\n" +
                            "• trader-risk/check.py & trader-broker/ticket.py -> RiskEngine.kt (14-point gate, SHA-256 ID, single-order 'yes' grammar)\n" +
                            "• trader-timemachine/timemachine.py -> TimeMachineEngine.kt (10,000 Monte Carlo ratio-pool session replays)\n" +
                            "• trader-analyst/facts.py, trader-news/news.py, trader-pelosi/ptr.py, trader-alerts/alerts.py -> AlertsAndIntelEngine.kt\n" +
                            "• Extended with CryptoEngine.kt (Spot & Perp Futures 1x default / 20x max leverage, fees, slippage, funding, liquidation) + Firebase Auth/Firestore + Gemini AI Logic.",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
    }
}
