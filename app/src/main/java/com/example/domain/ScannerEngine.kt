package com.example.domain

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Direct Kotlin port of `trader-scanner/scan.py` (MIT License, Copyright (c) 2026 Jake Schincariol)
 * extended with Crypto Spot and Crypto Perp Futures momentum setups.
 */
object ScannerEngine {

    private val NON_COMMON_KEYWORDS = listOf(
        "warrant", "warrants", "right", "rights", "unit", "units",
        "preferred", "depositary", "debenture", "notes", "trust", "etf", "fund"
    )

    /**
     * Port of `classify_nasdaq_row` / `classify_other_row` in `trader-scanner/scan.py`.
     * Rejects ETFs, test issues, warrants, units, rights, and multi-character symbol suffixes.
     */
    fun isEligibleCommonStock(
        symbol: String,
        securityName: String,
        isEtf: Boolean = false,
        isTestIssue: Boolean = false
    ): Boolean {
        if (isEtf || isTestIssue) return false
        val clean = symbol.trim().uppercase()
        if (clean.isEmpty() || clean.length > 5) return false
        if (!clean.all { it in 'A'..'Z' }) return false
        val lowerName = securityName.lowercase()
        if (NON_COMMON_KEYWORDS.any { lowerName.contains(it) }) return false
        return true
    }

    /**
     * Exact port of Wilder's 14-period RSI (`wilder_rsi` in `trader-scanner/scan.py`).
     */
    fun computeWilderRsi14(closes: List<Double>, period: Int = 14): Double {
        if (closes.size <= period) return 50.0
        var gains = 0.0
        var losses = 0.0
        for (i in 1..period) {
            val delta = closes[i] - closes[i - 1]
            if (delta >= 0) gains += delta else losses -= delta
        }
        var avgGain = gains / period
        var avgLoss = losses / period
        for (i in (period + 1) until closes.size) {
            val delta = closes[i] - closes[i - 1]
            val gain = if (delta > 0) delta else 0.0
            val loss = if (delta < 0) -delta else 0.0
            avgGain = ((avgGain * (period - 1)) + gain) / period
            avgLoss = ((avgLoss * (period - 1)) + loss) / period
        }
        if (avgLoss == 0.0) return 100.0
        val rs = avgGain / avgLoss
        return ((100.0 - (100.0 / (1.0 + rs))) * 100.0).roundToInt() / 100.0
    }

    /**
     * Computes 14-bar Average True Range (ATR-14).
     */
    fun computeAtr14(bars: List<OhlcvBar>, period: Int = 14): Double {
        if (bars.size < 2) return 0.0
        val trs = mutableListOf<Double>()
        for (i in 1 until bars.size) {
            val cur = bars[i]
            val prevClose = bars[i - 1].close
            val tr = maxOf(
                cur.high - cur.low,
                abs(cur.high - prevClose),
                abs(cur.low - prevClose)
            )
            trs.add(tr)
        }
        val window = if (trs.size >= period) trs.takeLast(period) else trs
        return if (window.isEmpty()) 0.0 else roundCents(window.average())
    }

    /**
     * Port of daily setup detectors (`detect_setups` in `trader-scanner/scan.py`):
     * - 20D High Breakout (`breakout`)
     * - Bull Flag Consolidation (`flag`)
     * - MA20 Reclaim (`reclaim`)
     * - Wilder RSI-14 Oversold Bounce (`oversold`)
     * Plus Crypto High-RVOL Momentum (`crypto_mom`).
     */
    fun scanDailyUniverse(
        symbolSeries: Map<String, List<OhlcvBar>>,
        symbolMetadata: Map<String, Pair<String, MarketType>>,
        dataSource: String,
        feedMode: DataFeedMode,
        requestedSetup: ScannerSetupType? = null
    ): List<ScannerCandidate> {
        val results = mutableListOf<ScannerCandidate>()

        for ((symbol, bars) in symbolSeries) {
            if (bars.size < 22) continue
            val (name, marketType) = symbolMetadata[symbol] ?: (symbol to MarketType.US_STOCK)
            val closes = bars.map { it.close }
            val vols = bars.map { it.volume }
            val latest = bars.last()
            val prev = bars[bars.size - 2]

            val changePct = if (prev.close > 0) ((latest.close - prev.close) / prev.close) * 100.0 else 0.0
            val avgVol20 = vols.dropLast(1).takeLast(20).average().coerceAtLeast(1.0)
            val rvol = roundCents(latest.volume / avgVol20)
            val rsi14 = computeWilderRsi14(closes, 14)
            val ma20 = closes.takeLast(20).average()
            val prevMa20 = closes.dropLast(1).takeLast(20).average()
            val prior20High = bars.dropLast(1).takeLast(20).maxOf { it.high }
            val atr14 = computeAtr14(bars, 14).coerceAtLeast(latest.close * 0.01)

            // 1. 20D High Breakout
            if ((requestedSetup == null || requestedSetup == ScannerSetupType.BREAKOUT_20D) &&
                latest.close >= prior20High * 0.998 && rvol >= 1.25 && changePct > 0.5
            ) {
                val trigger = roundCents(prior20High + 0.02)
                val stop = roundCents(latest.close - 1.5 * atr14)
                val target = roundCents(latest.close + 3.0 * atr14)
                val score = roundCents((rvol * 35.0) + (changePct * 4.0) + (if (latest.close > prior20High) 15.0 else 5.0))
                results.add(
                    ScannerCandidate(
                        symbol = symbol,
                        name = name,
                        marketType = marketType,
                        setupType = ScannerSetupType.BREAKOUT_20D,
                        price = roundCents(latest.close),
                        changePct = roundCents(changePct),
                        rvol = rvol,
                        rsi14 = rsi14,
                        triggerLevel = trigger,
                        stopSuggestion = stop,
                        targetSuggestion = target,
                        score = score,
                        rationale = "Clearing 20-day resistance ($prior20High) on ${rvol}x relative volume (RSI $rsi14)",
                        dataSource = dataSource,
                        feedMode = feedMode
                    )
                )
            }

            // 2. Bull Flag Consolidation
            val tenBarsAgoClose = bars[bars.size - 10].close
            val poleReturnPct = if (tenBarsAgoClose > 0) ((prior20High - tenBarsAgoClose) / tenBarsAgoClose) * 100.0 else 0.0
            val last3RangePct = ((bars.takeLast(3).maxOf { it.high } - bars.takeLast(3).minOf { it.low }) / latest.close) * 100.0
            if ((requestedSetup == null || requestedSetup == ScannerSetupType.BULL_FLAG) &&
                poleReturnPct >= 6.0 && last3RangePct <= 5.5 && latest.close >= ma20
            ) {
                val flagHigh = bars.takeLast(3).maxOf { it.high }
                val flagLow = bars.takeLast(3).minOf { it.low }
                val score = roundCents(poleReturnPct * 3.5 + (6.0 - last3RangePct) * 6.0 + rvol * 10.0)
                results.add(
                    ScannerCandidate(
                        symbol = symbol,
                        name = name,
                        marketType = marketType,
                        setupType = ScannerSetupType.BULL_FLAG,
                        price = roundCents(latest.close),
                        changePct = roundCents(changePct),
                        rvol = rvol,
                        rsi14 = rsi14,
                        triggerLevel = roundCents(flagHigh + 0.02),
                        stopSuggestion = roundCents(flagLow),
                        targetSuggestion = roundCents(flagHigh + (flagHigh - flagLow) * 2.0),
                        score = score,
                        rationale = "+${roundCents(poleReturnPct)}% impulse pole consolidating in tight ${roundCents(last3RangePct)}% 3-bar flag above MA20",
                        dataSource = dataSource,
                        feedMode = feedMode
                    )
                )
            }

            // 3. Reclaim MA20
            if ((requestedSetup == null || requestedSetup == ScannerSetupType.RECLAIM_MA20) &&
                prev.close < prevMa20 && latest.close > ma20 && rvol >= 1.1
            ) {
                val stop = roundCents(min(latest.low, ma20 * 0.985))
                val risk = (latest.close - stop).coerceAtLeast(0.05)
                results.add(
                    ScannerCandidate(
                        symbol = symbol,
                        name = name,
                        marketType = marketType,
                        setupType = ScannerSetupType.RECLAIM_MA20,
                        price = roundCents(latest.close),
                        changePct = roundCents(changePct),
                        rvol = rvol,
                        rsi14 = rsi14,
                        triggerLevel = roundCents(latest.high + 0.02),
                        stopSuggestion = stop,
                        targetSuggestion = roundCents(latest.close + 2.0 * risk),
                        score = roundCents(50.0 + rvol * 15.0 + changePct * 3.0),
                        rationale = "Reclaimed 20-day SMA (${roundCents(ma20)}) on ${rvol}x volume",
                        dataSource = dataSource,
                        feedMode = feedMode
                    )
                )
            }

            // 4. Wilder RSI-14 Oversold / Bounce
            if ((requestedSetup == null || requestedSetup == ScannerSetupType.RSI_OVERSOLD) &&
                (rsi14 <= 34.0 || (rsi14 <= 40.0 && latest.close > latest.open && changePct > 0.8))
            ) {
                val stop = roundCents(latest.low - 0.5 * atr14)
                val risk = (latest.close - stop).coerceAtLeast(0.05)
                results.add(
                    ScannerCandidate(
                        symbol = symbol,
                        name = name,
                        marketType = marketType,
                        setupType = ScannerSetupType.RSI_OVERSOLD,
                        price = roundCents(latest.close),
                        changePct = roundCents(changePct),
                        rvol = rvol,
                        rsi14 = rsi14,
                        triggerLevel = roundCents(latest.close),
                        stopSuggestion = stop,
                        targetSuggestion = roundCents(latest.close + 2.0 * risk),
                        score = roundCents((45.0 - rsi14) * 2.5 + rvol * 12.0),
                        rationale = "Wilder RSI-14 at $rsi14 with green reversal candle toward MA20 (${roundCents(ma20)})",
                        dataSource = dataSource,
                        feedMode = feedMode
                    )
                )
            }

            // 5. Crypto High-RVOL Momentum
            if (marketType != MarketType.US_STOCK &&
                (requestedSetup == null || requestedSetup == ScannerSetupType.CRYPTO_MOMENTUM)
            ) {
                val stop = roundCents(latest.close - 1.5 * atr14)
                val target = roundCents(latest.close + 3.0 * atr14)
                results.add(
                    ScannerCandidate(
                        symbol = symbol,
                        name = name,
                        marketType = marketType,
                        setupType = ScannerSetupType.CRYPTO_MOMENTUM,
                        price = roundCents(latest.close),
                        changePct = roundCents(changePct),
                        rvol = rvol,
                        rsi14 = rsi14,
                        triggerLevel = roundCents(latest.high),
                        stopSuggestion = stop,
                        targetSuggestion = target,
                        score = roundCents(45.0 + abs(changePct) * 4.5 + rvol * 18.0),
                        rationale = "${marketType.badge} momentum setup • RVOL ${rvol}x • ATR-14 ${roundCents(atr14)}",
                        dataSource = dataSource,
                        feedMode = feedMode
                    )
                )
            }
        }

        return results.sortedByDescending { it.score }
    }

    /**
     * Port of 5-minute Opening Range Breakout scanner (`scan_orb` in `trader-scanner/scan.py`).
     * Evaluates first 3 5-minute bars (09:30–09:45 ET) to establish OR High/Low/Mid and detects Stage-2 breakout.
     */
    fun scanOrbIntraday(
        symbol5mBars: Map<String, List<OhlcvBar>>,
        symbolMetadata: Map<String, Pair<String, MarketType>>,
        dataSource: String,
        feedMode: DataFeedMode,
        orBarsCount: Int = 3
    ): List<ScannerCandidate> {
        val candidates = mutableListOf<ScannerCandidate>()
        for ((symbol, bars) in symbol5mBars) {
            if (bars.size <= orBarsCount) continue
            val (name, marketType) = symbolMetadata[symbol] ?: (symbol to MarketType.US_STOCK)
            val orSlice = bars.take(orBarsCount)
            val orHigh = orSlice.maxOf { it.high }
            val orLow = orSlice.minOf { it.low }
            val orMid = (orHigh + orLow) / 2.0
            val latest = bars.last()
            val open0 = bars.first().open
            val changePct = if (open0 > 0) ((latest.close - open0) / open0) * 100.0 else 0.0
            val avgBarVol = bars.map { it.volume }.average().coerceAtLeast(1.0)
            val rvol = roundCents(orSlice.map { it.volume }.average() / avgBarVol)
            val rsi14 = computeWilderRsi14(bars.map { it.close }, min(14, bars.size - 1))

            val triggerLevel = roundCents(orHigh + 0.02)
            val stopPrice = floorCents(orMid)
            val riskPerShare = (triggerLevel - stopPrice).coerceAtLeast(0.05)
            val target1R5 = roundCents(triggerLevel + 1.5 * riskPerShare)
            val brokeOut = bars.drop(orBarsCount).any { it.high >= triggerLevel }
            val score = roundCents((if (brokeOut) 40.0 else 15.0) + rvol * 20.0 + abs(changePct) * 4.0)

            candidates.add(
                ScannerCandidate(
                    symbol = symbol,
                    name = name,
                    marketType = marketType,
                    setupType = ScannerSetupType.ORB_5M,
                    price = roundCents(latest.close),
                    changePct = roundCents(changePct),
                    rvol = rvol,
                    rsi14 = rsi14,
                    triggerLevel = triggerLevel,
                    stopSuggestion = stopPrice,
                    targetSuggestion = target1R5,
                    score = score,
                    rationale = if (brokeOut) {
                        "Stage-2 ORB confirmed above OR High $${roundCents(orHigh)} (OR Low $${roundCents(orLow)}, OR Mid $${stopPrice})"
                    } else {
                        "Stage-1 Opening Range [${roundCents(orLow)} – ${roundCents(orHigh)}] watching trigger $${triggerLevel}"
                    },
                    dataSource = dataSource,
                    feedMode = feedMode
                )
            )
        }
        return candidates.sortedByDescending { it.score }
    }

    fun roundCents(value: Double): Double = (value * 100.0).roundToInt() / 100.0
    fun floorCents(value: Double): Double = floor(value * 100.0 + 1e-9) / 100.0
}
