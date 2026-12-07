package com.example.domain

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Direct Kotlin port of `trader-budget/size.py` (MIT License, Copyright (c) 2026 Jake Schincariol).
 * Implements exact cent-floor sizing across 4 independent risk caps and iterative portfolio weight allocation.
 */
object PositionSizerEngine {

    /**
     * Port of `size_trade` in `trader-budget/size.py`.
     * For US_STOCK, sizes in whole shares (`floor`).
     * For CRYPTO_SPOT and CRYPTO_FUTURES, supports 4-decimal fractional units while respecting margin and max-loss caps.
     */
    fun sizeTrade(
        symbol: String,
        marketType: MarketType,
        entryPrice: Double,
        stopPrice: Double,
        targetPrice: Double? = null,
        budget: Double = 5000.0,
        maxLossPerTrade: Double = 50.0,
        maxPositionPct: Double = 0.25,
        maxOrderDollars: Double = 2500.0,
        availableCash: Double = 25000.0,
        cashBuffer: Double = 1000.0,
        existingSymbolDollars: Double = 0.0,
        leverage: Int = 1
    ): PositionSizeResult {
        val safeLeverage = if (marketType == MarketType.CRYPTO_FUTURES) {
            leverage.coerceIn(1, 20)
        } else {
            1
        }
        val safeEntry = entryPrice.coerceAtLeast(0.01)
        val riskPerUnit = roundCents(abs(safeEntry - stopPrice).coerceAtLeast(0.01))

        // 1. Max Loss Cap: floor(maxLossPerTrade / riskPerUnit)
        val rawMaxLossUnits = maxLossPerTrade / riskPerUnit

        // 2. Max Position Cap: floor(((budget * maxPositionPct) - existingSymbolDollars) / entry)
        val maxPositionDollars = ((budget * maxPositionPct) - existingSymbolDollars).coerceAtLeast(0.0)
        val rawPositionCapUnits = (maxPositionDollars * safeLeverage) / safeEntry

        // 3. Max Single Order Cap: floor(maxOrderDollars / entry)
        val rawMaxOrderUnits = (maxOrderDollars * safeLeverage) / safeEntry

        // 4. Available Cash After Buffer Cap: floor((availableCash - cashBuffer) / entry)
        val spendableCash = (availableCash - cashBuffer).coerceAtLeast(0.0)
        val rawCashCapUnits = (spendableCash * safeLeverage) / safeEntry

        val quantize: (Double) -> Double = { raw ->
            if (marketType == MarketType.US_STOCK) {
                floor(raw + 1e-9).coerceAtLeast(0.0)
            } else {
                floor(raw * 10000.0 + 1e-9).coerceAtLeast(0.0) / 10000.0
            }
        }

        val lossUnits = quantize(rawMaxLossUnits)
        val posCapUnits = quantize(rawPositionCapUnits)
        val orderCapUnits = quantize(rawMaxOrderUnits)
        val cashCapUnits = quantize(rawCashCapUnits)

        val namedCaps = listOf(
            Triple(
                "max_loss_per_trade",
                "floor(\$$maxLossPerTrade max loss / \$$riskPerUnit risk/unit)",
                lossUnits
            ),
            Triple(
                "max_position_pct",
                "floor((\$${roundCents(budget * maxPositionPct)} pos cap) / \$$safeEntry)",
                posCapUnits
            ),
            Triple(
                "max_order_dollars",
                "floor(\$$maxOrderDollars order cap / \$$safeEntry)",
                orderCapUnits
            ),
            Triple(
                "cash_after_buffer",
                "floor(\$${roundCents(spendableCash)} spendable cash / \$$safeEntry)",
                cashCapUnits
            )
        )

        val minBinding = namedCaps.minByOrNull { it.third } ?: namedCaps.first()
        val recommendedQty = minBinding.third
        val bindingName = minBinding.first

        val constraints = namedCaps.map { (name, desc, units) ->
            ConstraintBreakdown(
                name = name,
                formulaDesc = desc,
                maxSharesOrUnits = units,
                isBinding = (name == bindingName)
            )
        }

        val notional = roundCents(recommendedQty * safeEntry)
        val marginReq = roundCents(notional / safeLeverage)
        val totalRisk = roundCents(recommendedQty * riskPerUnit)
        val budgetPct = if (budget > 0) roundCents((marginReq / budget) * 100.0) else 0.0

        val rewardPerUnit = targetPrice?.let { abs(it - safeEntry) }
        val expectedReward = rewardPerUnit?.let { roundCents(recommendedQty * it) }
        val rrRatio = rewardPerUnit?.let { roundCents(it / riskPerUnit) }
        val cashRemaining = roundCents((availableCash - marginReq).coerceAtLeast(0.0))

        return PositionSizeResult(
            symbol = symbol,
            marketType = marketType,
            entryPrice = roundCents(safeEntry),
            stopPrice = roundCents(stopPrice),
            targetPrice = targetPrice?.let { roundCents(it) },
            riskPerUnit = riskPerUnit,
            recommendedQty = recommendedQty,
            bindingConstraint = bindingName,
            positionNotional = notional,
            marginRequired = marginReq,
            totalRiskDollars = totalRisk,
            budgetPctUsed = budgetPct,
            expectedRewardDollars = expectedReward,
            rewardRiskRatio = rrRatio,
            cashRemainingAfterTrade = cashRemaining,
            constraints = constraints
        )
    }

    /**
     * Port of `allocate_weights` in `trader-budget/size.py` (e.g. Berkshire 13F top-5 weight allocation).
     * Normalizes weights to 100%, applies iterative `maxPositionPct` cap with pro-rata redistribution
     * to uncapped positions, and converts to whole shares (`floor(targetDollars / price)`).
     */
    fun allocatePortfolioWeights(
        targets: List<WeightTarget>,
        budget: Double = 5000.0,
        maxPositionPct: Double = 0.30
    ): WeightAllocationResult {
        if (targets.isEmpty() || budget <= 0.0) {
            return WeightAllocationResult(
                budget = budget,
                maxPositionPct = maxPositionPct,
                rows = emptyList(),
                totalInvested = 0.0,
                unallocatedCash = budget
            )
        }

        val rawSum = targets.sumOf { it.rawWeight.coerceAtLeast(0.0) }.coerceAtLeast(1e-9)
        val normalized = targets.map { it.rawWeight.coerceAtLeast(0.0) / rawSum }.toMutableList()
        val working = normalized.toMutableList()
        val cappedFlags = BooleanArray(targets.size) { false }

        val effectiveCap = maxPositionPct.coerceIn(0.05, 1.0)
        for (iter in 0 until targets.size) {
            var excess = 0.0
            for (i in working.indices) {
                if (!cappedFlags[i] && working[i] > effectiveCap + 1e-9) {
                    excess += (working[i] - effectiveCap)
                    working[i] = effectiveCap
                    cappedFlags[i] = true
                }
            }
            if (excess <= 1e-9) break
            val uncappedSum = working.indices.filter { !cappedFlags[it] }.sumOf { working[it] }
            if (uncappedSum <= 1e-9) break
            for (i in working.indices) {
                if (!cappedFlags[i]) {
                    working[i] += excess * (working[i] / uncappedSum)
                }
            }
        }

        val rows = targets.mapIndexed { idx, target ->
            val targetDollars = budget * working[idx]
            val wholeShares = floor(targetDollars / target.price.coerceAtLeast(0.01) + 1e-9).toInt()
            val actualDollars = roundCents(wholeShares * target.price)
            val actualPct = roundCents((actualDollars / budget) * 100.0)
            WeightAllocationRow(
                symbol = target.symbol,
                normalizedWeightPct = roundCents(normalized[idx] * 100.0),
                cappedWeightPct = roundCents(working[idx] * 100.0),
                price = roundCents(target.price),
                wholeShares = wholeShares,
                actualDollars = actualDollars,
                actualPct = actualPct,
                wasCapped = cappedFlags[idx]
            )
        }

        val totalInvested = roundCents(rows.sumOf { it.actualDollars })
        val unallocatedCash = roundCents((budget - totalInvested).coerceAtLeast(0.0))

        return WeightAllocationResult(
            budget = roundCents(budget),
            maxPositionPct = roundCents(effectiveCap * 100.0),
            rows = rows,
            totalInvested = totalInvested,
            unallocatedCash = unallocatedCash
        )
    }

    private fun roundCents(value: Double): Double = (value * 100.0).roundToInt() / 100.0
}
