package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.MarketDataRepository
import com.example.ui.TradingUiState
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
fun AiAnalystAndIntelScreen(
    uiState: TradingUiState,
    onSelectSymbol: (String) -> Unit,
    onGenerateAiBrief: (String) -> Unit
) {
    var customQuestion by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Spacer(modifier = Modifier.height(4.dp)) }

        // Symbol Selector
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MarketDataRepository.SYMBOL_CATALOG.keys.forEach { sym ->
                    FilterChip(
                        selected = uiState.selectedSymbol == sym,
                        onClick = { onSelectSymbol(sym) },
                        label = { Text(sym) },
                        modifier = Modifier.testTag("analyst_sym_$sym")
                    )
                }
            }
        }

        // 1. Gemini AI Market & News Analyst Card (Firebase AI Logic)
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ElevatedCardBg)
                    .border(1.5.dp, CyanAccent, RoundedCornerShape(12.dp))
                    .padding(14.dp)
                    .testTag("gemini_ai_analyst_card")
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = "Gemini AI",
                                tint = CyanAccent,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "GEMINI AI MARKET & CATALYST ANALYST",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary
                            )
                        }
                        StatusPill(
                            text = "Firebase AI Logic",
                            bgColor = CyanAccent.copy(alpha = 0.2f),
                            textColor = CyanAccent
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedTextField(
                        value = customQuestion,
                        onValueChange = { customQuestion = it },
                        label = { Text("Optional focus question for ${uiState.selectedSymbol} (e.g. ORB volume, 8-K impact, leverage risk)") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ai_question_input"),
                        singleLine = true
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Button(
                        onClick = { onGenerateAiBrief(customQuestion) },
                        enabled = !uiState.isGeneratingAiBrief,
                        colors = ButtonDefaults.buttonColors(containerColor = CyanAccent),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("generate_ai_brief_button")
                    ) {
                        Text(
                            text = if (uiState.isGeneratingAiBrief) {
                                "Synthesizing Technicals, SEC XBRL & 8-K Filings..."
                            } else {
                                "Generate Institutional AI Market Brief for ${uiState.selectedSymbol}"
                            }
                        )
                    }

                    if (uiState.isGeneratingAiBrief) {
                        Spacer(modifier = Modifier.height(8.dp))
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = CyanAccent)
                    }

                    uiState.aiErrorMessage?.let { err ->
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Notice: $err",
                            style = MaterialTheme.typography.labelMedium,
                            color = AmberWarning
                        )
                    }

                    uiState.aiBrief?.let { brief ->
                        Spacer(modifier = Modifier.height(12.dp))
                        StatusPill(
                            text = "Regime: ${brief.marketRegime}",
                            bgColor = EmeraldBull.copy(alpha = 0.18f),
                            textColor = EmeraldBull
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        Text(
                            text = "Technical & Opening-Range Synopsis:",
                            style = MaterialTheme.typography.labelLarge,
                            color = CyanAccent
                        )
                        Text(
                            text = brief.technicalSynopsis,
                            style = MaterialTheme.typography.bodyLarge,
                            color = TextPrimary
                        )

                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "SEC XBRL Fundamentals & 8-K Catalyst Synthesis:",
                            style = MaterialTheme.typography.labelLarge,
                            color = CyanAccent
                        )
                        Text(
                            text = brief.fundamentalAndNewsCatalysts,
                            style = MaterialTheme.typography.bodyLarge,
                            color = TextPrimary
                        )

                        if (brief.keyRiskFactors.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Quantitative Risk Factors & Invalidation Levels:",
                                style = MaterialTheme.typography.labelLarge,
                                color = AmberWarning
                            )
                            brief.keyRiskFactors.forEach { risk ->
                                Text(
                                    text = "• $risk",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextPrimary
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Scenario Planning Notes:",
                            style = MaterialTheme.typography.labelLarge,
                            color = EmeraldBull
                        )
                        Text(
                            text = brief.educationalScenarioNotes,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )

                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Disclaimer: ${brief.disclaimer}",
                            style = MaterialTheme.typography.labelMedium,
                            color = AmberWarning
                        )
                    }
                }
            }
        }

        // 2. SEC EDGAR XBRL Quarterly Financials Table (Port of trader-analyst/facts.py)
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SlateSurface)
                    .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                    .padding(14.dp)
                    .testTag("sec_xbrl_facts_card")
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.TableChart,
                            contentDescription = "SEC XBRL",
                            tint = CyanAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "SEC EDGAR XBRL QUARTERLY FACTS (facts.py) • ${uiState.selectedSymbol}",
                            style = MaterialTheme.typography.labelLarge,
                            color = CyanAccent
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    uiState.quarterlyFinancials.forEach { q ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(ElevatedCardBg)
                                .padding(10.dp)
                        ) {
                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${q.fiscalLabel} (Period End ${q.periodEnd})",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TextPrimary
                                    )
                                    val yoy = q.revenueYoYPct ?: 0.0
                                    Text(
                                        text = "Rev $${q.revenueMillions}M (${if (yoy >= 0) "+" else ""}${yoy}% YoY)",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (yoy >= 0) EmeraldBull else CoralBear
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Gross: ${q.grossMarginPct}% • Op: ${q.operatingMarginPct}% • Net: ${q.netMarginPct}%",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = TextSecondary
                                    )
                                    Text(
                                        text = "Diluted EPS: $${q.dilutedEps}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = CyanAccent,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. News Analysis & SEC Form 8-K Catalyst Monitor (Port of trader-news/news.py)
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Newspaper,
                    contentDescription = "News & 8-K",
                    tint = CyanAccent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "BREAKING NEWS & SEC FORM 8-K MONITOR (news.py)",
                    style = MaterialTheme.typography.labelLarge,
                    color = CyanAccent
                )
            }
        }

        items(uiState.newsCatalysts, key = { it.id }) { news ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(SlateSurface)
                    .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                    .padding(12.dp)
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${news.symbol} • ${news.source}",
                            style = MaterialTheme.typography.labelMedium,
                            color = CyanAccent
                        )
                        StatusPill(
                            text = news.sentimentHint,
                            bgColor = if (news.sentimentHint == "BULLISH") EmeraldBull.copy(alpha = 0.18f) else AmberWarning.copy(alpha = 0.18f),
                            textColor = if (news.sentimentHint == "BULLISH") EmeraldBull else AmberWarning
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = news.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = news.summary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        news.tags.forEach { tag ->
                            StatusPill(
                                text = tag,
                                bgColor = ElevatedCardBg,
                                textColor = CyanAccent
                            )
                        }
                    }
                }
            }
        }

        // 4. US House Clerk STOCK Act Congress PTR Tracker (Port of trader-pelosi/ptr.py)
        item {
            Spacer(modifier = Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Gavel,
                    contentDescription = "Congress PTR",
                    tint = PurpleFutures,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "CONGRESSIONAL STOCK ACT PTR DISCLOSURES (ptr.py)",
                    style = MaterialTheme.typography.labelLarge,
                    color = PurpleFutures
                )
            }
        }

        items(uiState.congressPtrFilings, key = { it.docId }) { ptr ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(SlateSurface)
                    .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                    .padding(12.dp)
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${ptr.memberName} (${ptr.stateDistrict}) • ${ptr.ticker} ${ptr.assetCode}",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        StatusPill(
                            text = ptr.txType,
                            bgColor = if (ptr.txType.startsWith("P")) EmeraldBull.copy(alpha = 0.18f) else AmberWarning.copy(alpha = 0.18f),
                            textColor = if (ptr.txType.startsWith("P")) EmeraldBull else AmberWarning
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "${ptr.assetDescription} • Band: ${ptr.amountBand}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    Text(
                        text = "Tx Date: ${ptr.transactionDate} • Filed: ${ptr.filingDate} (Doc #${ptr.docId})",
                        style = MaterialTheme.typography.labelMedium,
                        color = CyanAccent
                    )
                    ptr.optionDetails?.let { opt ->
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "Contract Spec: $opt",
                            style = MaterialTheme.typography.labelMedium,
                            color = AmberWarning
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
    }
}
