package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.auth.configureAppCheck
import com.example.ui.TradingViewModel
import com.example.ui.components.SafetyAndDataHeaderBar
import com.example.ui.screens.AiAnalystAndIntelScreen
import com.example.ui.screens.AlertsAndAuditScreen
import com.example.ui.screens.DashboardAndScannerScreen
import com.example.ui.screens.SignalsAndTimeMachineScreen
import com.example.ui.screens.TradeAndRiskDeskScreen
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.NovaTradeTheme
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.TextSecondary

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Mandatory: configure Firebase App Check before any Firebase AI Logic or Firestore calls
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        setContent {
            NovaTradeTheme {
                NovaTradeMainApp()
            }
        }
    }
}

private enum class NavTab(val title: String, val icon: ImageVector, val tag: String) {
    MARKETS("Markets", Icons.Default.Dashboard, "nav_tab_markets"),
    SIGNALS("Signals & TM", Icons.Default.Analytics, "nav_tab_signals"),
    TRADE_DESK("Trade & Risk", Icons.Default.Security, "nav_tab_trade_desk"),
    AI_INTEL("AI & Intel", Icons.Default.AutoAwesome, "nav_tab_ai_intel"),
    ALERTS("Alerts & Config", Icons.Default.Notifications, "nav_tab_alerts")
}

@Composable
fun NovaTradeMainApp(viewModel: TradingViewModel = viewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }

    // BackHandler returns to the Markets Dashboard from secondary tabs
    BackHandler(enabled = selectedTabIndex != 0) {
        selectedTabIndex = 0
    }

    Scaffold(
        containerColor = ObsidianBg,
        bottomBar = {
            NavigationBar(
                containerColor = SlateSurface
            ) {
                NavTab.entries.forEachIndexed { index, tab ->
                    NavigationBarItem(
                        selected = selectedTabIndex == index,
                        onClick = { selectedTabIndex = index },
                        icon = {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.title
                            )
                        },
                        label = { Text(tab.title) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = CyanAccent,
                            selectedTextColor = CyanAccent,
                            unselectedIconColor = TextSecondary,
                            unselectedTextColor = TextSecondary
                        ),
                        modifier = Modifier.testTag(tab.tag)
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            SafetyAndDataHeaderBar(
                feedMode = uiState.activeFeedMode,
                dataSource = uiState.activeDataSource,
                nyseStatus = uiState.nyseSessionStatus,
                preferLiveNetwork = uiState.preferLiveNetwork,
                onToggleLiveNetwork = { viewModel.togglePreferLiveNetwork(it) },
                onRefresh = { viewModel.refreshMarketDataAndEngines() }
            )

            when (NavTab.entries[selectedTabIndex]) {
                NavTab.MARKETS -> DashboardAndScannerScreen(
                    uiState = uiState,
                    onSignInClick = { viewModel.signInWithGoogle() },
                    onSignOutClick = { viewModel.signOut() },
                    onSelectMarketFilter = { viewModel.setMarketFilter(it) },
                    onSelectScannerSetup = { viewModel.setScannerSetupFilter(it) },
                    onSelectSymbol = { viewModel.selectSymbol(it) },
                    onToggleWatchlist = { viewModel.toggleWatchlistSymbol(it) },
                    onNavigateToSignals = { selectedTabIndex = NavTab.SIGNALS.ordinal },
                    onNavigateToTradeDesk = { selectedTabIndex = NavTab.TRADE_DESK.ordinal }
                )

                NavTab.SIGNALS -> SignalsAndTimeMachineScreen(
                    uiState = uiState,
                    onSelectSymbol = { viewModel.selectSymbol(it) },
                    onUpdateSignalParams = { orMin, rule, rVal ->
                        viewModel.updateSignalParameters(orMin, rule, rVal)
                    },
                    onRunTimeMachine = { trials, seed ->
                        viewModel.runTimeMachineSimulation(trials, seed)
                    },
                    onSendSetupToTradeDesk = { selectedTabIndex = NavTab.TRADE_DESK.ordinal }
                )

                NavTab.TRADE_DESK -> TradeAndRiskDeskScreen(
                    uiState = uiState,
                    onUpdateOrderParams = { side, entry, stop, target, qty, lev, auto ->
                        viewModel.updateOrderParameters(side, entry, stop, target, qty, lev, auto)
                    },
                    onExecutePaperOrderWithYes = { yesInput ->
                        viewModel.executePaperOrderWithYesConfirmation(yesInput)
                    },
                    onClosePaperPosition = { order ->
                        viewModel.closePaperPosition(order)
                    }
                )

                NavTab.AI_INTEL -> AiAnalystAndIntelScreen(
                    uiState = uiState,
                    onSelectSymbol = { viewModel.selectSymbol(it) },
                    onGenerateAiBrief = { question ->
                        viewModel.requestGeminiMarketBrief(question)
                    }
                )

                NavTab.ALERTS -> AlertsAndAuditScreen(
                    uiState = uiState,
                    onAddAlert = { sym, kind, thresh, note ->
                        viewModel.addAlertRule(sym, kind, thresh, note)
                    },
                    onRemoveAlert = { id ->
                        viewModel.removeAlertRule(id)
                    },
                    onUpdateBudgetConfig = { budget, maxLoss, maxOrd, buffer, minRr ->
                        viewModel.updatePortfolioBudgetConfig(budget, maxLoss, maxOrd, buffer, minRr)
                    }
                )
            }
        }
    }
}
