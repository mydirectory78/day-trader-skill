package com.example

import com.example.data.MarketDataRepository
import com.example.domain.AlertsAndIntelEngine
import com.example.domain.CryptoEngine
import com.example.domain.DataFeedMode
import com.example.domain.MarketType
import com.example.domain.PortfolioConfig
import com.example.domain.PositionSizerEngine
import com.example.domain.PriceAlertRule
import com.example.domain.RiskEngine
import com.example.domain.ScannerEngine
import com.example.domain.SignalEngine
import com.example.domain.StopRuleType
import com.example.domain.TimeMachineEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class NovaTradeEnginesTest {

    @Test
    fun testScannerUniverseFilterAndWilderRsi14() {
        assertTrue(ScannerEngine.isEligibleCommonStock("TSLA", "Tesla, Inc.", isEtf = false, isTestIssue = false))
        assertTrue(ScannerEngine.isEligibleCommonStock("AAPL", "Apple Inc."))
        assertFalse(ScannerEngine.isEligibleCommonStock("SPY", "SPDR S&P 500 ETF Trust", isEtf = true))
        assertFalse(ScannerEngine.isEligibleCommonStock("ACMEW", "Acme Corp Warrant"))
        assertFalse(ScannerEngine.isEligibleCommonStock("ZZZZT", "Test Issue", isTestIssue = true))

        val closes = (1..25).map { 100.0 + it * 1.2 }
        val rsi = ScannerEngine.computeWilderRsi14(closes, 14)
        assertTrue("Monotonically rising series should have high RSI", rsi > 85.0)

        val dailyUniverse = MarketDataRepository.getDailySeriesUniverse()
        val candidates = ScannerEngine.scanDailyUniverse(
            symbolSeries = dailyUniverse,
            symbolMetadata = MarketDataRepository.SYMBOL_CATALOG,
            dataSource = "Unit Test Fixture",
            feedMode = DataFeedMode.SIMULATED
        )
        assertTrue("Daily scanner must detect setup candidates across universe", candidates.isNotEmpty())
    }

    @Test
    fun testTslaOct19OpeningRangeEntryAndExitPlan() {
        val tslaBars = MarketDataRepository.getBundledIntraday5mFixture("TSLA")
        val entry = SignalEngine.evaluateOrbEntry(
            symbol = "TSLA",
            bars5m = tslaBars,
            orMinutes = 15,
            breakoutBuffer = 0.02,
            volumeMinMultiplier = 1.2
        )

        assertEquals(362.18, entry.orHigh, 0.01)
        assertEquals(354.47, entry.orLow, 0.01)
        assertEquals(358.32, entry.orMid, 0.01)
        assertTrue("TSLA Oct 19 ORB should trigger at 10:15 ET", entry.triggered)
        assertEquals("10:15", entry.triggerTimeEt)
        assertEquals(364.18, entry.triggerFillPrice ?: 0.0, 0.01)

        val exit = SignalEngine.computeExitPlan(
            symbol = "TSLA",
            entryPrice = entry.triggerFillPrice ?: 364.18,
            entryTimeEt = entry.triggerTimeEt ?: "10:15",
            stopRule = StopRuleType.OR_MID,
            targetR = 1.0,
            bars5m = tslaBars,
            orMinutes = 15
        )
        assertEquals(358.32, exit.stopPrice, 0.01)
        assertEquals(5.86, exit.riskPerShare, 0.01)
        assertEquals(370.04, exit.targetPrice, 0.01)
        assertEquals("TARGET", exit.replayOutcome)
    }

    @Test
    fun testPositionSizerExactCentFloorAndBerkshireWeights() {
        // Matches trader-budget/size.py flagship example:
        // Entry $364.18, Stop $358.32 -> Risk/share = $5.86.
        // With $50 max loss per trade: floor(50 / 5.86) = 8 shares ($46.88 total risk)
        val sizeResult = PositionSizerEngine.sizeTrade(
            symbol = "TSLA",
            marketType = MarketType.US_STOCK,
            entryPrice = 364.18,
            stopPrice = 358.32,
            targetPrice = 370.04,
            budget = 25000.0,
            maxLossPerTrade = 50.0,
            maxPositionPct = 0.25,
            maxOrderDollars = 5000.0,
            availableCash = 25000.0,
            cashBuffer = 1000.0,
            leverage = 1
        )
        assertEquals(8.0, sizeResult.recommendedQty, 0.001)
        assertEquals("max_loss_per_trade", sizeResult.bindingConstraint)
        assertEquals(46.88, sizeResult.totalRiskDollars, 0.01)

        val berkshire = PositionSizerEngine.allocatePortfolioWeights(
            targets = MarketDataRepository.BERKSHIRE_13F_TARGETS,
            budget = 5000.0,
            maxPositionPct = 0.30
        )
        assertEquals(5, berkshire.rows.size)
        assertTrue("AAPL weight (>30% normalized) must be capped at 30%", berkshire.rows.first().wasCapped)
        assertEquals(30.0, berkshire.rows.first().cappedWeightPct, 0.01)
        assertTrue(berkshire.totalInvested <= 5000.0)
    }

    @Test
    fun testPreTradeRiskChecklistAndExplicitYesApprovalGrammar() {
        val defaultConfig = PortfolioConfig(
            cash = 25000.0,
            budget = 15000.0,
            maxLossPerTrade = 50.0,
            maxPositionPct = 0.25,
            maxOrderDollars = 3500.0,
            cashBuffer = 1000.0,
            minRewardRisk = 1.0,
            maxDailyLoss = 150.0,
            maxTradesPerDay = 4,
            paperTradingEnabled = true,
            liveTradingEnabled = false
        )

        val validReport = RiskEngine.evaluatePreTradeRisk(
            symbol = "TSLA",
            marketType = MarketType.US_STOCK,
            side = "BUY",
            qty = 8.0,
            entryPrice = 364.18,
            stopPrice = 358.32,
            targetPrice = 370.04,
            leverage = 1,
            config = defaultConfig,
            existingOrdersToday = emptyList(),
            currentTimeEt = "10:15"
        )
        assertTrue("Valid 8-share TSLA order should pass all 14 risk checks", validReport.passedAllRequired)
        assertEquals(16, validReport.orderFingerprintId.length)

        // Verify explicit single-order "yes" approval grammar from trader-broker/ticket.py
        val (okSimple, _) = RiskEngine.validateExplicitYesApproval("yes", validReport.orderFingerprintId)
        assertTrue(okSimple)

        val (okWithId, _) = RiskEngine.validateExplicitYesApproval("yes ${validReport.orderFingerprintId}", validReport.orderFingerprintId)
        assertTrue(okWithId)

        val (rejectBatch, _) = RiskEngine.validateExplicitYesApproval("yes all", validReport.orderFingerprintId)
        assertFalse("Batch approval 'yes all' must be rejected", rejectBatch)

        val (rejectConditional, _) = RiskEngine.validateExplicitYesApproval("yes if it breaks", validReport.orderFingerprintId)
        assertFalse("Conditional approval 'yes if' must be rejected", rejectConditional)
    }

    @Test
    fun testCryptoSpotAndFuturesLeverageLiquidationAndFees() {
        // 1. Default 1x Spot trade has no liquidation price
        val spotEst = CryptoEngine.estimateTrade(
            symbol = "BTC-USDT",
            marketType = MarketType.CRYPTO_SPOT,
            side = "BUY",
            entryPrice = 90000.0,
            stopPrice = 88000.0,
            targetPrice = 95000.0,
            quantity = 0.1,
            leverage = 1
        )
        assertEquals(1, spotEst.leverage)
        assertEquals(9000.0, spotEst.notionalValue, 0.01)
        assertEquals(null, spotEst.liquidationPrice)

        // 2. Futures leverage above 20x is clamped to 20x hard cap and emits warning
        val futuresEst = CryptoEngine.estimateTrade(
            symbol = "BTC-PERP",
            marketType = MarketType.CRYPTO_FUTURES,
            side = "LONG",
            entryPrice = 90000.0,
            stopPrice = 88000.0,
            targetPrice = 96000.0,
            quantity = 0.2,
            leverage = 25 // Above 20x limit
        )
        assertEquals(20, futuresEst.leverage)
        assertNotNull("Leveraged futures trade must compute liquidation price", futuresEst.liquidationPrice)
        assertTrue("Clamping warning must be present", futuresEst.warnings.any { it.contains("20x") })
        assertTrue("Stop at $88,000 is above 20x liquidation (~$85,950) and therefore safe", futuresEst.stopBeforeLiquidationSafe)
    }

    @Test
    fun testTimeMachineMonteCarloAndNyseCalendar() {
        val tslaBars = MarketDataRepository.getBundledIntraday5mFixture("TSLA")
        val histSessions = MarketDataRepository.getHistorical5mSessionsForTimeMachine("TSLA")

        val tmResult = TimeMachineEngine.runMonteCarloOrbBacktest(
            symbol = "TSLA",
            targetDateLabel = "2026-10-19",
            targetSessionBars = tslaBars,
            historicalSessions = histSessions,
            trials = 500,
            seed = 19L
        )
        assertEquals(500, tmResult.trials)
        assertTrue(tmResult.fanWaypoints.isNotEmpty())
        assertEquals(12, tmResult.finalCloseHistogram.size)
        val probSum = tmResult.targetHitProb + tmResult.stopHitProb + tmResult.closeExitProb
        assertEquals(100.0, probSum, 0.5)

        // Verify NYSE holiday calendar on Christmas 2026
        val xmas2026 = ZonedDateTime.of(
            LocalDate.of(2026, 12, 25),
            LocalTime.of(11, 0),
            ZoneId.of("America/New_York")
        )
        val nyseStatus = AlertsAndIntelEngine.getNyseSessionStatus(xmas2026)
        assertTrue(nyseStatus.sessionState.contains("HOLIDAY"))

        // Verify 8-K item classification
        val tags = AlertsAndIntelEngine.classifyHeadlineTags(
            title = "Form 8-K: Quarterly Results",
            summary = "Revenue and EPS guidance raised",
            itemCodes = listOf("2.02")
        )
        assertTrue(tags.any { it.contains("2.02") })
        assertTrue(tags.contains("EARNINGS"))

        // Verify Price Alert evaluation
        val quotes = MarketDataRepository.getAllMarketQuotes()
        val tslaQuote = quotes.first { it.symbol == "TSLA" }
        val alertRule = PriceAlertRule(
            id = "test_al",
            symbol = "TSLA",
            kind = "above",
            threshold = tslaQuote.price - 1.0,
            status = "armed"
        )
        val (fired, _) = AlertsAndIntelEngine.evaluateAlertRule(alertRule, tslaQuote)
        assertTrue(fired)
    }
}
