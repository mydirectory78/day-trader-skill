package com.example.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Direct Kotlin port of:
 * - `trader-alerts/alerts.py` (NYSE 2026–2027 holiday/early-close calendar & price/bell alert engine)
 * - `trader-analyst/facts.py` (SEC EDGAR XBRL quarterly financial metrics & YoY engine)
 * - `trader-news/news.py` (SEC 8-K item mapper & keyword catalyst tagger)
 * - `trader-pelosi/ptr.py` (US House Clerk STOCK Act Periodic Transaction Report parser)
 * (MIT License, Copyright (c) 2026 Jake Schincariol)
 */
object AlertsAndIntelEngine {

    private val NY_ZONE = ZoneId.of("America/New_York")

    // Exact NYSE 2026–2027 holiday calendar from trader-alerts/alerts.py
    val NYSE_HOLIDAYS = mapOf(
        "2026-01-01" to "New Year's Day",
        "2026-01-19" to "Martin Luther King, Jr. Day",
        "2026-02-16" to "Washington's Birthday",
        "2026-04-03" to "Good Friday",
        "2026-05-25" to "Memorial Day",
        "2026-06-19" to "Juneteenth National Independence Day",
        "2026-07-03" to "Independence Day (Observed)",
        "2026-09-07" to "Labor Day",
        "2026-11-26" to "Thanksgiving Day",
        "2026-12-25" to "Christmas Day",
        "2027-01-01" to "New Year's Day",
        "2027-01-18" to "Martin Luther King, Jr. Day",
        "2027-02-15" to "Washington's Birthday",
        "2027-03-26" to "Good Friday",
        "2027-05-31" to "Memorial Day",
        "2027-06-18" to "Juneteenth (Observed)",
        "2027-07-05" to "Independence Day (Observed)",
        "2027-09-06" to "Labor Day",
        "2027-11-25" to "Thanksgiving Day",
        "2027-12-24" to "Christmas Day (Observed)"
    )

    // Exact NYSE 13:00 ET early-close sessions from trader-alerts/alerts.py
    val NYSE_EARLY_CLOSES = mapOf(
        "2026-11-27" to "Day after Thanksgiving (1:00 PM ET Early Close)",
        "2026-12-24" to "Christmas Eve (1:00 PM ET Early Close)",
        "2027-11-26" to "Day after Thanksgiving (1:00 PM ET Early Close)"
    )

    // Exact SEC Form 8-K item descriptions from trader-news/news.py
    val SEC_8K_ITEMS = mapOf(
        "1.01" to "Entry into a Material Definitive Agreement",
        "1.02" to "Termination of a Material Definitive Agreement",
        "2.01" to "Completion of Acquisition or Disposition of Assets",
        "2.02" to "Results of Operations and Financial Condition (Earnings)",
        "2.03" to "Creation of a Direct Financial Obligation",
        "2.05" to "Costs Associated with Exit or Disposal Activities",
        "2.06" to "Material Impairments",
        "3.01" to "Notice of Delisting or Failure to Satisfy Listing Rule",
        "4.01" to "Changes in Registrant's Certifying Accountant",
        "4.02" to "Non-Reliance on Previously Issued Financial Statements",
        "5.02" to "Departure/Election of Directors or Principal Officers",
        "5.03" to "Amendments to Articles of Incorporation or Bylaws",
        "5.07" to "Submission of Matters to a Vote of Security Holders",
        "7.01" to "Regulation FD Disclosure",
        "8.01" to "Other Material Events",
        "9.01" to "Financial Statements and Exhibits"
    )

    data class NyseSessionStatus(
        val currentTimeEt: String,
        val currentDateEt: String,
        val sessionState: String, // "REGULAR SESSION OPEN", "PRE-MARKET", "AFTER-HOURS", "WEEKEND", "HOLIDAY"
        val detailNote: String,
        val closeTimeEt: String
    )

    /**
     * Port of NYSE session clock & calendar evaluator in `trader-alerts/alerts.py`.
     */
    fun getNyseSessionStatus(now: ZonedDateTime = ZonedDateTime.now(NY_ZONE)): NyseSessionStatus {
        val nyNow = now.withZoneSameInstant(NY_ZONE)
        val dateStr = nyNow.toLocalDate().format(DateTimeFormatter.ISO_LOCAL_DATE)
        val timeStr = nyNow.toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm:ss"))
        val dow = nyNow.dayOfWeek
        val earlyCloseNote = NYSE_EARLY_CLOSES[dateStr]
        val closeTime = if (earlyCloseNote != null) LocalTime.of(13, 0) else LocalTime.of(16, 0)
        val closeLabel = if (earlyCloseNote != null) "13:00 ET" else "16:00 ET"

        val holidayName = NYSE_HOLIDAYS[dateStr]
        if (holidayName != null) {
            return NyseSessionStatus(
                currentTimeEt = "$timeStr ET",
                currentDateEt = dateStr,
                sessionState = "NYSE HOLIDAY ($holidayName)",
                detailNote = "US Equities closed for $holidayName • Crypto Spot & Futures open 24/7",
                closeTimeEt = closeLabel
            )
        }
        if (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY) {
            return NyseSessionStatus(
                currentTimeEt = "$timeStr ET",
                currentDateEt = dateStr,
                sessionState = "WEEKEND (CRYPTO 24/7 ACTIVE)",
                detailNote = "NYSE/NASDAQ closed for weekend • Crypto Spot & Perp Futures active",
                closeTimeEt = closeLabel
            )
        }

        val t = nyNow.toLocalTime()
        val state = when {
            t >= LocalTime.of(9, 30) && t < closeTime -> "NYSE REGULAR SESSION OPEN"
            t >= LocalTime.of(4, 0) && t < LocalTime.of(9, 30) -> "NYSE PRE-MARKET SESSION"
            t >= closeTime && t < LocalTime.of(20, 0) -> "NYSE AFTER-HOURS SESSION"
            else -> "NYSE OVERNIGHT (CRYPTO 24/7)"
        }
        val note = earlyCloseNote ?: "Regular NYSE/NASDAQ session 09:30–16:00 ET • Optimal ORB entry 09:45–15:30 ET"

        return NyseSessionStatus(
            currentTimeEt = "$timeStr ET",
            currentDateEt = dateStr,
            sessionState = state,
            detailNote = note,
            closeTimeEt = closeLabel
        )
    }

    /**
     * Port of `check_alert` in `trader-alerts/alerts.py`.
     * Evaluates whether an armed alert rule has triggered against the latest quote.
     */
    fun evaluateAlertRule(
        rule: PriceAlertRule,
        latestQuote: MarketQuote?
    ): Pair<Boolean, String> {
        if (rule.status != "armed") return false to "Alert is ${rule.status}."
        if (rule.kind == "opening_bell") {
            val status = getNyseSessionStatus()
            val fired = status.sessionState == "NYSE REGULAR SESSION OPEN"
            return fired to if (fired) "FIRE • NYSE Opening Bell active (${status.currentTimeEt})" else "ARMED • Waiting for 09:30 ET Opening Bell"
        }
        if (latestQuote == null) return false to "Waiting for market quote on ${rule.symbol}."

        val price = latestQuote.price
        return when (rule.kind) {
            "above", "target" -> {
                val hit = price >= rule.threshold
                val distPct = roundCents(((rule.threshold - price) / price) * 100.0)
                hit to if (hit) {
                    "FIRE • ${rule.symbol} $$price crossed above $${rule.threshold}"
                } else {
                    "ARMED • ${rule.symbol} $$price (${abs(distPct)}% below $${rule.threshold})"
                }
            }
            "below", "stop" -> {
                val hit = price <= rule.threshold
                val distPct = roundCents(((price - rule.threshold) / price) * 100.0)
                hit to if (hit) {
                    "FIRE • ${rule.symbol} $$price dropped to/below $${rule.threshold}"
                } else {
                    "ARMED • ${rule.symbol} $$price (${abs(distPct)}% above $${rule.threshold})"
                }
            }
            "pct_move" -> {
                val hit = abs(latestQuote.changePct) >= abs(rule.threshold)
                hit to if (hit) {
                    "FIRE • ${rule.symbol} moved ${latestQuote.changePct}% (threshold ±${rule.threshold}%)"
                } else {
                    "ARMED • ${rule.symbol} at ${latestQuote.changePct}% (watching ±${rule.threshold}%)"
                }
            }
            else -> false to "ARMED"
        }
    }

    /**
     * Port of keyword & 8-K item tagger in `trader-news/news.py`.
     */
    fun classifyHeadlineTags(title: String, summary: String, itemCodes: List<String> = emptyList()): List<String> {
        val tags = mutableListOf<String>()
        for (code in itemCodes) {
            val label = SEC_8K_ITEMS[code]
            if (label != null) tags.add("8-K $code: $label") else tags.add("8-K ITEM $code")
        }
        val combined = "$title $summary".lowercase()
        val keywordMap = listOf(
            "EARNINGS" to listOf("earnings", "eps", "quarterly results", "revenue", "10-q", "10-k", "2.02"),
            "GUIDANCE" to listOf("guidance", "outlook", "forecast", "raises", "lowers"),
            "M&A / DEAL" to listOf("acquire", "acquisition", "merger", "buyout", "definitive agreement"),
            "SEC / LEGAL" to listOf("subpoena", "investigation", "doj", "sec ", "settlement", "lawsuit"),
            "FDA / PRODUCT" to listOf("fda", "approval", "phase 3", "launch", "delivery", "deliveries", "fsd", "robotaxi"),
            "ANALYST RATING" to listOf("upgrade", "downgrade", "price target", "overweight", "underweight"),
            "MACRO / FED" to listOf("fomc", "rate cut", "cpi", "inflation", "treasury", "etf inflow")
        )
        for ((tag, keywords) in keywordMap) {
            if (keywords.any { combined.contains(it) }) {
                tags.add(tag)
            }
        }
        if (tags.isEmpty()) tags.add("MARKET UPDATE")
        return tags.distinct()
    }

    private fun roundCents(value: Double): Double = (value * 100.0).roundToInt() / 100.0
}
