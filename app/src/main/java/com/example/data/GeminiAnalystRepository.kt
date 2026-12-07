package com.example.data

import android.util.Log
import com.example.domain.AiMarketBrief
import com.example.domain.EntrySignalResult
import com.example.domain.ExitPlanResult
import com.example.domain.MarketQuote
import com.example.domain.NewsCatalystItem
import com.example.domain.QuarterlyFinancialMetric
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json

/**
 * Gemini AI Market & News Analyst powered by Firebase AI Logic (`Firebase.ai`).
 * Uses `gemini-4-hydrogen` (`ThinkingLevel.LOW`, 25s timeout) with automatic failover
 * to `gemini-3.5-flash-lite` (`ThinkingLevel.MINIMAL`, 35s timeout).
 * Strictly enforces safety policy: never promises profits or instructs automatic live execution.
 */
class GeminiAnalystRepository {

    companion object {
        private const val PRIMARY_MODEL = "gemini-4-hydrogen"
        private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L
    }

    private val jsonParser = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val briefSchema = Schema.obj(
        mapOf(
            "symbol" to Schema.string("Ticker symbol analyzed"),
            "marketRegime" to Schema.string("Concise regime classification, e.g. Opening Range Breakout / High RVOL Trend / Mean Reversion"),
            "technicalSynopsis" to Schema.string("Analysis of ORB trigger, Wilder RSI-14, MA20, ATR-14 stop, and R-multiple setup"),
            "fundamentalAndNewsCatalysts" to Schema.string("Synthesis of SEC XBRL quarterly revenue/margins/EPS, 8-K filings, and news headlines"),
            "keyRiskFactors" to Schema.array(Schema.string("Specific quantitative risk factor, fee/slippage/liquidation hazard, or invalidation level")),
            "educationalScenarioNotes" to Schema.string("Balanced bullish and bearish scenario levels without promising profits"),
            "disclaimer" to Schema.string("Educational risk disclaimer")
        )
    )

    private val systemPrompt = content {
        text(
            "You are the institutional quantitative analyst for NOVA TRADE AI. " +
                "Synthesize technical setups (15m Opening Range Breakout, Wilder RSI-14, ATR-14 stops), " +
                "SEC EDGAR XBRL quarterly earnings, Form 8-K filings, and crypto market structure (fees, slippage, funding rates, liquidation distance). " +
                "STRICT SAFETY POLICY: Never promise profits, never guarantee returns, and always emphasize protective stops, " +
                "position sizing caps, and paper-trading discipline."
        )
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = briefSchema
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
            },
            systemInstruction = systemPrompt
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = briefSchema
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            },
            systemInstruction = systemPrompt
        )
    }

    private suspend fun <T> withModelFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        return try {
            withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: CancellationException) {
            throw e
        } catch (primaryError: Exception) {
            Log.w("GeminiAnalyst", "Primary model ($PRIMARY_MODEL) failed, falling back to $FALLBACK_MODEL", primaryError)
            withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
        }
    }

    suspend fun generateMarketBrief(
        quote: MarketQuote,
        entrySignal: EntrySignalResult,
        exitPlan: ExitPlanResult,
        quarterlyMetrics: List<QuarterlyFinancialMetric>,
        catalysts: List<NewsCatalystItem>,
        customQuestion: String = ""
    ): Result<AiMarketBrief> = withContext(Dispatchers.IO) {
        try {
            val metricsSummary = quarterlyMetrics.take(3).joinToString("; ") {
                "${it.fiscalLabel}: Rev $${it.revenueMillions}M (${it.revenueYoYPct ?: 0.0}% YoY), Gross Margin ${it.grossMarginPct}%, Operating Margin ${it.operatingMarginPct}%, Diluted EPS $${it.dilutedEps}"
            }
            val newsSummary = catalysts.take(3).joinToString("; ") {
                "[${it.source}] ${it.title} (${it.tags.joinToString(",")})"
            }

            val promptText = buildString {
                appendLine("Analyze ${quote.symbol} (${quote.name}) [${quote.marketType.displayName}]:")
                appendLine("- Latest Quote: $${quote.price} (${quote.changePct}%), Day Range [$${quote.dayLow} - $${quote.dayHigh}], Wilder RSI-14: ${quote.rsi14}, MA20: $${quote.ma20}, ATR-14: $${quote.atr14}, Data Feed: ${quote.feedMode.label} (${quote.dataSource})")
                appendLine("- 15m Opening Range Setup: OR Low $${entrySignal.orLow}, OR Mid $${entrySignal.orMid}, OR High $${entrySignal.orHigh}, Trigger $${entrySignal.triggerLevel}, Verdict: ${entrySignal.verdict}")
                appendLine("- Exit Plan: Stop $${exitPlan.stopPrice} (${exitPlan.stopRule.label}), Risk/Unit $${exitPlan.riskPerShare}, Target $${exitPlan.targetPrice} (${exitPlan.targetR}R), Flat-By ${exitPlan.flatByEt}")
                if (metricsSummary.isNotBlank()) {
                    appendLine("- SEC EDGAR XBRL Quarterly Financials: $metricsSummary")
                }
                if (newsSummary.isNotBlank()) {
                    appendLine("- Recent Catalysts & 8-K Filings: $newsSummary")
                }
                if (customQuestion.isNotBlank()) {
                    appendLine("- Trader Focus Question: $customQuestion")
                }
            }

            val response = withModelFallback { model ->
                model.generateContent(promptText)
            }
            val rawJson = response.text ?: throw IllegalStateException("Empty Gemini response")
            val parsed = jsonParser.decodeFromString<AiMarketBrief>(rawJson)
            Result.success(parsed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("GeminiAnalyst", "Failed to generate AI market brief", e)
            Result.failure(e)
        }
    }
}
