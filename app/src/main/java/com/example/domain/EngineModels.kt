package com.example.domain

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import kotlinx.serialization.Serializable

enum class MarketType(val displayName: String, val badge: String) {
    US_STOCK("US Stocks (NYSE / NASDAQ)", "NYSE/NASDAQ"),
    CRYPTO_SPOT("Crypto Spot", "SPOT"),
    CRYPTO_FUTURES("Crypto Perp Futures", "PERP FUTURES")
}

enum class DataFeedMode(val label: String, val description: String) {
    LIVE("LIVE", "Real-time exchange feed"),
    DELAYED("DELAYED 15M", "Yahoo Finance v8 / SEC EDGAR public feed"),
    SIMULATED("SIMULATED FIXTURE", "Verified historical capture from day-trader-skill fixtures")
}

@Serializable
data class OhlcvBar(
    val timestampEpochSec: Long,
    val timeLabelEt: String, // e.g. "09:30", "10:15", or "2026-10-19"
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Double
)

@Serializable
data class MarketQuote(
    val symbol: String,
    val name: String,
    val marketType: MarketType,
    val price: Double,
    val changeDollar: Double,
    val changePct: Double,
    val dayHigh: Double,
    val dayLow: Double,
    val volume: Double,
    val avgVolume20d: Double,
    val rsi14: Double,
    val ma20: Double,
    val ma50: Double,
    val atr14: Double,
    val fundingRate8hPct: Double = 0.01, // 0.01% per 8h default for perp futures
    val dataSource: String,
    val feedMode: DataFeedMode
)

enum class ScannerSetupType(val code: String, val label: String) {
    BREAKOUT_20D("breakout", "20D High Breakout"),
    BULL_FLAG("flag", "Bull Flag Consolidation"),
    RECLAIM_MA20("reclaim", "MA20 Reclaim"),
    RSI_OVERSOLD("oversold", "Wilder RSI-14 Oversold Bounce"),
    ORB_5M("orb5m", "15m Opening-Range Breakout (ORB)"),
    CRYPTO_MOMENTUM("crypto_mom", "Crypto High-RVOL Momentum")
}

data class ScannerCandidate(
    val symbol: String,
    val name: String,
    val marketType: MarketType,
    val setupType: ScannerSetupType,
    val price: Double,
    val changePct: Double,
    val rvol: Double,
    val rsi14: Double,
    val triggerLevel: Double,
    val stopSuggestion: Double,
    val targetSuggestion: Double,
    val score: Double,
    val rationale: String,
    val dataSource: String,
    val feedMode: DataFeedMode
)

data class EntryBarTapeRow(
    val timeLabelEt: String,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Double,
    val status: String // "OR", "WAIT", "LOW_VOL", "TRIGGER", "POST"
)

data class EntrySignalResult(
    val symbol: String,
    val ruleName: String, // "orb" or "level"
    val orMinutes: Int,
    val orHigh: Double,
    val orLow: Double,
    val orMid: Double,
    val orRange: Double,
    val triggerLevel: Double,
    val breakoutBuffer: Double,
    val volumeMinMultiplier: Double,
    val avgBarVolume: Double,
    val triggered: Boolean,
    val triggerTimeEt: String?,
    val triggerFillPrice: Double?,
    val triggerVolumeRatio: Double?,
    val verdict: String,
    val barTape: List<EntryBarTapeRow>
)

enum class StopRuleType(val code: String, val label: String) {
    OR_MID("or_mid", "Opening Range Midpoint"),
    OR_LOW("or_low", "Opening Range Low"),
    ATR_14("atr", "1.5x ATR-14 Volatility Stop"),
    PCT("pct", "Fixed Percentage Stop (1.5%)"),
    PRICE("price", "Custom Exact Price Stop")
}

data class ExitPlanResult(
    val symbol: String,
    val entryPrice: Double,
    val stopRule: StopRuleType,
    val stopPrice: Double,
    val riskPerShare: Double,
    val riskPct: Double,
    val targetR: Double,
    val targetPrice: Double,
    val rewardPerShare: Double,
    val rewardRiskRatio: Double,
    val atr14: Double,
    val flatByEt: String,
    val warnings: List<String>,
    val replayOutcome: String, // "TARGET", "STOP", "FLAT_BY", "OPEN"
    val replayExitPrice: Double?,
    val replayExitTimeEt: String?,
    val replayRealizedR: Double?
)

data class ConstraintBreakdown(
    val name: String,
    val formulaDesc: String,
    val maxSharesOrUnits: Double,
    val isBinding: Boolean
)

data class PositionSizeResult(
    val symbol: String,
    val marketType: MarketType,
    val entryPrice: Double,
    val stopPrice: Double,
    val targetPrice: Double?,
    val riskPerUnit: Double,
    val recommendedQty: Double, // Whole shares for US_STOCK, fractional allowed for CRYPTO
    val bindingConstraint: String,
    val positionNotional: Double,
    val marginRequired: Double,
    val totalRiskDollars: Double,
    val budgetPctUsed: Double,
    val expectedRewardDollars: Double?,
    val rewardRiskRatio: Double?,
    val cashRemainingAfterTrade: Double,
    val constraints: List<ConstraintBreakdown>
)

data class WeightTarget(
    val symbol: String,
    val rawWeight: Double,
    val price: Double
)

data class WeightAllocationRow(
    val symbol: String,
    val normalizedWeightPct: Double,
    val cappedWeightPct: Double,
    val price: Double,
    val wholeShares: Int,
    val actualDollars: Double,
    val actualPct: Double,
    val wasCapped: Boolean
)

data class WeightAllocationResult(
    val budget: Double,
    val maxPositionPct: Double,
    val rows: List<WeightAllocationRow>,
    val totalInvested: Double,
    val unallocatedCash: Double
)

data class RiskCheckItem(
    val id: String,
    val label: String,
    val passed: Boolean,
    val detail: String,
    val severity: String = "REQUIRED" // "REQUIRED" or "WARNING"
)

data class RiskReport(
    val orderFingerprintId: String,
    val passedAllRequired: Boolean,
    val checks: List<RiskCheckItem>,
    val summaryMessage: String
)

data class FanWaypoint(
    val barIndex: Int,
    val timeLabelEt: String,
    val p5: Double,
    val p10: Double,
    val p25: Double,
    val p50: Double,
    val p75: Double,
    val p90: Double,
    val p95: Double,
    val actualPrice: Double? = null
)

data class PriceBucket(
    val rangeLow: Double,
    val rangeHigh: Double,
    val count: Int,
    val fraction: Double
)

data class TimeMachineResult(
    val symbol: String,
    val targetDateLabel: String,
    val trials: Int,
    val seed: Long,
    val trainingDaysCount: Int,
    val orHigh: Double,
    val orLow: Double,
    val entryPrice: Double,
    val stopPrice: Double,
    val targetPrice: Double,
    val targetHitProb: Double,
    val stopHitProb: Double,
    val closeExitProb: Double,
    val expectedR: Double,
    val breakEvenWinRate: Double,
    val directionalWinRate: Double,
    val edgeOverBreakEven: Double,
    val verdict: String, // "FAVORABLE", "MARGINAL", "UNFAVORABLE"
    val verdictSummary: String,
    val actualOutcome: String?,
    val actualExitPrice: Double?,
    val actualPnlPerShare: Double?,
    val fanWaypoints: List<FanWaypoint>,
    val finalCloseHistogram: List<PriceBucket>
)

enum class LiquidationRiskLevel(val label: String) {
    NONE("No Leverage (1x / Spot)"),
    LOW("Low Leverage (2x–5x)"),
    MODERATE("Moderate Leverage (6x–10x)"),
    HIGH("High Leverage (11x–15x)"),
    EXTREME("Extreme Leverage (16x–20x MAX)")
}

data class CryptoTradeEstimate(
    val symbol: String,
    val marketType: MarketType,
    val side: String, // "BUY"/"SELL" or "LONG"/"SHORT"
    val entryPrice: Double,
    val stopPrice: Double,
    val targetPrice: Double,
    val quantity: Double,
    val leverage: Int, // 1 for Spot, 1..20 for Futures
    val notionalValue: Double,
    val initialMargin: Double,
    val maintenanceMarginRate: Double,
    val maintenanceMarginDollars: Double,
    val makerFeeDollars: Double,
    val takerFeeDollars: Double,
    val estimatedSlippageBps: Double,
    val estimatedSlippageDollars: Double,
    val fundingRate8hPct: Double,
    val fundingCostPer8hDollars: Double,
    val fundingCostPer24hDollars: Double,
    val roundTripFrictionDollars: Double,
    val liquidationPrice: Double?,
    val distanceToLiquidationPct: Double?,
    val stopBeforeLiquidationSafe: Boolean,
    val riskLevel: LiquidationRiskLevel,
    val warnings: List<String>
)

data class QuarterlyFinancialMetric(
    val periodEnd: String,
    val fiscalLabel: String,
    val revenueMillions: Double,
    val revenueYoYPct: Double?,
    val grossMarginPct: Double,
    val operatingMarginPct: Double,
    val netMarginPct: Double,
    val dilutedEps: Double,
    val epsYoYPct: Double?
)

data class NewsCatalystItem(
    val id: String,
    val symbol: String,
    val source: String, // "SEC EDGAR 8-K", "Yahoo Finance RSS"
    val publishedAt: String,
    val title: String,
    val summary: String,
    val tags: List<String>, // e.g., ["ITEM 2.02 EARNINGS", "EARNINGS", "GUIDANCE"]
    val sentimentHint: String // "BULLISH", "BEARISH", "NEUTRAL", "MATERIAL FILING"
)

data class CongressPtrFiling(
    val docId: String,
    val memberName: String,
    val stateDistrict: String,
    val filingDate: String,
    val transactionDate: String,
    val ticker: String,
    val assetDescription: String,
    val assetCode: String, // "[ST]" Stock, "[OP]" Option
    val txType: String, // "P" Purchase, "S" Sale, "S (partial)"
    val amountBand: String,
    val optionDetails: String? = null
)

@Serializable
data class AiMarketBrief(
    val symbol: String = "",
    val marketRegime: String = "",
    val technicalSynopsis: String = "",
    val fundamentalAndNewsCatalysts: String = "",
    val keyRiskFactors: List<String> = emptyList(),
    val educationalScenarioNotes: String = "",
    val disclaimer: String = "Educational & analytical commentary only. Never a guarantee of profit or financial advice."
)

@Keep
@IgnoreExtraProperties
data class PortfolioConfig(
    @DocumentId val id: String = "",
    val userId: String = "",
    val cash: Double = 25000.0,
    val budget: Double = 5000.0,
    val maxLossPerTrade: Double = 50.0,
    val maxPositionPct: Double = 0.25,
    val maxOrderDollars: Double = 2500.0,
    val cashBuffer: Double = 1000.0,
    val minRewardRisk: Double = 1.5,
    val maxDailyLoss: Double = 150.0,
    val maxTradesPerDay: Int = 4,
    val defaultLeverage: Int = 1,
    val maxLeverage: Int = 20,
    val paperTradingEnabled: Boolean = true,
    val liveTradingEnabled: Boolean = false,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    constructor() : this(id = "")
}

@Keep
@IgnoreExtraProperties
data class PaperOrder(
    @DocumentId val id: String = "",
    val userId: String = "",
    val orderId: String = "",
    val symbol: String = "",
    val marketType: String = "US_STOCK",
    val side: String = "BUY",
    val qty: Double = 0.0,
    val entryPrice: Double = 0.0,
    val stopPrice: Double = 0.0,
    val targetPrice: Double = 0.0,
    val leverage: Int = 1,
    val feeDollars: Double = 0.0,
    val slippageDollars: Double = 0.0,
    val liquidationPrice: Double = 0.0,
    val status: String = "FILLED",
    val approvedWithYes: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    constructor() : this(id = "")
}

@Keep
@IgnoreExtraProperties
data class PriceAlertRule(
    @DocumentId val id: String = "",
    val userId: String = "",
    val symbol: String = "",
    val kind: String = "above",
    val threshold: Double = 0.0,
    val note: String = "",
    val status: String = "armed",
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    constructor() : this(id = "")
}

@Keep
@IgnoreExtraProperties
data class WatchlistItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val symbol: String = "",
    val marketType: String = "US_STOCK",
    val note: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    constructor() : this(id = "")
}
