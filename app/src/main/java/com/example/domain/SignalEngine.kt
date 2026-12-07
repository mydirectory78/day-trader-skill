package com.example.domain

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Direct Kotlin port of `trader-entry/entry.py` and `trader-exit/exit.py`
 * (MIT License, Copyright (c) 2026 Jake Schincariol).
 */
object SignalEngine {

    /**
     * Port of `evaluate_orb` in `trader-entry/entry.py`.
     * Computes the N-minute Opening Range from 5m bars, evaluates every subsequent bar against
     * `trigger = orHigh + breakoutBuffer` and `bar.volume >= volumeMinMultiplier * avgBarVolume`,
     * and returns the complete bar-by-bar status tape.
     */
    fun evaluateOrbEntry(
        symbol: String,
        bars5m: List<OhlcvBar>,
        orMinutes: Int = 15,
        breakoutBuffer: Double = 0.02,
        volumeMinMultiplier: Double = 1.2,
        lastEntryTimeEt: String = "15:30"
    ): EntrySignalResult {
        val orBarCount = (orMinutes / 5).coerceAtLeast(1)
        if (bars5m.size <= orBarCount) {
            return EntrySignalResult(
                symbol = symbol,
                ruleName = "orb",
                orMinutes = orMinutes,
                orHigh = 0.0,
                orLow = 0.0,
                orMid = 0.0,
                orRange = 0.0,
                triggerLevel = 0.0,
                breakoutBuffer = breakoutBuffer,
                volumeMinMultiplier = volumeMinMultiplier,
                avgBarVolume = 0.0,
                triggered = false,
                triggerTimeEt = null,
                triggerFillPrice = null,
                triggerVolumeRatio = null,
                verdict = "INSUFFICIENT BARS FOR OPENING RANGE",
                barTape = emptyList()
            )
        }

        val orBars = bars5m.take(orBarCount)
        val orHigh = roundCents(orBars.maxOf { it.high })
        val orLow = roundCents(orBars.minOf { it.low })
        val orRange = roundCents(orHigh - orLow)
        val orMid = roundCents((orHigh + orLow) / 2.0)
        val triggerLevel = roundCents(orHigh + breakoutBuffer)
        val avgBarVolume = bars5m.map { it.volume }.average().coerceAtLeast(1.0)
        val minRequiredVolume = avgBarVolume * volumeMinMultiplier

        var triggered = false
        var triggerTimeEt: String? = null
        var triggerFillPrice: Double? = null
        var triggerVolumeRatio: Double? = null
        val tape = mutableListOf<EntryBarTapeRow>()

        bars5m.forEachIndexed { index, bar ->
            val status = when {
                index < orBarCount -> "OR"
                triggered -> "POST"
                bar.timeLabelEt > lastEntryTimeEt -> "LATE"
                bar.high >= triggerLevel && bar.volume >= minRequiredVolume -> {
                    triggered = true
                    triggerTimeEt = bar.timeLabelEt
                    triggerFillPrice = roundCents(max(triggerLevel, bar.open))
                    triggerVolumeRatio = roundCents(bar.volume / avgBarVolume)
                    "TRIGGER"
                }
                bar.high >= triggerLevel && bar.volume < minRequiredVolume -> "LOW_VOL"
                else -> "WAIT"
            }
            tape.add(
                EntryBarTapeRow(
                    timeLabelEt = bar.timeLabelEt,
                    open = roundCents(bar.open),
                    high = roundCents(bar.high),
                    low = roundCents(bar.low),
                    close = roundCents(bar.close),
                    volume = bar.volume,
                    status = status
                )
            )
        }

        val verdict = if (triggered) {
            "TRIGGERED @ $triggerTimeEt • Fill $${triggerFillPrice} (${triggerVolumeRatio}x avg vol)"
        } else {
            "ARMED • Watching breakout above $${triggerLevel} (min vol ${volumeMinMultiplier}x)"
        }

        return EntrySignalResult(
            symbol = symbol,
            ruleName = "orb",
            orMinutes = orMinutes,
            orHigh = orHigh,
            orLow = orLow,
            orMid = orMid,
            orRange = orRange,
            triggerLevel = triggerLevel,
            breakoutBuffer = breakoutBuffer,
            volumeMinMultiplier = volumeMinMultiplier,
            avgBarVolume = roundCents(avgBarVolume),
            triggered = triggered,
            triggerTimeEt = triggerTimeEt,
            triggerFillPrice = triggerFillPrice,
            triggerVolumeRatio = triggerVolumeRatio,
            verdict = verdict,
            barTape = tape
        )
    }

    /**
     * Port of `trader-exit/exit.py`:
     * Computes exact stop level rounded down to the cent (`floor_cents`), R-multiple target,
     * ATR tightness/width guardrails, and bar-by-bar intraday replay against `stop`, `target`, and `flat_by`.
     */
    fun computeExitPlan(
        symbol: String,
        entryPrice: Double,
        entryTimeEt: String = "10:15",
        stopRule: StopRuleType = StopRuleType.OR_MID,
        customStopPrice: Double? = null,
        stopPct: Double = 1.5,
        atrMult: Double = 1.5,
        targetR: Double = 1.0,
        flatByEt: String = "15:55",
        bars5m: List<OhlcvBar>,
        orMinutes: Int = 15
    ): ExitPlanResult {
        val orCount = (orMinutes / 5).coerceAtLeast(1)
        val orBars = if (bars5m.size >= orCount) bars5m.take(orCount) else bars5m
        val orHigh = if (orBars.isNotEmpty()) orBars.maxOf { it.high } else entryPrice * 1.01
        val orLow = if (orBars.isNotEmpty()) orBars.minOf { it.low } else entryPrice * 0.98
        val orMid = (orHigh + orLow) / 2.0
        val atr14 = ScannerEngine.computeAtr14(bars5m, 14).coerceAtLeast(entryPrice * 0.004)

        val rawStop = when (stopRule) {
            StopRuleType.OR_MID -> orMid
            StopRuleType.OR_LOW -> orLow
            StopRuleType.ATR_14 -> entryPrice - (atrMult * atr14)
            StopRuleType.PCT -> entryPrice * (1.0 - (stopPct / 100.0))
            StopRuleType.PRICE -> customStopPrice ?: (entryPrice * 0.985)
        }

        // Exact floor-to-cent rule from exit.py
        val stopPrice = floorCents(rawStop).coerceAtMost(roundCents(entryPrice - 0.01))
        val riskPerShare = roundCents((entryPrice - stopPrice).coerceAtLeast(0.01))
        val riskPct = roundCents((riskPerShare / entryPrice) * 100.0)
        val rewardPerShare = roundCents(riskPerShare * targetR)
        val targetPrice = roundCents(entryPrice + rewardPerShare)
        val rr = roundCents(rewardPerShare / riskPerShare)

        val warnings = mutableListOf<String>()
        if (riskPerShare < 0.3 * atr14) {
            warnings.add("Tight stop warning: Risk ($${riskPerShare}/sh) is under 0.3x ATR-14 ($${roundCents(atr14)}), vulnerable to normal bar noise.")
        }
        if (riskPct > 4.0) {
            warnings.add("Wide stop warning: Stop distance is ${riskPct}% below entry (> 4.0% threshold).")
        }
        if (targetR < 1.0) {
            warnings.add("Sub-1R target warning: Reward:Risk is ${rr}:1 (< 1.0R).")
        }

        // Replay bars after entryTimeEt
        var replayOutcome = "OPEN"
        var replayExitPrice: Double? = null
        var replayExitTimeEt: String? = null
        var replayRealizedR: Double? = null

        val postEntryBars = bars5m.filter { it.timeLabelEt > entryTimeEt }
        for (bar in postEntryBars) {
            // In exit.py, if both stop and target hit in the same bar, conservative assumption checks stop first
            if (bar.low <= stopPrice) {
                replayOutcome = "STOP"
                replayExitPrice = stopPrice
                replayExitTimeEt = bar.timeLabelEt
                replayRealizedR = -1.0
                break
            }
            if (bar.high >= targetPrice) {
                replayOutcome = "TARGET"
                replayExitPrice = targetPrice
                replayExitTimeEt = bar.timeLabelEt
                replayRealizedR = roundCents(targetR)
                break
            }
            if (bar.timeLabelEt >= flatByEt) {
                replayOutcome = "FLAT_BY"
                replayExitPrice = roundCents(bar.close)
                replayExitTimeEt = bar.timeLabelEt
                replayRealizedR = roundCents((bar.close - entryPrice) / riskPerShare)
                break
            }
        }

        if (replayOutcome == "OPEN" && postEntryBars.isNotEmpty()) {
            val lastBar = postEntryBars.last()
            replayOutcome = "FLAT_BY"
            replayExitPrice = roundCents(lastBar.close)
            replayExitTimeEt = lastBar.timeLabelEt
            replayRealizedR = roundCents((lastBar.close - entryPrice) / riskPerShare)
        }

        return ExitPlanResult(
            symbol = symbol,
            entryPrice = roundCents(entryPrice),
            stopRule = stopRule,
            stopPrice = stopPrice,
            riskPerShare = riskPerShare,
            riskPct = riskPct,
            targetR = roundCents(targetR),
            targetPrice = targetPrice,
            rewardPerShare = rewardPerShare,
            rewardRiskRatio = rr,
            atr14 = roundCents(atr14),
            flatByEt = flatByEt,
            warnings = warnings,
            replayOutcome = replayOutcome,
            replayExitPrice = replayExitPrice,
            replayExitTimeEt = replayExitTimeEt,
            replayRealizedR = replayRealizedR
        )
    }

    private fun roundCents(value: Double): Double = (value * 100.0).roundToInt() / 100.0
    private fun floorCents(value: Double): Double = floor(value * 100.0 + 1e-9) / 100.0
}
