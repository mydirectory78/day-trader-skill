package com.example.domain

import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Direct Kotlin port of `trader-risk/check.py` and `trader-broker/ticket.py`
 * (MIT License, Copyright (c) 2026 Jake Schincariol)
 * extended with Crypto Spot and Crypto Perp Futures leverage & liquidation safety gates.
 */
object RiskEngine {

    /**
     * Port of `order_id` in `trader-risk/check.py` and `trader-broker/ticket.py`:
     * Deterministic 16-character lowercase hex SHA-256 fingerprint of canonical order parameters.
     */
    fun computeOrderFingerprint(
        symbol: String,
        marketType: MarketType,
        side: String,
        qty: Double,
        entryPrice: Double,
        stopPrice: Double,
        targetPrice: Double,
        leverage: Int = 1
    ): String {
        val canonical = "${symbol.trim().uppercase()}|${marketType.name}|${side.trim().uppercase()}|" +
            "${round4(qty)}|${roundCents(entryPrice)}|${roundCents(stopPrice)}|${roundCents(targetPrice)}|$leverage"
        val digest = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(16)
    }

    /**
     * Port of `parse_approval` in `trader-broker/ticket.py`.
     * Requires explicit single-order `"yes"` or `"yes <order_id>"` human confirmation.
     * Rejects batch approvals ("yes all", "yes both"), conditional phrases ("yes if"), or ambiguous tokens.
     */
    fun validateExplicitYesApproval(userInput: String, expectedOrderId: String): Pair<Boolean, String> {
        val normalized = userInput.trim().lowercase().replace(Regex("\\s+"), " ")
        if (normalized.isEmpty()) {
            return false to "Confirmation required: type 'yes' or 'yes $expectedOrderId' to execute paper order."
        }
        val forbiddenBatchWords = listOf("all", "both", "every", "auto", "if", "when", "later")
        val tokens = normalized.split(" ")
        if (tokens.any { it in forbiddenBatchWords }) {
            return false to "Batch or conditional approval rejected ('${tokens.first { it in forbiddenBatchWords }}'). Only single-order 'yes' is allowed."
        }
        if (normalized == "yes" || normalized == "yes ${expectedOrderId.lowercase()}") {
            return true to "Explicit single-order human confirmation verified for ticket #$expectedOrderId."
        }
        return false to "Invalid confirmation grammar. Type exactly 'yes' or 'yes $expectedOrderId'."
    }

    /**
     * Complete 14-point pre-trade risk check from `trader-risk/check.py` plus
     * Paper-Trading-Only lock and Crypto Futures Leverage/Liquidation checks.
     */
    fun evaluatePreTradeRisk(
        symbol: String,
        marketType: MarketType,
        side: String,
        qty: Double,
        entryPrice: Double,
        stopPrice: Double,
        targetPrice: Double,
        leverage: Int,
        config: PortfolioConfig,
        existingOrdersToday: List<PaperOrder>,
        realizedDailyLossDollars: Double = 0.0,
        dayTradesLast5Days: Int = 1,
        currentTimeEt: String = "10:15",
        blockedSymbols: Set<String> = setOf("ZZZZ", "SCAM")
    ): RiskReport {
        val cleanSymbol = symbol.trim().uppercase()
        val fingerprint = computeOrderFingerprint(
            symbol = cleanSymbol,
            marketType = marketType,
            side = side,
            qty = qty,
            entryPrice = entryPrice,
            stopPrice = stopPrice,
            targetPrice = targetPrice,
            leverage = leverage
        )

        val checks = mutableListOf<RiskCheckItem>()

        // 0. Paper Trading Mode Gate (Safety rule: Live trading OFF by default, never auto-execute live trades)
        val paperOnlySafe = config.paperTradingEnabled && !config.liveTradingEnabled
        checks.add(
            RiskCheckItem(
                id = "paper_mode_lock",
                label = "Paper Trading Safety Lock",
                passed = paperOnlySafe,
                detail = if (paperOnlySafe) {
                    "PASS • Paper Trading ON, Live Trading locked OFF."
                } else {
                    "FAIL • Live trading execution is disabled by safety policy."
                }
            )
        )

        // 1. Format & Positive Values Check
        val formatOk = cleanSymbol.isNotEmpty() && qty > 0.0 && entryPrice > 0.0
        checks.add(
            RiskCheckItem(
                id = "order_format",
                label = "1. Order Format & Positive Inputs",
                passed = formatOk,
                detail = if (formatOk) "PASS • $side $qty $cleanSymbol @ $$entryPrice" else "FAIL • Quantity and entry price must be > 0."
            )
        )

        // 2. Blocked Symbol List
        val notBlocked = cleanSymbol !in blockedSymbols
        checks.add(
            RiskCheckItem(
                id = "blocked_symbol",
                label = "2. Restricted / Blocked Ticker Check",
                passed = notBlocked,
                detail = if (notBlocked) "PASS • $cleanSymbol is eligible for trading." else "FAIL • $cleanSymbol is on the restricted symbol list."
            )
        )

        // 3. Short-Selling Policy Check (US Stocks long-only by default; Crypto Futures allows LONG/SHORT)
        val shortPolicyOk = when (marketType) {
            MarketType.US_STOCK, MarketType.CRYPTO_SPOT -> side.uppercase() in listOf("BUY", "LONG")
            MarketType.CRYPTO_FUTURES -> side.uppercase() in listOf("BUY", "SELL", "LONG", "SHORT")
        }
        checks.add(
            RiskCheckItem(
                id = "short_policy",
                label = "3. Directional / Short Policy",
                passed = shortPolicyOk,
                detail = if (shortPolicyOk) {
                    "PASS • $side permitted for ${marketType.badge}."
                } else {
                    "FAIL • Naked shorting disabled on cash/spot accounts; use Perp Futures for SHORT."
                }
            )
        )

        // 4. Require Stop Loss
        val isShort = side.uppercase() in listOf("SELL", "SHORT")
        val stopValid = if (isShort) stopPrice > entryPrice else (stopPrice > 0.0 && stopPrice < entryPrice)
        checks.add(
            RiskCheckItem(
                id = "require_stop",
                label = "4. Mandatory Protective Stop-Loss",
                passed = stopValid,
                detail = if (stopValid) {
                    "PASS • Protective stop at $$stopPrice."
                } else {
                    "FAIL • Stop must be below entry for LONG/BUY (or above entry for SHORT)."
                }
            )
        )

        // 5. Max Loss Per Trade Check
        val riskPerUnit = abs(entryPrice - stopPrice).coerceAtLeast(0.0001)
        val totalRiskDollars = roundCents(qty * riskPerUnit)
        val lossOk = stopValid && totalRiskDollars <= config.maxLossPerTrade + 0.01
        checks.add(
            RiskCheckItem(
                id = "max_loss_per_trade",
                label = "5. Max Dollar Risk Per Trade (<= $${config.maxLossPerTrade})",
                passed = lossOk,
                detail = if (lossOk) {
                    "PASS • Trade risk $$totalRiskDollars <= $${config.maxLossPerTrade} cap."
                } else {
                    "FAIL • Trade risk $$totalRiskDollars exceeds $${config.maxLossPerTrade} cap."
                }
            )
        )

        // 6. Minimum Reward:Risk Ratio Check
        val rewardPerUnit = if (isShort) (entryPrice - targetPrice) else (targetPrice - entryPrice)
        val rrRatio = if (riskPerUnit > 0) roundCents(rewardPerUnit / riskPerUnit) else 0.0
        val rrOk = rewardPerUnit > 0 && rrRatio >= config.minRewardRisk - 0.01
        checks.add(
            RiskCheckItem(
                id = "min_reward_risk",
                label = "6. Minimum Reward:Risk (>= ${config.minRewardRisk}:1)",
                passed = rrOk,
                detail = if (rrOk) {
                    "PASS • R:R is ${rrRatio}:1 (>= ${config.minRewardRisk}:1)."
                } else {
                    "FAIL • R:R is ${rrRatio}:1 (below ${config.minRewardRisk}:1 minimum)."
                }
            )
        )

        // 7. Single Order Size Cap
        val safeLev = if (marketType == MarketType.CRYPTO_FUTURES) leverage.coerceAtLeast(1) else 1
        val notionalDollars = roundCents(qty * entryPrice)
        val marginRequired = roundCents(notionalDollars / safeLev)
        val orderCapOk = marginRequired <= config.maxOrderDollars + 0.01
        checks.add(
            RiskCheckItem(
                id = "max_order_dollars",
                label = "7. Max Order Margin Cap (<= $${config.maxOrderDollars})",
                passed = orderCapOk,
                detail = if (orderCapOk) {
                    "PASS • Margin required $$marginRequired <= $${config.maxOrderDollars}."
                } else {
                    "FAIL • Margin required $$marginRequired exceeds $${config.maxOrderDollars} order cap."
                }
            )
        )

        // 8. Max Position Concentration Cap
        val maxPosDollars = roundCents(config.budget * config.maxPositionPct)
        val existingSymMargin = existingOrdersToday
            .filter { it.symbol.equals(cleanSymbol, ignoreCase = true) && it.status == "FILLED" }
            .sumOf { (it.qty * it.entryPrice) / it.leverage.coerceAtLeast(1) }
        val newSymMargin = roundCents(existingSymMargin + marginRequired)
        val posCapOk = newSymMargin <= maxPosDollars + 0.01
        checks.add(
            RiskCheckItem(
                id = "max_position_pct",
                label = "8. Symbol Concentration Cap (<= ${roundCents(config.maxPositionPct * 100)}% of budget)",
                passed = posCapOk,
                detail = if (posCapOk) {
                    "PASS • Total $cleanSymbol margin $$newSymMargin <= $$maxPosDollars cap."
                } else {
                    "FAIL • Total $cleanSymbol margin $$newSymMargin exceeds $$maxPosDollars cap."
                }
            )
        )

        // 9. Cash Buffer Guardrail
        val cashAfterTrade = roundCents(config.cash - marginRequired)
        val cashBufferOk = cashAfterTrade >= config.cashBuffer - 0.01
        checks.add(
            RiskCheckItem(
                id = "cash_buffer",
                label = "9. Minimum Cash Reserve Buffer (>= $${config.cashBuffer})",
                passed = cashBufferOk,
                detail = if (cashBufferOk) {
                    "PASS • Cash after trade $$cashAfterTrade preserves $${config.cashBuffer} buffer."
                } else {
                    "FAIL • Cash after trade $$cashAfterTrade breaches $${config.cashBuffer} reserve."
                }
            )
        )

        // 10. Duplicate Fingerprint Guard
        val isDuplicate = existingOrdersToday.any { it.orderId == fingerprint && it.status == "FILLED" }
        checks.add(
            RiskCheckItem(
                id = "duplicate_guard",
                label = "10. Duplicate Order Fingerprint Guard",
                passed = !isDuplicate,
                detail = if (!isDuplicate) {
                    "PASS • Unique order fingerprint #$fingerprint."
                } else {
                    "FAIL • Identical order #$fingerprint already filled today."
                }
            )
        )

        // 11. Max Daily Loss Circuit Breaker
        val projectedWorstDailyLoss = roundCents(realizedDailyLossDollars + totalRiskDollars)
        val dailyLossOk = projectedWorstDailyLoss <= config.maxDailyLoss + 0.01
        checks.add(
            RiskCheckItem(
                id = "max_daily_loss",
                label = "11. Daily Loss Circuit Breaker (<= $${config.maxDailyLoss})",
                passed = dailyLossOk,
                detail = if (dailyLossOk) {
                    "PASS • Realized + at-risk loss $$projectedWorstDailyLoss <= $${config.maxDailyLoss}."
                } else {
                    "FAIL • Projected daily loss $$projectedWorstDailyLoss breaches $${config.maxDailyLoss} circuit breaker."
                }
            )
        )

        // 12. Max Trades Per Day Limit
        val tradesCount = existingOrdersToday.count { it.status == "FILLED" }
        val tradeCountOk = tradesCount < config.maxTradesPerDay
        checks.add(
            RiskCheckItem(
                id = "max_trades_per_day",
                label = "12. Daily Overtrading Cap (<= ${config.maxTradesPerDay} trades/day)",
                passed = tradeCountOk,
                detail = if (tradeCountOk) {
                    "PASS • Trade ${tradesCount + 1} of ${config.maxTradesPerDay} daily allowance."
                } else {
                    "FAIL • Daily limit of ${config.maxTradesPerDay} trades already reached."
                }
            )
        )

        // 13. Session Window & PDT Guard (US Stocks 09:45–15:30 ET & FINRA PDT check under $25k; Crypto 24/7)
        val sessionAndPdtOk = if (marketType == MarketType.US_STOCK) {
            val timeOk = currentTimeEt >= "09:45" && currentTimeEt <= "15:30"
            val pdtOk = config.cash >= 25000.0 || dayTradesLast5Days < 3
            timeOk && pdtOk
        } else {
            true
        }
        checks.add(
            RiskCheckItem(
                id = "session_and_pdt",
                label = "13. NY Session Window (09:45–15:30 ET) & PDT Guard",
                passed = sessionAndPdtOk,
                detail = if (marketType != MarketType.US_STOCK) {
                    "PASS • 24/7 Crypto market session active."
                } else if (sessionAndPdtOk) {
                    "PASS • Entry time $currentTimeEt ET inside window; PDT status clear."
                } else {
                    "FAIL • Outside 09:45–15:30 ET entry window or FINRA 3-day-trade PDT limit reached."
                }
            )
        )

        // 14. Crypto Futures Leverage (1x default, 20x max) & Stop-Before-Liquidation Gate
        val futuresSafe = if (marketType == MarketType.CRYPTO_FUTURES) {
            val est = CryptoEngine.estimateTrade(
                symbol = cleanSymbol,
                marketType = marketType,
                side = side,
                entryPrice = entryPrice,
                stopPrice = stopPrice,
                targetPrice = targetPrice,
                quantity = qty,
                leverage = leverage
            )
            leverage in 1..20 && est.stopBeforeLiquidationSafe
        } else {
            leverage == 1
        }
        checks.add(
            RiskCheckItem(
                id = "leverage_and_liquidation",
                label = "14. Leverage Cap (<= 20x) & Stop-Before-Liquidation Gate",
                passed = futuresSafe,
                detail = if (marketType != MarketType.CRYPTO_FUTURES) {
                    "PASS • Unleveraged 1x cash/spot trade."
                } else if (futuresSafe) {
                    "PASS • ${leverage}x leverage (<= 20x max) and stop triggers safely ahead of liquidation."
                } else {
                    "FAIL • Leverage exceeds 20x max or stop-loss is beyond estimated liquidation price!"
                }
            )
        )

        val allPassed = checks.all { it.passed || it.severity == "WARNING" }
        val failedCount = checks.count { !it.passed }
        val summary = if (allPassed) {
            "ALL 14 RISK GATES PASSED • Ticket #$fingerprint eligible for manual 'yes' paper confirmation."
        } else {
            "BLOCKED BY $failedCount RISK GATE(S) • Resolve failed checks before submitting order."
        }

        return RiskReport(
            orderFingerprintId = fingerprint,
            passedAllRequired = allPassed,
            checks = checks,
            summaryMessage = summary
        )
    }

    private fun roundCents(value: Double): Double = (value * 100.0).roundToInt() / 100.0
    private fun round4(value: Double): Double = (value * 10000.0).roundToInt() / 10000.0
}
