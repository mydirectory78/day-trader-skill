package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.MarketQuote
import com.example.domain.MarketType
import com.example.domain.ScannerCandidate
import com.example.domain.ScannerSetupType
import com.example.ui.TradingUiState
import com.example.ui.components.CandlestickOrbCanvasChart
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CoralBear
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.ElevatedCardBg
import com.example.ui.theme.EmeraldBull
import com.example.ui.theme.PurpleFutures
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardAndScannerScreen(
    uiState: TradingUiState,
    onSignInClick: () -> Unit,
    onSignOutClick: () -> Unit,
    onSelectMarketFilter: (MarketType?) -> Unit,
    onSelectScannerSetup: (ScannerSetupType?) -> Unit,
    onSelectSymbol: (String) -> Unit,
    onToggleWatchlist: (String) -> Unit,
    onNavigateToSignals: () -> Unit,
    onNavigateToTradeDesk: () -> Unit
) {
    val filteredQuotes = uiState.quotes.filter {
        uiState.selectedMarketFilter == null || it.marketType == uiState.selectedMarketFilter
    }
    val openPositionsCount = uiState.paperOrders.count { it.status == "FILLED" }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Spacer(modifier = Modifier.height(4.dp)) }

        // Cloud Auth & Sync Card
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ElevatedCardBg)
                    .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                    .padding(12.dp)
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (uiState.user != null) Icons.Default.CloudDone else Icons.Default.AccountCircle,
                                contentDescription = "Cloud Account",
                                tint = if (uiState.user != null) EmeraldBull else CyanAccent,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = if (uiState.user != null) {
                                        "Cloud Sync Active • ${uiState.user.email ?: uiState.user.displayName ?: "Authenticated"}"
                                    } else {
                                        "Firebase Cloud Portfolio & Alert Sync"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary
                                )
                                Text(
                                    text = if (uiState.user != null) {
                                        "Portfolios, paper tickets, watchlists & alerts synced to Firestore"
                                    } else {
                                        "Sign in with Google to persist paper trades, budgets & alerts across devices"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary
                                )
                            }
                        }

                        if (uiState.user == null) {
                            Button(
                                onClick = onSignInClick,
                                enabled = !uiState.isSigningIn,
                                colors = ButtonDefaults.buttonColors(containerColor = CyanAccent),
                                modifier = Modifier.testTag("google_sign_in_button")
                            ) {
                                Text(if (uiState.isSigningIn) "Signing in..." else "Google Sign-In")
                            }
                        } else {
                            OutlinedButton(
                                onClick = onSignOutClick,
                                modifier = Modifier.testTag("sign_out_button")
                            ) {
                                Text("Sign Out", color = TextSecondary)
                            }
                        }
                    }

                    uiState.authStatusMessage?.let { msg ->
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.labelMedium,
                            color = AmberWarning
                        )
                    }
                }
            }
        }

        // Portfolio Overview & Safety Summary Card
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SlateSurface)
                    .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                    .padding(14.dp)
                    .testTag("portfolio_overview_card")
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "PAPER PORTFOLIO & RISK GUARDRAILS",
                            style = MaterialTheme.typography.labelLarge,
                            color = CyanAccent
                        )
                        StatusPill(
                            text = "DEFAULT 1x • MAX 20x FUTURES",
                            bgColor = PurpleFutures.copy(alpha = 0.18f),
                            textColor = PurpleFutures
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        PortfolioMetricCell("Paper Cash", "$${formatMoney(uiState.portfolioConfig.cash)}")
                        PortfolioMetricCell("Trade Budget", "$${formatMoney(uiState.portfolioConfig.budget)}")
                        PortfolioMetricCell("Max Loss/Trade", "$${formatMoney(uiState.portfolioConfig.maxLossPerTrade)}")
                        PortfolioMetricCell("Open Tickets", "$openPositionsCount / ${uiState.portfolioConfig.maxTradesPerDay}")
                    }
                }
            }
        }

        // Active Symbol Hero Chart Preview
        item {
            CandlestickOrbCanvasChart(
                symbol = uiState.selectedSymbol,
                bars = uiState.intraday5mBars,
                entrySignal = uiState.entrySignal,
                exitPlan = uiState.exitPlan
            )
        }

        // Market Type Filter Bar
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = uiState.selectedMarketFilter == null,
                    onClick = { onSelectMarketFilter(null) },
                    label = { Text("All Markets (${uiState.quotes.size})") },
                    modifier = Modifier.testTag("filter_all_markets")
                )
                MarketType.entries.forEach { mType ->
                    FilterChip(
                        selected = uiState.selectedMarketFilter == mType,
                        onClick = { onSelectMarketFilter(mType) },
                        label = { Text(mType.displayName) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CyanAccent.copy(alpha = 0.22f),
                            selectedLabelColor = CyanAccent
                        ),
                        modifier = Modifier.testTag("filter_${mType.name.lowercase()}")
                    )
                }
            }
        }

        // Watchlist & Multi-Market Quotes Section
        item {
            Text(
                text = "MULTI-MARKET WATCHLIST & QUOTES (TAP TO ANALYZE)",
                style = MaterialTheme.typography.labelLarge,
                color = TextSecondary
            )
        }

        items(filteredQuotes, key = { it.symbol }) { quote ->
            val isSelected = quote.symbol == uiState.selectedSymbol
            val inWatchlist = uiState.watchlist.any { it.symbol.equals(quote.symbol, ignoreCase = true) }
            QuoteRowCard(
                quote = quote,
                isSelected = isSelected,
                inWatchlist = inWatchlist,
                onSelect = { onSelectSymbol(quote.symbol) },
                onToggleWatchlist = { onToggleWatchlist(quote.symbol) },
                onOpenSignals = {
                    onSelectSymbol(quote.symbol)
                    onNavigateToSignals()
                },
                onOpenTradeDesk = {
                    onSelectSymbol(quote.symbol)
                    onNavigateToTradeDesk()
                }
            )
        }

        // Market Scanner Section (ported from trader-scanner/scan.py)
        item {
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Radar,
                        contentDescription = "Scanner",
                        tint = CyanAccent,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "MARKET SCANNER (ORB 5M + DAILY SETUPS)",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                }
                Text(
                    text = "${uiState.dailyScannerCandidates.size + uiState.orbScannerCandidates.size} setups",
                    style = MaterialTheme.typography.labelMedium,
                    color = CyanAccent
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = uiState.selectedScannerSetup == null,
                    onClick = { onSelectScannerSetup(null) },
                    label = { Text("All Setups") }
                )
                ScannerSetupType.entries.forEach { setup ->
                    FilterChip(
                        selected = uiState.selectedScannerSetup == setup,
                        onClick = { onSelectScannerSetup(setup) },
                        label = { Text(setup.label) }
                    )
                }
            }
        }

        val combinedScannerList = buildList {
            if (uiState.selectedScannerSetup == null || uiState.selectedScannerSetup == ScannerSetupType.ORB_5M) {
                addAll(uiState.orbScannerCandidates.take(5))
            }
            addAll(uiState.dailyScannerCandidates)
        }.filter {
            uiState.selectedMarketFilter == null || it.marketType == uiState.selectedMarketFilter
        }

        items(combinedScannerList, key = { "${it.symbol}_${it.setupType.code}" }) { candidate ->
            ScannerCandidateCard(
                candidate = candidate,
                onLoadIntoDesk = {
                    onSelectSymbol(candidate.symbol)
                    onNavigateToTradeDesk()
                }
            )
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
    }
}

@Composable
private fun PortfolioMetricCell(label: String, value: String) {
    Column {
        Text(text = label, style = MaterialTheme.typography.labelMedium, color = TextSecondary)
        Spacer(modifier = Modifier.height(2.dp))
        Text(text = value, style = MaterialTheme.typography.labelLarge, color = TextPrimary)
    }
}

@Composable
private fun QuoteRowCard(
    quote: MarketQuote,
    isSelected: Boolean,
    inWatchlist: Boolean,
    onSelect: () -> Unit,
    onToggleWatchlist: () -> Unit,
    onOpenSignals: () -> Unit,
    onOpenTradeDesk: () -> Unit
) {
    val isUp = quote.changePct >= 0.0
    val moveColor = if (isUp) EmeraldBull else CoralBear
    val borderColor = if (isSelected) CyanAccent else BorderSubtle

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (isSelected) ElevatedCardBg else SlateSurface)
            .border(if (isSelected) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(10.dp))
            .clickable { onSelect() }
            .padding(12.dp)
            .testTag("quote_card_${quote.symbol}")
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onToggleWatchlist,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = if (inWatchlist) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                            contentDescription = "Toggle Watchlist",
                            tint = if (inWatchlist) AmberWarning else TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = quote.symbol,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            val badgeColor = when (quote.marketType) {
                                MarketType.US_STOCK -> CyanAccent
                                MarketType.CRYPTO_SPOT -> EmeraldBull
                                MarketType.CRYPTO_FUTURES -> PurpleFutures
                            }
                            StatusPill(
                                text = quote.marketType.badge,
                                bgColor = badgeColor.copy(alpha = 0.16f),
                                textColor = badgeColor
                            )
                        }
                        Text(
                            text = quote.name,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "$${formatMoney(quote.price)}",
                        style = MaterialTheme.typography.labelLarge,
                        color = TextPrimary
                    )
                    Text(
                        text = "${if (isUp) "+" else ""}${quote.changePct}% ($${quote.changeDollar})",
                        style = MaterialTheme.typography.labelMedium,
                        color = moveColor
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "RSI-14: ${quote.rsi14} • MA20: $${quote.ma20} • ATR: $${quote.atr14}" +
                        if (quote.marketType == MarketType.CRYPTO_FUTURES) " • 8h Fund: ${quote.fundingRate8hPct}%" else "",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusPill(
                        text = "Signals",
                        bgColor = CyanAccent.copy(alpha = 0.16f),
                        textColor = CyanAccent,
                        modifier = Modifier.clickable { onOpenSignals() }
                    )
                    StatusPill(
                        text = "Size & Trade",
                        bgColor = EmeraldBull.copy(alpha = 0.16f),
                        textColor = EmeraldBull,
                        modifier = Modifier.clickable { onOpenTradeDesk() }
                    )
                }
            }
        }
    }
}

@Composable
private fun ScannerCandidateCard(
    candidate: ScannerCandidate,
    onLoadIntoDesk: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(ElevatedCardBg)
            .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
            .padding(12.dp)
            .testTag("scanner_candidate_${candidate.symbol}_${candidate.setupType.code}")
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.TrendingUp,
                        contentDescription = null,
                        tint = EmeraldBull,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "${candidate.symbol} • ${candidate.setupType.label}",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                }
                StatusPill(
                    text = "Score ${candidate.score} • RVOL ${candidate.rvol}x",
                    bgColor = CyanAccent.copy(alpha = 0.16f),
                    textColor = CyanAccent
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = candidate.rationale,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Trigger $${candidate.triggerLevel} | Stop $${candidate.stopSuggestion} | Target $${candidate.targetSuggestion}",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary
                )
                StatusPill(
                    text = "Load Setup ->",
                    bgColor = EmeraldBull.copy(alpha = 0.22f),
                    textColor = EmeraldBull,
                    modifier = Modifier.clickable { onLoadIntoDesk() }
                )
            }
        }
    }
}

private fun formatMoney(value: Double): String = "%.2f".format(value)
