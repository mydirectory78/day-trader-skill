package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.AlertsAndIntelEngine
import com.example.domain.DataFeedMode
import com.example.domain.EntrySignalResult
import com.example.domain.ExitPlanResult
import com.example.domain.FanWaypoint
import com.example.domain.OhlcvBar
import com.example.domain.TimeMachineResult
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CoralBear
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.ElevatedCardBg
import com.example.ui.theme.EmeraldBull
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.PurpleFutures
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.max
import kotlin.math.min

/**
 * Persistent top safety & data provenance bar required by NOVA TRADE AI safety rules:
 * - Paper Trading ON by default; Live Trading locked OFF by default.
 * - Explicitly displays market data source and whether feed is LIVE, DELAYED, or SIMULATED.
 * - Displays live NYSE Session Clock.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SafetyAndDataHeaderBar(
    feedMode: DataFeedMode,
    dataSource: String,
    nyseStatus: AlertsAndIntelEngine.NyseSessionStatus,
    preferLiveNetwork: Boolean,
    onToggleLiveNetwork: (Boolean) -> Unit,
    onRefresh: () -> Unit
) {
    Surface(
        color = SlateSurface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, BorderSubtle)
            .testTag("safety_header_bar")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = "Safety Shield",
                        tint = EmeraldBull,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "NOVA TRADE AI",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    StatusPill(
                        text = "PAPER ON • LIVE OFF",
                        bgColor = AmberWarning.copy(alpha = 0.16f),
                        textColor = AmberWarning
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    val feedColor = when (feedMode) {
                        DataFeedMode.LIVE -> EmeraldBull
                        DataFeedMode.DELAYED -> CyanAccent
                        DataFeedMode.SIMULATED -> AmberWarning
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(feedColor.copy(alpha = 0.16f))
                            .border(1.dp, feedColor.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                            .clickable { onToggleLiveNetwork(!preferLiveNetwork) }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .testTag("data_feed_mode_toggle")
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(feedColor)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = feedMode.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = feedColor,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    IconButton(
                        onClick = onRefresh,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("refresh_market_data_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh Market Data",
                            tint = CyanAccent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "Source: $dataSource",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
                Text(
                    text = "${nyseStatus.currentTimeEt} • ${nyseStatus.sessionState}",
                    style = MaterialTheme.typography.labelMedium,
                    color = CyanAccent
                )
            }
        }
    }
}

@Composable
fun StatusPill(
    text: String,
    bgColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = textColor,
            fontWeight = FontWeight.Bold
        )
    }
}

/**
 * Interactive 5m OHLC Candlestick Chart with shaded 15m Opening Range (`OR High`, `OR Mid`, `OR Low`),
 * Entry Trigger line, Protective Stop line, and R-Multiple Target line.
 */
@Composable
fun CandlestickOrbCanvasChart(
    symbol: String,
    bars: List<OhlcvBar>,
    entrySignal: EntrySignalResult?,
    exitPlan: ExitPlanResult?,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(ElevatedCardBg)
            .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "$symbol • 5m Intraday & 15m Opening Range (ORB)",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            if (entrySignal != null) {
                StatusPill(
                    text = if (entrySignal.triggered) "ORB TRIGGERED @ ${entrySignal.triggerTimeEt}" else "WATCHING ORB",
                    bgColor = if (entrySignal.triggered) EmeraldBull.copy(alpha = 0.18f) else CyanAccent.copy(alpha = 0.18f),
                    textColor = if (entrySignal.triggered) EmeraldBull else CyanAccent
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (bars.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("Loading 5-minute OHLCV series...", color = TextSecondary)
            }
        } else {
            val allLows = bars.map { it.low }.toMutableList()
            val allHighs = bars.map { it.high }.toMutableList()
            exitPlan?.let {
                allLows.add(it.stopPrice)
                allHighs.add(it.targetPrice)
            }
            val minPrice = (allLows.minOrNull() ?: 100.0) * 0.997
            val maxPrice = max((allHighs.maxOrNull() ?: 110.0) * 1.003, minPrice + 0.5)
            val priceSpan = (maxPrice - minPrice).coerceAtLeast(0.01)

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .testTag("candlestick_orb_canvas")
            ) {
                val w = size.width
                val h = size.height
                val priceToY: (Double) -> Float = { p ->
                    (h - (((p - minPrice) / priceSpan) * h)).toFloat().coerceIn(0f, h)
                }

                // Draw horizontal grid lines
                for (i in 1..3) {
                    val y = h * (i / 4f)
                    drawLine(
                        color = BorderSubtle.copy(alpha = 0.6f),
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1f
                    )
                }

                // Draw shaded Opening Range box
                if (entrySignal != null && entrySignal.orHigh > 0.0) {
                    val yOrHigh = priceToY(entrySignal.orHigh)
                    val yOrLow = priceToY(entrySignal.orLow)
                    val yOrMid = priceToY(entrySignal.orMid)
                    drawRect(
                        color = CyanAccent.copy(alpha = 0.10f),
                        topLeft = Offset(0f, min(yOrHigh, yOrLow)),
                        size = Size(w, kotlin.math.abs(yOrLow - yOrHigh).coerceAtLeast(2f))
                    )
                    // OR High line
                    drawLine(
                        color = CyanAccent,
                        start = Offset(0f, yOrHigh),
                        end = Offset(w, yOrHigh),
                        strokeWidth = 2f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
                    )
                    // OR Mid line
                    drawLine(
                        color = AmberWarning.copy(alpha = 0.8f),
                        start = Offset(0f, yOrMid),
                        end = Offset(w, yOrMid),
                        strokeWidth = 1.5f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
                    )
                }

                // Draw Target and Stop lines
                if (exitPlan != null) {
                    val yTarget = priceToY(exitPlan.targetPrice)
                    val yStop = priceToY(exitPlan.stopPrice)
                    drawLine(
                        color = EmeraldBull,
                        start = Offset(0f, yTarget),
                        end = Offset(w, yTarget),
                        strokeWidth = 2.5f
                    )
                    drawLine(
                        color = CoralBear,
                        start = Offset(0f, yStop),
                        end = Offset(w, yStop),
                        strokeWidth = 2.5f
                    )
                }

                // Draw Candlesticks
                val count = bars.size
                val slotWidth = w / count.toFloat()
                val bodyWidth = (slotWidth * 0.62f).coerceAtLeast(3f)

                bars.forEachIndexed { idx, bar ->
                    val cx = (idx + 0.5f) * slotWidth
                    val isBull = bar.close >= bar.open
                    val color = if (isBull) EmeraldBull else CoralBear

                    val yHigh = priceToY(bar.high)
                    val yLow = priceToY(bar.low)
                    val yOpen = priceToY(bar.open)
                    val yClose = priceToY(bar.close)

                    // Wick
                    drawLine(
                        color = color,
                        start = Offset(cx, yHigh),
                        end = Offset(cx, yLow),
                        strokeWidth = 2f
                    )
                    // Body
                    val top = min(yOpen, yClose)
                    val bottom = max(yOpen, yClose)
                    drawRect(
                        color = color,
                        topLeft = Offset(cx - bodyWidth / 2f, top),
                        size = Size(bodyWidth, (bottom - top).coerceAtLeast(2.5f))
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Legend row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "OR High: $${entrySignal?.orHigh ?: "--"}",
                    style = MaterialTheme.typography.labelMedium,
                    color = CyanAccent
                )
                Text(
                    text = "Stop: $${exitPlan?.stopPrice ?: "--"}",
                    style = MaterialTheme.typography.labelMedium,
                    color = CoralBear
                )
                Text(
                    text = "Target (${exitPlan?.targetR ?: 1.0}R): $${exitPlan?.targetPrice ?: "--"}",
                    style = MaterialTheme.typography.labelMedium,
                    color = EmeraldBull
                )
            }
        }
    }
}

/**
 * Interactive Time Machine Monte Carlo Percentile Fan Chart (`p5..p95`, `p25..p75`, `p50` median,
 * and actual price trajectory) ported from `trader-timemachine/timemachine.py`.
 */
@Composable
fun MonteCarloFanCanvasChart(
    result: TimeMachineResult,
    modifier: Modifier = Modifier
) {
    val waypoints = result.fanWaypoints
    if (waypoints.size < 2) return

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(ElevatedCardBg)
            .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Monte Carlo Fan (${result.trials} Replays • Seed ${result.seed})",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            val verdictColor = when (result.verdict) {
                "FAVORABLE" -> EmeraldBull
                "MARGINAL" -> AmberWarning
                else -> CoralBear
            }
            StatusPill(
                text = result.verdict,
                bgColor = verdictColor.copy(alpha = 0.18f),
                textColor = verdictColor
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        val minP = min(waypoints.minOf { it.p5 }, result.stopPrice) * 0.997
        val maxP = max(waypoints.maxOf { it.p95 }, result.targetPrice) * 1.003
        val span = (maxP - minP).coerceAtLeast(0.1)

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(190.dp)
                .testTag("monte_carlo_fan_canvas")
        ) {
            val w = size.width
            val h = size.height
            val n = waypoints.size
            val xAt: (Int) -> Float = { i -> (i.toFloat() / (n - 1).coerceAtLeast(1)) * w }
            val yAt: (Double) -> Float = { p ->
                (h - (((p - minP) / span) * h)).toFloat().coerceIn(0f, h)
            }

            // Outer p10-p90 fan band
            val outerBand = Path().apply {
                moveTo(xAt(0), yAt(waypoints[0].p90))
                for (i in 1 until n) lineTo(xAt(i), yAt(waypoints[i].p90))
                for (i in (n - 1) downTo 0) lineTo(xAt(i), yAt(waypoints[i].p10))
                close()
            }
            drawPath(outerBand, color = CyanAccent.copy(alpha = 0.14f))

            // Inner p25-p75 IQR fan band
            val innerBand = Path().apply {
                moveTo(xAt(0), yAt(waypoints[0].p75))
                for (i in 1 until n) lineTo(xAt(i), yAt(waypoints[i].p75))
                for (i in (n - 1) downTo 0) lineTo(xAt(i), yAt(waypoints[i].p25))
                close()
            }
            drawPath(innerBand, color = CyanAccent.copy(alpha = 0.28f))

            // Target & Stop lines
            val yTarget = yAt(result.targetPrice)
            val yStop = yAt(result.stopPrice)
            drawLine(
                color = EmeraldBull,
                start = Offset(0f, yTarget),
                end = Offset(w, yTarget),
                strokeWidth = 2f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
            )
            drawLine(
                color = CoralBear,
                start = Offset(0f, yStop),
                end = Offset(w, yStop),
                strokeWidth = 2f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
            )

            // Median p50 trajectory
            val medianPath = Path().apply {
                moveTo(xAt(0), yAt(waypoints[0].p50))
                for (i in 1 until n) lineTo(xAt(i), yAt(waypoints[i].p50))
            }
            drawPath(medianPath, color = CyanAccent, style = Stroke(width = 3f))

            // Actual session overlay trajectory
            val actualPoints = waypoints.mapIndexedNotNull { idx, wp ->
                wp.actualPrice?.let { Offset(xAt(idx), yAt(it)) }
            }
            if (actualPoints.size >= 2) {
                val actualPath = Path().apply {
                    moveTo(actualPoints.first().x, actualPoints.first().y)
                    for (pt in actualPoints.drop(1)) lineTo(pt.x, pt.y)
                }
                drawPath(actualPath, color = AmberWarning, style = Stroke(width = 3.5f))
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Cyan Band: p10–p90 / p25–p75", style = MaterialTheme.typography.labelMedium, color = CyanAccent)
            Text("Amber Line: Actual Session Path", style = MaterialTheme.typography.labelMedium, color = AmberWarning)
        }
    }
}
