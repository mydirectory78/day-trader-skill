package com.example.domain

import java.util.Random
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Direct Kotlin port of `trader-timemachine/timemachine.py`
 * (MIT License, Copyright (c) 2026 Jake Schincariol).
 * Runs up to 10,000 Monte Carlo session replays by sampling time-of-day bar-to-bar return ratios
 * from prior 5-minute sessions and evaluating Opening-Range Breakout (ORB) rules on every path.
 */
object TimeMachineEngine {

    private data class BarRatioSample(
        val rOpen: Double,  // open / prev_close
        val rHigh: Double,  // high / open
        val rLow: Double,   // low / open
        val rClose: Double  // close / open
    )

    /**
     * Runs the Time Machine Monte Carlo simulation and historical session replay.
     * Default trials: 2,500 for instant UI responsiveness, configurable up to 10,000 trials.
     */
    fun runMonteCarloOrbBacktest(
        symbol: String,
        targetDateLabel: String,
        targetSessionBars: List<OhlcvBar>,
        historicalSessions: List<List<OhlcvBar>>,
        trials: Int = 2500,
        seed: Long = 19L,
        orMinutes: Int = 15,
        targetR: Double = 1.0
    ): TimeMachineResult {
        val orBarCount = (orMinutes / 5).coerceAtLeast(1)
        val sessionLength = targetSessionBars.size.coerceAtLeast(orBarCount + 2)

        val orBars = targetSessionBars.take(orBarCount)
        val orHigh = if (orBars.isNotEmpty()) roundCents(orBars.maxOf { it.high }) else 362.18
        val orLow = if (orBars.isNotEmpty()) roundCents(orBars.minOf { it.low }) else 354.47
        val orMid = floorCents((orHigh + orLow) / 2.0)

        // Entry trigger as in TSLA Oct 19, 2026 fixture or ORHigh + breakout buffer
        val entrySignal = SignalEngine.evaluateOrbEntry(
            symbol = symbol,
            bars5m = targetSessionBars,
            orMinutes = orMinutes,
            breakoutBuffer = 0.02,
            volumeMinMultiplier = 1.15
        )
        val entryPrice = entrySignal.triggerFillPrice ?: roundCents(orHigh + 0.02)
        val stopPrice = orMid.coerceAtMost(roundCents(entryPrice - 0.50))
        val riskPerShare = roundCents((entryPrice - stopPrice).coerceAtLeast(0.10))
        val targetPrice = roundCents(entryPrice + targetR * riskPerShare)

        // Build per-slot time-of-day ratio pools from historical sessions
        val slotPools = Array(sessionLength) { mutableListOf<BarRatioSample>() }
        val trainingSessions = if (historicalSessions.isNotEmpty()) historicalSessions else listOf(targetSessionBars)

        for (session in trainingSessions) {
            for (slot in 1 until min(session.size, sessionLength)) {
                val prevClose = session[slot - 1].close.coerceAtLeast(0.01)
                val bar = session[slot]
                val open = bar.open.coerceAtLeast(0.01)
                slotPools[slot].add(
                    BarRatioSample(
                        rOpen = (open / prevClose).coerceIn(0.96, 1.04),
                        rHigh = (bar.high / open).coerceIn(1.0, 1.04),
                        rLow = (bar.low / open).coerceIn(0.96, 1.0),
                        rClose = (bar.close / open).coerceIn(0.96, 1.04)
                    )
                )
            }
        }

        // Ensure every slot has a fallback pool if training sessions were shorter
        val allSamples = slotPools.flatMap { it }.ifEmpty {
            listOf(
                BarRatioSample(1.0002, 1.0045, 0.9960, 1.0010),
                BarRatioSample(0.9998, 1.0030, 0.9950, 0.9985),
                BarRatioSample(1.0005, 1.0060, 0.9975, 1.0025),
                BarRatioSample(0.9995, 1.0020, 0.9935, 0.9970)
            )
        }
        for (slot in 1 until sessionLength) {
            if (slotPools[slot].isEmpty()) {
                slotPools[slot].addAll(allSamples)
            }
        }

        val rng = Random(seed)
        val safeTrials = trials.coerceIn(100, 10000)

        var targetHits = 0
        var stopHits = 0
        var closeExits = 0
        var totalRealizedR = 0.0

        val slotCloseMatrix = Array(sessionLength) { DoubleArray(safeTrials) }
        val finalCloses = DoubleArray(safeTrials)

        // Anchor the first `orBarCount` slots to actual Opening Range bars
        for (t in 0 until safeTrials) {
            for (slot in 0 until min(orBarCount, targetSessionBars.size)) {
                slotCloseMatrix[slot][t] = targetSessionBars[slot].close
            }
        }

        val startSlot = min(orBarCount, sessionLength - 1)
        val anchorClose = if (targetSessionBars.size >= orBarCount) {
            targetSessionBars[orBarCount - 1].close
        } else {
            entryPrice
        }

        for (t in 0 until safeTrials) {
            var prevClose = anchorClose
            var outcomeFound = false

            for (slot in startSlot until sessionLength) {
                val pool = slotPools[slot]
                val sample = pool[rng.nextInt(pool.size)]
                val simOpen = prevClose * sample.rOpen
                val simHigh = max(simOpen * sample.rHigh, simOpen)
                val simLow = min(simOpen * sample.rLow, simOpen)
                val simClose = (simOpen * sample.rClose).coerceIn(simLow, simHigh)

                slotCloseMatrix[slot][t] = simClose
                prevClose = simClose

                if (!outcomeFound) {
                    if (simLow <= stopPrice) {
                        stopHits++
                        totalRealizedR -= 1.0
                        outcomeFound = true
                    } else if (simHigh >= targetPrice) {
                        targetHits++
                        totalRealizedR += targetR
                        outcomeFound = true
                    }
                }
            }

            finalCloses[t] = prevClose
            if (!outcomeFound) {
                closeExits++
                totalRealizedR += ((prevClose - entryPrice) / riskPerShare)
            }
        }

        val targetProb = roundCents((targetHits.toDouble() / safeTrials) * 100.0)
        val stopProb = roundCents((stopHits.toDouble() / safeTrials) * 100.0)
        val closeProb = roundCents((closeExits.toDouble() / safeTrials) * 100.0)
        val expectedR = roundCents(totalRealizedR / safeTrials)

        // Break-even win rate for given targetR: 1 / (1 + targetR)
        val breakEvenWinRate = roundCents((1.0 / (1.0 + targetR)) * 100.0)
        val resolvedHits = (targetHits + stopHits).coerceAtLeast(1)
        val directionalWinRate = roundCents((targetHits.toDouble() / resolvedHits) * 100.0)
        val edgePct = roundCents(directionalWinRate - breakEvenWinRate)

        val verdict = when {
            edgePct >= 2.0 && expectedR > 0.0 -> "FAVORABLE"
            edgePct >= -2.5 -> "MARGINAL"
            else -> "UNFAVORABLE"
        }

        val verdictSummary = "Directional Win Rate ${directionalWinRate}% vs ${breakEvenWinRate}% break-even " +
            "(${if (edgePct >= 0) "+" else ""}${edgePct}% edge • E[R] = ${if (expectedR >= 0) "+" else ""}${expectedR}R)"

        // Build percentile fan waypoints across the session
        val waypoints = mutableListOf<FanWaypoint>()
        val stride = max(1, sessionLength / 16)
        for (slot in 0 until sessionLength) {
            if (slot == 0 || slot == orBarCount - 1 || slot == sessionLength - 1 || slot % stride == 0) {
                val sorted = slotCloseMatrix[slot].sortedArray()
                val label = targetSessionBars.getOrNull(slot)?.timeLabelEt ?: "Bar $slot"
                val actual = targetSessionBars.getOrNull(slot)?.close
                waypoints.add(
                    FanWaypoint(
                        barIndex = slot,
                        timeLabelEt = label,
                        p5 = roundCents(percentile(sorted, 0.05)),
                        p10 = roundCents(percentile(sorted, 0.10)),
                        p25 = roundCents(percentile(sorted, 0.25)),
                        p50 = roundCents(percentile(sorted, 0.50)),
                        p75 = roundCents(percentile(sorted, 0.75)),
                        p90 = roundCents(percentile(sorted, 0.90)),
                        p95 = roundCents(percentile(sorted, 0.95)),
                        actualPrice = actual?.let { roundCents(it) }
                    )
                )
            }
        }

        // Build 12-bin final close price histogram
        val sortedFinal = finalCloses.sortedArray()
        val minP = sortedFinal.first()
        val maxP = max(sortedFinal.last(), minP + 1.0)
        val binCount = 12
        val binWidth = (maxP - minP) / binCount
        val counts = IntArray(binCount)
        for (p in sortedFinal) {
            val idx = ((p - minP) / binWidth).toInt().coerceIn(0, binCount - 1)
            counts[idx]++
        }
        val histogram = (0 until binCount).map { i ->
            PriceBucket(
                rangeLow = roundCents(minP + i * binWidth),
                rangeHigh = roundCents(minP + (i + 1) * binWidth),
                count = counts[i],
                fraction = roundCents((counts[i].toDouble() / safeTrials) * 100.0)
            )
        }

        // Actual session replay on targetSessionBars
        val exitReplay = SignalEngine.computeExitPlan(
            symbol = symbol,
            entryPrice = entryPrice,
            entryTimeEt = entrySignal.triggerTimeEt ?: "10:15",
            stopRule = StopRuleType.PRICE,
            customStopPrice = stopPrice,
            targetR = targetR,
            bars5m = targetSessionBars,
            orMinutes = orMinutes
        )
        val actualPnl = exitReplay.replayExitPrice?.let { roundCents(it - entryPrice) }

        return TimeMachineResult(
            symbol = symbol,
            targetDateLabel = targetDateLabel,
            trials = safeTrials,
            seed = seed,
            trainingDaysCount = trainingSessions.size,
            orHigh = orHigh,
            orLow = orLow,
            entryPrice = entryPrice,
            stopPrice = stopPrice,
            targetPrice = targetPrice,
            targetHitProb = targetProb,
            stopHitProb = stopProb,
            closeExitProb = closeProb,
            expectedR = expectedR,
            breakEvenWinRate = breakEvenWinRate,
            directionalWinRate = directionalWinRate,
            edgeOverBreakEven = edgePct,
            verdict = verdict,
            verdictSummary = verdictSummary,
            actualOutcome = exitReplay.replayOutcome,
            actualExitPrice = exitReplay.replayExitPrice,
            actualPnlPerShare = actualPnl,
            fanWaypoints = waypoints,
            finalCloseHistogram = histogram
        )
    }

    private fun percentile(sorted: DoubleArray, q: Double): Double {
        if (sorted.isEmpty()) return 0.0
        val pos = q * (sorted.size - 1)
        val lower = pos.toInt().coerceIn(0, sorted.size - 1)
        val upper = (lower + 1).coerceIn(0, sorted.size - 1)
        val weight = pos - lower
        return sorted[lower] * (1.0 - weight) + sorted[upper] * weight
    }

    private fun roundCents(value: Double): Double = (value * 100.0).roundToInt() / 100.0
    private fun floorCents(value: Double): Double = kotlin.math.floor(value * 100.0 + 1e-9) / 100.0
}
