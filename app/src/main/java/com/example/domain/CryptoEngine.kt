package com.example.domain

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Crypto Spot & Crypto Perpetual Futures Engine for NOVA TRADE AI.
 * Enforces:
 * - Default leverage: 1x
 * - Maximum Futures leverage: 20x
 * - Maker / Taker fees, orderbook slippage, 8h funding rate impact, maintenance margin,
 *   and exact liquidation price estimation with stop-before-liquidation verification.
 */
object CryptoEngine {

    const val DEFAULT_LEVERAGE = 1
    const val MAX_FUTURES_LEVERAGE = 20

    // Standard exchange fee schedules (e.g. Binance / institutional tier)
    const val SPOT_MAKER_FEE_RATE = 0.0008     // 0.08% (8 bps)
    const val SPOT_TAKER_FEE_RATE = 0.0010     // 0.10% (10 bps)
    const val FUTURES_MAKER_FEE_RATE = 0.0002  // 0.02% (2 bps)
    const val FUTURES_TAKER_FEE_RATE = 0.0005  // 0.05% (5 bps)

    /**
     * Computes complete friction (fees, slippage, funding), margin, and liquidation estimates
     * for Crypto Spot, Crypto Perpetual Futures (1x..20x), or US Stocks.
     */
    fun estimateTrade(
        symbol: String,
        marketType: MarketType,
        side: String,
        entryPrice: Double,
        stopPrice: Double,
        targetPrice: Double,
        quantity: Double,
        leverage: Int = DEFAULT_LEVERAGE,
        fundingRate8hPct: Double = 0.01 // 0.01% per 8 hours default
    ): CryptoTradeEstimate {
        val clampedLeverage = when (marketType) {
            MarketType.CRYPTO_FUTURES -> leverage.coerceIn(1, MAX_FUTURES_LEVERAGE)
            else -> 1
        }
        val safeEntry = entryPrice.coerceAtLeast(0.01)
        val safeQty = quantity.coerceAtLeast(0.0)
        val notional = roundCents(safeEntry * safeQty)
        val initialMargin = roundCents(notional / clampedLeverage)

        // Maintenance margin rate scales modestly with notional & leverage tier (0.5% base)
        val maintenanceMarginRate = when {
            marketType != MarketType.CRYPTO_FUTURES -> 0.0
            notional <= 50_000.0 -> 0.005 // 0.50%
            notional <= 250_000.0 -> 0.010 // 1.00%
            else -> 0.020 // 2.00%
        }
        val maintenanceMarginDollars = roundCents(notional * maintenanceMarginRate)

        val (makerRate, takerRate) = when (marketType) {
            MarketType.CRYPTO_SPOT -> SPOT_MAKER_FEE_RATE to SPOT_TAKER_FEE_RATE
            MarketType.CRYPTO_FUTURES -> FUTURES_MAKER_FEE_RATE to FUTURES_TAKER_FEE_RATE
            MarketType.US_STOCK -> 0.0001 to 0.0002 // SEC/TAF + ECN fee estimate
        }

        val makerFee = roundCents(notional * makerRate)
        val takerFee = roundCents(notional * takerRate)

        // Slippage scales with notional size and market type (3 bps base + 1 bp per $10k notional)
        val slippageBps = roundCents(
            (if (marketType == MarketType.US_STOCK) 2.0 else 3.5) + (notional / 10_000.0)
        )
        val slippageDollars = roundCents(notional * (slippageBps / 10_000.0))

        // Funding rate only applies to Perpetual Futures (charged every 8 hours)
        val effFunding8hPct = if (marketType == MarketType.CRYPTO_FUTURES) fundingRate8hPct else 0.0
        val fundingPer8h = roundCents(notional * (abs(effFunding8hPct) / 100.0))
        val fundingPer24h = roundCents(fundingPer8h * 3.0)

        // Round-trip friction = Entry Taker Fee + Exit Taker Fee + 2x Slippage + 8h Funding
        val roundTripFriction = roundCents((takerFee * 2.0) + (slippageDollars * 2.0) + fundingPer8h)

        val isShort = side.uppercase() in listOf("SELL", "SHORT")

        // Liquidation price calculation for Perpetual Futures
        val liquidationPrice: Double? = if (marketType == MarketType.CRYPTO_FUTURES && clampedLeverage > 1) {
            val invLev = 1.0 / clampedLeverage.toDouble()
            val feeBuffer = takerRate * 2.0
            val rawLiq = if (!isShort) {
                // Long liquidation: Entry * (1 - 1/L + MMR + feeBuffer)
                safeEntry * (1.0 - invLev + maintenanceMarginRate + feeBuffer)
            } else {
                // Short liquidation: Entry * (1 + 1/L - MMR - feeBuffer)
                safeEntry * (1.0 + invLev - maintenanceMarginRate - feeBuffer)
            }
            roundCents(max(0.01, rawLiq))
        } else {
            null
        }

        val distanceToLiqPct: Double? = liquidationPrice?.let { liq ->
            roundCents((abs(safeEntry - liq) / safeEntry) * 100.0)
        }

        // Verify protective stop triggers safely BEFORE liquidation price
        val stopBeforeLiqSafe: Boolean = if (liquidationPrice == null) {
            true
        } else if (!isShort) {
            stopPrice > liquidationPrice * 1.003 // 0.3% safety cushion above long liquidation
        } else {
            stopPrice < liquidationPrice * 0.997 // 0.3% safety cushion below short liquidation
        }

        val riskLevel = when {
            marketType != MarketType.CRYPTO_FUTURES || clampedLeverage == 1 -> LiquidationRiskLevel.NONE
            clampedLeverage in 2..5 -> LiquidationRiskLevel.LOW
            clampedLeverage in 6..10 -> LiquidationRiskLevel.MODERATE
            clampedLeverage in 11..15 -> LiquidationRiskLevel.HIGH
            else -> LiquidationRiskLevel.EXTREME
        }

        val warnings = mutableListOf<String>()
        if (leverage > MAX_FUTURES_LEVERAGE) {
            warnings.add("Requested ${leverage}x exceeds NOVA TRADE AI safety hard cap of ${MAX_FUTURES_LEVERAGE}x. Clamped to ${MAX_FUTURES_LEVERAGE}x.")
        }
        if (clampedLeverage >= 10) {
            warnings.add("HIGH LEVERAGE WARNING (${clampedLeverage}x): A ${distanceToLiqPct ?: 5.0}% adverse move will trigger forced exchange liquidation.")
        }
        if (!stopBeforeLiqSafe && liquidationPrice != null) {
            warnings.add("CRITICAL LIQUIDATION HAZARD: Stop-loss ($$stopPrice) is beyond estimated liquidation price ($$liquidationPrice)!")
        }
        if (marketType == MarketType.CRYPTO_FUTURES && fundingPer24h > initialMargin * 0.01) {
            warnings.add("Funding Drag Notice: 24h funding ($${fundingPer24h}) equals ${roundCents((fundingPer24h / initialMargin.coerceAtLeast(1.0)) * 100)}% of initial margin.")
        }

        return CryptoTradeEstimate(
            symbol = symbol,
            marketType = marketType,
            side = side.uppercase(),
            entryPrice = roundCents(safeEntry),
            stopPrice = roundCents(stopPrice),
            targetPrice = roundCents(targetPrice),
            quantity = safeQty,
            leverage = clampedLeverage,
            notionalValue = notional,
            initialMargin = initialMargin,
            maintenanceMarginRate = maintenanceMarginRate,
            maintenanceMarginDollars = maintenanceMarginDollars,
            makerFeeDollars = makerFee,
            takerFeeDollars = takerFee,
            estimatedSlippageBps = slippageBps,
            estimatedSlippageDollars = slippageDollars,
            fundingRate8hPct = effFunding8hPct,
            fundingCostPer8hDollars = fundingPer8h,
            fundingCostPer24hDollars = fundingPer24h,
            roundTripFrictionDollars = roundTripFriction,
            liquidationPrice = liquidationPrice,
            distanceToLiquidationPct = distanceToLiqPct,
            stopBeforeLiquidationSafe = stopBeforeLiqSafe,
            riskLevel = riskLevel,
            warnings = warnings
        )
    }

    private fun roundCents(value: Double): Double = (value * 100.0).roundToInt() / 100.0
}
