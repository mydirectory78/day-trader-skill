package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.MarketDataRepository
import com.example.domain.StopRuleType
import com.example.ui.TradingUiState
import com.example.ui.components.CandlestickOrbCanvasChart
import com.example.ui.components.MonteCarloFanCanvasChart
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
fun SignalsAndTimeMachineScreen(
    uiState: TradingUiState,
    onSelectSymbol: (String) -> Unit,
    onUpdateSignalParams: (Int, StopRuleType, Double) -> Unit,
    onRunTimeMachine: (Int, Long) -> Unit,
    onSendSetupToTradeDesk: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Spacer(modifier = Modifier.height(4.dp)) }

        // Quick Symbol Picker Bar
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MarketDataRepository.SYMBOL_CATALOG.keys.forEach { sym ->
                    FilterChip(
                        selected = uiState.selectedSymbol == sym,
                        onClick = { onSelectSymbol(sym) },
                        label = { Text(sym) },
                        modifier = Modifier.testTag("signals_sym_$sym")
                    )
                }
            }
        }

        // Interactive Candlestick & 15m Opening Range Chart
        item {
            CandlestickOrbCanvasChart(
                symbol = uiState.selectedSymbol,
                bars = uiState.intraday5mBars,
                entrySignal = uiState.entrySignal,
                exitPlan = uiState.exitPlan
            )
        }

        // Entry Signal Evaluator Card (Port of trader-entry/entry.py)
        item {
            val entry = uiState.entrySignal
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SlateSurface)
                    .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                    .padding(14.dp)
                    .testTag("entry_signal_card")
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "ENTRY SIGNAL ENGINE (trader-entry/entry.py)",
                            style = MaterialTheme.typography.labelLarge,
                            color = CyanAccent
                        )
                        StatusPill(
                            text = if (entry?.triggered == true) "TRIGGERED" else "ARMED",
                            bgColor = if (entry?.triggered == true) EmeraldBull.copy(alpha = 0.2f) else AmberWarning.copy(alpha = 0.2f),
                            textColor = if (entry?.triggered == true) EmeraldBull else AmberWarning
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    if (entry != null) {
                        Text(
                            text = entry.verdict,
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            StatColumn("OR High", "$${entry.orHigh}")
                            StatColumn("OR Mid", "$${entry.orMid}")
                            StatColumn("OR Low", "$${entry.orLow}")
                            StatColumn("Trigger (+0.02)", "$${entry.triggerLevel}")
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = "5-Minute Intraday Evaluation Tape (OR -> WAIT -> TRIGGER):",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                        Spacer(modifier = Modifier.height(6.dp))

                        entry.barTape.take(12).forEach { row ->
                            val rowColor = when (row.status) {
                                "TRIGGER" -> EmeraldBull
                                "LOW_VOL" -> AmberWarning
                                "OR" -> CyanAccent
                                else -> TextSecondary
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${row.timeLabelEt} ET",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "O:${row.open} H:${row.high} L:${row.low} C:${row.close}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextSecondary
                                )
                                Text(
                                    text = row.status,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = rowColor,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        // Exit Plan & Stop-Loss Calculator Card (Port of trader-exit/exit.py)
        item {
            val exit = uiState.exitPlan
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SlateSurface)
                    .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                    .padding(14.dp)
                    .testTag("exit_plan_card")
            ) {
                Column {
                    Text(
                        text = "EXIT & STOP-LOSS PLANNER (trader-exit/exit.py)",
                        style = MaterialTheme.typography.labelLarge,
                        color = CyanAccent
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    Text("Protective Stop Rule:", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StopRuleType.entries.forEach { rule ->
                            FilterChip(
                                selected = uiState.selectedStopRule == rule,
                                onClick = { onUpdateSignalParams(uiState.orMinutes, rule, uiState.selectedTargetR) },
                                label = { Text(rule.label) }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text("R-Multiple Profit Target:", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1.0, 1.5, 2.0, 3.0).forEach { rVal ->
                            FilterChip(
                                selected = uiState.selectedTargetR == rVal,
                                onClick = { onUpdateSignalParams(uiState.orMinutes, uiState.selectedStopRule, rVal) },
                                label = { Text("${rVal}R Target") }
                            )
                        }
                    }

                    if (exit != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            StatColumn("Entry Fill", "$${exit.entryPrice}")
                            StatColumn("Stop (Floor ¢)", "$${exit.stopPrice}")
                            StatColumn("Risk / Unit", "$${exit.riskPerShare} (${exit.riskPct}%)")
                            StatColumn("${exit.targetR}R Target", "$${exit.targetPrice}")
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        val outcomeColor = when (exit.replayOutcome) {
                            "TARGET" -> EmeraldBull
                            "STOP" -> CoralBear
                            else -> AmberWarning
                        }
                        Text(
                            text = "Bar-by-Bar Session Replay: ${exit.replayOutcome} @ $${exit.replayExitPrice ?: "--"} (${exit.replayExitTimeEt ?: "--"} ET) • Realized: ${exit.replayRealizedR ?: 0.0}R (Flat-by ${exit.flatByEt} ET)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = outcomeColor,
                            fontWeight = FontWeight.SemiBold
                        )

                        exit.warnings.forEach { warning ->
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "⚠ $warning",
                                style = MaterialTheme.typography.labelMedium,
                                color = AmberWarning
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = onSendSetupToTradeDesk,
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldBull),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("send_setup_to_trade_desk_button")
                        ) {
                            Text("Size & Verify 14-Point Risk Check in Trade Desk ->")
                        }
                    }
                }
            }
        }

        // Backtesting / Time Machine Monte Carlo Engine (Port of trader-timemachine/timemachine.py)
        item {
            val tm = uiState.timeMachineResult
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SlateSurface)
                    .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                    .padding(14.dp)
                    .testTag("time_machine_card")
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "TIME MACHINE MONTE CARLO (timemachine.py)",
                            style = MaterialTheme.typography.labelLarge,
                            color = CyanAccent
                        )
                        Text(
                            text = "${uiState.timeMachineTrials} Trials",
                            style = MaterialTheme.typography.labelMedium,
                            color = AmberWarning
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(1000, 2500, 5000, 10000).forEach { count ->
                            FilterChip(
                                selected = uiState.timeMachineTrials == count,
                                onClick = { onRunTimeMachine(count, uiState.timeMachineSeed) },
                                label = { Text("$count Replays") },
                                modifier = Modifier.testTag("tm_trials_$count")
                            )
                        }
                    }

                    if (uiState.isRunningTimeMachine) {
                        Spacer(modifier = Modifier.height(8.dp))
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = CyanAccent)
                    }

                    if (tm != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        MonteCarloFanCanvasChart(result = tm)

                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = tm.verdictSummary,
                            style = MaterialTheme.typography.titleMedium,
                            color = when (tm.verdict) {
                                "FAVORABLE" -> EmeraldBull
                                "MARGINAL" -> AmberWarning
                                else -> CoralBear
                            }
                        )

                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            StatColumn("Target Hit %", "${tm.targetHitProb}%")
                            StatColumn("Stop Hit %", "${tm.stopHitProb}%")
                            StatColumn("15:55 Close %", "${tm.closeExitProb}%")
                            StatColumn("Expected E[R]", "${if (tm.expectedR >= 0) "+" else ""}${tm.expectedR}R")
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Simulated Final Close Price Distribution (${tm.trials} Paths):",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                        Spacer(modifier = Modifier.height(6.dp))

                        tm.finalCloseHistogram.forEach { bucket ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "$${bucket.rangeLow}–$${bucket.rangeHigh}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextSecondary,
                                    modifier = Modifier.width(120.dp)
                                )
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(10.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(ElevatedCardBg)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth((bucket.fraction.toFloat() / 30f).coerceIn(0.03f, 1f))
                                            .height(10.dp)
                                            .background(CyanAccent)
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "${bucket.fraction}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextPrimary,
                                    modifier = Modifier.width(46.dp)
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
private fun StatColumn(label: String, value: String) {
    Column {
        Text(text = label, style = MaterialTheme.typography.labelMedium, color = TextSecondary)
        Spacer(modifier = Modifier.height(2.dp))
        Text(text = value, style = MaterialTheme.typography.labelLarge, color = TextPrimary)
    }
}
