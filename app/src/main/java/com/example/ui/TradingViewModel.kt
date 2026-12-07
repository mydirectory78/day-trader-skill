package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.auth.AuthManager
import com.example.auth.SignInOutcome
import com.example.data.FirestoreRepository
import com.example.data.GeminiAnalystRepository
import com.example.data.MarketDataRepository
import com.example.domain.AiMarketBrief
import com.example.domain.AlertsAndIntelEngine
import com.example.domain.CongressPtrFiling
import com.example.domain.CryptoEngine
import com.example.domain.CryptoTradeEstimate
import com.example.domain.DataFeedMode
import com.example.domain.EntrySignalResult
import com.example.domain.ExitPlanResult
import com.example.domain.MarketQuote
import com.example.domain.MarketType
import com.example.domain.NewsCatalystItem
import com.example.domain.OhlcvBar
import com.example.domain.PaperOrder
import com.example.domain.PortfolioConfig
import com.example.domain.PositionSizeResult
import com.example.domain.PositionSizerEngine
import com.example.domain.PriceAlertRule
import com.example.domain.QuarterlyFinancialMetric
import com.example.domain.RiskEngine
import com.example.domain.RiskReport
import com.example.domain.ScannerCandidate
import com.example.domain.ScannerEngine
import com.example.domain.ScannerSetupType
import com.example.domain.SignalEngine
import com.example.domain.StopRuleType
import com.example.domain.TimeMachineEngine
import com.example.domain.TimeMachineResult
import com.example.domain.WatchlistItem
import com.example.domain.WeightAllocationResult
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TradingUiState(
    val user: FirebaseUser? = null,
    val authStatusMessage: String? = null,
    val isSigningIn: Boolean = false,
    val preferLiveNetwork: Boolean = true,
    val selectedMarketFilter: MarketType? = null, // null = ALL
    val selectedScannerSetup: ScannerSetupType? = null, // null = ALL
    val selectedSymbol: String = "TSLA",
    val activeFeedMode: DataFeedMode = DataFeedMode.SIMULATED,
    val activeDataSource: String = "Repo Fixture: TSLA-2026-10-19-5m.json",
    val nyseSessionStatus: AlertsAndIntelEngine.NyseSessionStatus = AlertsAndIntelEngine.getNyseSessionStatus(),
    val quotes: List<MarketQuote> = emptyList(),
    val intraday5mBars: List<OhlcvBar> = emptyList(),
    val dailyScannerCandidates: List<ScannerCandidate> = emptyList(),
    val orbScannerCandidates: List<ScannerCandidate> = emptyList(),
    // Signals & Backtest state
    val orMinutes: Int = 15,
    val selectedStopRule: StopRuleType = StopRuleType.OR_MID,
    val selectedTargetR: Double = 1.0,
    val entrySignal: EntrySignalResult? = null,
    val exitPlan: ExitPlanResult? = null,
    val timeMachineTrials: Int = 2500,
    val timeMachineSeed: Long = 19L,
    val timeMachineResult: TimeMachineResult? = null,
    val isRunningTimeMachine: Boolean = false,
    // Position sizing, Risk, Crypto Spot & Futures, and Order Ticket state
    val portfolioConfig: PortfolioConfig = PortfolioConfig(),
    val tradeSide: String = "BUY",
    val customEntryPrice: Double = 364.18,
    val customStopPrice: Double = 358.32,
    val customTargetPrice: Double = 370.04,
    val customQuantity: Double = 8.0,
    val selectedLeverage: Int = CryptoEngine.DEFAULT_LEVERAGE, // 1x default, max 20x
    val positionSizeResult: PositionSizeResult? = null,
    val berkshireAllocation: WeightAllocationResult? = null,
    val cryptoEstimate: CryptoTradeEstimate? = null,
    val riskReport: RiskReport? = null,
    val paperOrders: List<PaperOrder> = emptyList(),
    val orderActionBanner: String? = null,
    // AI Analyst & Intel state
    val quarterlyFinancials: List<QuarterlyFinancialMetric> = emptyList(),
    val newsCatalysts: List<NewsCatalystItem> = emptyList(),
    val congressPtrFilings: List<CongressPtrFiling> = emptyList(),
    val aiBrief: AiMarketBrief? = null,
    val isGeneratingAiBrief: Boolean = false,
    val aiErrorMessage: String? = null,
    // Alerts & Watchlist state
    val alerts: List<PriceAlertRule> = emptyList(),
    val watchlist: List<WatchlistItem> = emptyList()
)

class TradingViewModel(application: Application) : AndroidViewModel(application) {

    val authManager = AuthManager(application)
    private val firestoreRepo = FirestoreRepository(application)
    private val geminiRepo = GeminiAnalystRepository()

    private val _uiState = MutableStateFlow(TradingUiState())
    val uiState: StateFlow<TradingUiState> = _uiState.asStateFlow()

    private var firestoreJobs = mutableListOf<Job>()

    init {
        refreshMarketDataAndEngines(symbol = "TSLA")
        observeAuthChanges()
        viewModelScope.launch {
            authManager.trySilentSignIn()
        }
    }

    private fun observeAuthChanges() {
        viewModelScope.launch {
            authManager.authState.collect { firebaseUser ->
                _uiState.update { it.copy(user = firebaseUser) }
                firestoreJobs.forEach { it.cancel() }
                firestoreJobs.clear()

                if (firebaseUser != null) {
                    firestoreRepo.seedDefaultWorkspaceIfNeeded(firebaseUser.uid)
                    firestoreJobs += viewModelScope.launch {
                        firestoreRepo.observePortfolioConfig(firebaseUser.uid).collect { cfg ->
                            _uiState.update { it.copy(portfolioConfig = cfg) }
                            recalculateSizingRiskAndCrypto()
                        }
                    }
                    firestoreJobs += viewModelScope.launch {
                        firestoreRepo.observeOrders(firebaseUser.uid).collect { orders ->
                            _uiState.update { it.copy(paperOrders = orders) }
                            recalculateSizingRiskAndCrypto()
                        }
                    }
                    firestoreJobs += viewModelScope.launch {
                        firestoreRepo.observeAlerts(firebaseUser.uid).collect { rules ->
                            _uiState.update { it.copy(alerts = rules) }
                        }
                    }
                    firestoreJobs += viewModelScope.launch {
                        firestoreRepo.observeWatchlist(firebaseUser.uid).collect { items ->
                            _uiState.update { it.copy(watchlist = items) }
                        }
                    }
                }
            }
        }
    }

    fun signInWithGoogle() {
        viewModelScope.launch {
            _uiState.update { it.copy(isSigningIn = true, authStatusMessage = null) }
            when (val outcome = authManager.signInWithGoogleButton()) {
                is SignInOutcome.Success -> {
                    _uiState.update {
                        it.copy(
                            isSigningIn = false,
                            user = outcome.user,
                            authStatusMessage = "Signed in as ${outcome.user.email ?: outcome.user.displayName}"
                        )
                    }
                }
                is SignInOutcome.Cancelled -> {
                    _uiState.update { it.copy(isSigningIn = false, authStatusMessage = "Sign-in cancelled.") }
                }
                is SignInOutcome.NoAccountsOnDevice -> {
                    _uiState.update {
                        it.copy(
                            isSigningIn = false,
                            authStatusMessage = "No Google account configured on this emulator yet. Add a Google account in device Settings to sync with Firestore."
                        )
                    }
                }
                is SignInOutcome.Failure -> {
                    _uiState.update { it.copy(isSigningIn = false, authStatusMessage = outcome.message) }
                }
            }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            authManager.signOut()
            _uiState.update { it.copy(authStatusMessage = "Signed out of cloud sync.") }
        }
    }

    fun setMarketFilter(marketType: MarketType?) {
        _uiState.update { it.copy(selectedMarketFilter = marketType) }
    }

    fun setScannerSetupFilter(setupType: ScannerSetupType?) {
        _uiState.update { it.copy(selectedScannerSetup = setupType) }
        rebuildScannerCandidates()
    }

    fun togglePreferLiveNetwork(preferLive: Boolean) {
        _uiState.update { it.copy(preferLiveNetwork = preferLive) }
        refreshMarketDataAndEngines(_uiState.value.selectedSymbol)
    }

    fun selectSymbol(symbol: String) {
        val clean = symbol.trim().uppercase()
        if (clean.isEmpty()) return
        refreshMarketDataAndEngines(clean)
    }

    fun refreshMarketDataAndEngines(symbol: String = _uiState.value.selectedSymbol) {
        viewModelScope.launch {
            val preferLive = _uiState.value.preferLiveNetwork
            val (bars5m, sourceDesc, feedMode) = MarketDataRepository.fetchIntraday5mBars(
                symbol = symbol,
                preferLiveNetwork = preferLive
            )
            val allQuotes = MarketDataRepository.getAllMarketQuotes(feedMode)
            val selectedQuote = allQuotes.find { it.symbol == symbol } ?: allQuotes.first()
            val metaType = selectedQuote.marketType

            // Evaluate 15m ORB Entry & Exit Plan
            val orMins = _uiState.value.orMinutes
            val stopRule = _uiState.value.selectedStopRule
            val targetR = _uiState.value.selectedTargetR

            val entryRes = SignalEngine.evaluateOrbEntry(
                symbol = symbol,
                bars5m = bars5m,
                orMinutes = orMins
            )
            val defaultEntryPrice = entryRes.triggerFillPrice ?: selectedQuote.price
            val exitRes = SignalEngine.computeExitPlan(
                symbol = symbol,
                entryPrice = defaultEntryPrice,
                entryTimeEt = entryRes.triggerTimeEt ?: "10:15",
                stopRule = stopRule,
                targetR = targetR,
                bars5m = bars5m,
                orMinutes = orMins
            )

            // Default leverage is always 1x when switching symbols
            val defaultSide = if (metaType == MarketType.CRYPTO_FUTURES) "LONG" else "BUY"
            val sizer = PositionSizerEngine.sizeTrade(
                symbol = symbol,
                marketType = metaType,
                entryPrice = exitRes.entryPrice,
                stopPrice = exitRes.stopPrice,
                targetPrice = exitRes.targetPrice,
                budget = _uiState.value.portfolioConfig.budget,
                maxLossPerTrade = _uiState.value.portfolioConfig.maxLossPerTrade,
                maxPositionPct = _uiState.value.portfolioConfig.maxPositionPct,
                maxOrderDollars = _uiState.value.portfolioConfig.maxOrderDollars,
                availableCash = _uiState.value.portfolioConfig.cash,
                cashBuffer = _uiState.value.portfolioConfig.cashBuffer,
                leverage = CryptoEngine.DEFAULT_LEVERAGE
            )

            val berkshire = PositionSizerEngine.allocatePortfolioWeights(
                targets = MarketDataRepository.BERKSHIRE_13F_TARGETS,
                budget = _uiState.value.portfolioConfig.budget,
                maxPositionPct = 0.30
            )

            val financials = MarketDataRepository.getSecQuarterlyFinancials(symbol)
            val news = MarketDataRepository.getNewsAnd8kCatalysts(symbol)
            val ptrs = MarketDataRepository.getCongressPtrDisclosures()

            _uiState.update {
                it.copy(
                    selectedSymbol = symbol,
                    activeFeedMode = feedMode,
                    activeDataSource = sourceDesc,
                    nyseSessionStatus = AlertsAndIntelEngine.getNyseSessionStatus(),
                    quotes = allQuotes,
                    intraday5mBars = bars5m,
                    entrySignal = entryRes,
                    exitPlan = exitRes,
                    tradeSide = defaultSide,
                    customEntryPrice = exitRes.entryPrice,
                    customStopPrice = exitRes.stopPrice,
                    customTargetPrice = exitRes.targetPrice,
                    customQuantity = sizer.recommendedQty.coerceAtLeast(if (metaType == MarketType.US_STOCK) 1.0 else 0.01),
                    selectedLeverage = CryptoEngine.DEFAULT_LEVERAGE,
                    positionSizeResult = sizer,
                    berkshireAllocation = berkshire,
                    quarterlyFinancials = financials,
                    newsCatalysts = news,
                    congressPtrFilings = ptrs,
                    aiBrief = null,
                    aiErrorMessage = null
                )
            }

            rebuildScannerCandidates()
            recalculateSizingRiskAndCrypto()
            runTimeMachineSimulation()
        }
    }

    private fun rebuildScannerCandidates() {
        val state = _uiState.value
        val dailyUniverse = MarketDataRepository.getDailySeriesUniverse()
        val dailyCandidates = ScannerEngine.scanDailyUniverse(
            symbolSeries = dailyUniverse,
            symbolMetadata = MarketDataRepository.SYMBOL_CATALOG,
            dataSource = state.activeDataSource,
            feedMode = state.activeFeedMode,
            requestedSetup = state.selectedScannerSetup
        )

        val intradayMap = MarketDataRepository.SYMBOL_CATALOG.keys.associateWith { sym ->
            MarketDataRepository.getBundledIntraday5mFixture(sym)
        }
        val orbCandidates = ScannerEngine.scanOrbIntraday(
            symbol5mBars = intradayMap,
            symbolMetadata = MarketDataRepository.SYMBOL_CATALOG,
            dataSource = state.activeDataSource,
            feedMode = state.activeFeedMode
        )

        _uiState.update {
            it.copy(
                dailyScannerCandidates = dailyCandidates,
                orbScannerCandidates = orbCandidates
            )
        }
    }

    fun updateSignalParameters(
        orMinutes: Int = _uiState.value.orMinutes,
        stopRule: StopRuleType = _uiState.value.selectedStopRule,
        targetR: Double = _uiState.value.selectedTargetR
    ) {
        val state = _uiState.value
        val entryRes = SignalEngine.evaluateOrbEntry(
            symbol = state.selectedSymbol,
            bars5m = state.intraday5mBars,
            orMinutes = orMinutes
        )
        val entryP = entryRes.triggerFillPrice ?: state.customEntryPrice
        val exitRes = SignalEngine.computeExitPlan(
            symbol = state.selectedSymbol,
            entryPrice = entryP,
            entryTimeEt = entryRes.triggerTimeEt ?: "10:15",
            stopRule = stopRule,
            targetR = targetR,
            bars5m = state.intraday5mBars,
            orMinutes = orMinutes
        )

        _uiState.update {
            it.copy(
                orMinutes = orMinutes,
                selectedStopRule = stopRule,
                selectedTargetR = targetR,
                entrySignal = entryRes,
                exitPlan = exitRes,
                customEntryPrice = exitRes.entryPrice,
                customStopPrice = exitRes.stopPrice,
                customTargetPrice = exitRes.targetPrice
            )
        }
        recalculateSizingRiskAndCrypto(autoUpdateQuantityFromSizer = true)
    }

    fun runTimeMachineSimulation(
        trials: Int = _uiState.value.timeMachineTrials,
        seed: Long = _uiState.value.timeMachineSeed
    ) {
        val state = _uiState.value
        _uiState.update {
            it.copy(
                isRunningTimeMachine = true,
                timeMachineTrials = trials.coerceIn(100, 10000),
                timeMachineSeed = seed
            )
        }
        viewModelScope.launch(Dispatchers.Default) {
            val hist = MarketDataRepository.getHistorical5mSessionsForTimeMachine(state.selectedSymbol)
            val result = TimeMachineEngine.runMonteCarloOrbBacktest(
                symbol = state.selectedSymbol,
                targetDateLabel = "2026-10-19 Session Replay",
                targetSessionBars = state.intraday5mBars,
                historicalSessions = hist,
                trials = trials.coerceIn(100, 10000),
                seed = seed,
                orMinutes = state.orMinutes,
                targetR = state.selectedTargetR
            )
            _uiState.update {
                it.copy(
                    timeMachineResult = result,
                    isRunningTimeMachine = false
                )
            }
        }
    }

    fun updateOrderParameters(
        side: String = _uiState.value.tradeSide,
        entryPrice: Double = _uiState.value.customEntryPrice,
        stopPrice: Double = _uiState.value.customStopPrice,
        targetPrice: Double = _uiState.value.customTargetPrice,
        quantity: Double = _uiState.value.customQuantity,
        leverage: Int = _uiState.value.selectedLeverage,
        autoSizeQty: Boolean = false
    ) {
        val clampedLeverage = leverage.coerceIn(1, CryptoEngine.MAX_FUTURES_LEVERAGE)
        _uiState.update {
            it.copy(
                tradeSide = side,
                customEntryPrice = entryPrice,
                customStopPrice = stopPrice,
                customTargetPrice = targetPrice,
                customQuantity = quantity,
                selectedLeverage = clampedLeverage,
                orderActionBanner = null
            )
        }
        recalculateSizingRiskAndCrypto(autoUpdateQuantityFromSizer = autoSizeQty)
    }

    private fun recalculateSizingRiskAndCrypto(autoUpdateQuantityFromSizer: Boolean = false) {
        val state = _uiState.value
        val symbol = state.selectedSymbol
        val (_, marketType) = MarketDataRepository.SYMBOL_CATALOG[symbol] ?: (symbol to MarketType.US_STOCK)
        val effLeverage = if (marketType == MarketType.CRYPTO_FUTURES) {
            state.selectedLeverage.coerceIn(1, CryptoEngine.MAX_FUTURES_LEVERAGE)
        } else {
            1
        }

        val existingSymbolDollars = state.paperOrders
            .filter { it.symbol.equals(symbol, ignoreCase = true) && it.status == "FILLED" }
            .sumOf { (it.qty * it.entryPrice) / it.leverage.coerceAtLeast(1) }

        val sizer = PositionSizerEngine.sizeTrade(
            symbol = symbol,
            marketType = marketType,
            entryPrice = state.customEntryPrice,
            stopPrice = state.customStopPrice,
            targetPrice = state.customTargetPrice,
            budget = state.portfolioConfig.budget,
            maxLossPerTrade = state.portfolioConfig.maxLossPerTrade,
            maxPositionPct = state.portfolioConfig.maxPositionPct,
            maxOrderDollars = state.portfolioConfig.maxOrderDollars,
            availableCash = state.portfolioConfig.cash,
            cashBuffer = state.portfolioConfig.cashBuffer,
            existingSymbolDollars = existingSymbolDollars,
            leverage = effLeverage
        )

        val activeQty = if (autoUpdateQuantityFromSizer && sizer.recommendedQty > 0) {
            sizer.recommendedQty
        } else {
            state.customQuantity
        }

        val quote = state.quotes.find { it.symbol == symbol }
        val cryptoEst = CryptoEngine.estimateTrade(
            symbol = symbol,
            marketType = marketType,
            side = state.tradeSide,
            entryPrice = state.customEntryPrice,
            stopPrice = state.customStopPrice,
            targetPrice = state.customTargetPrice,
            quantity = activeQty,
            leverage = effLeverage,
            fundingRate8hPct = quote?.fundingRate8hPct ?: 0.01
        )

        val riskRep = RiskEngine.evaluatePreTradeRisk(
            symbol = symbol,
            marketType = marketType,
            side = state.tradeSide,
            qty = activeQty,
            entryPrice = state.customEntryPrice,
            stopPrice = state.customStopPrice,
            targetPrice = state.customTargetPrice,
            leverage = effLeverage,
            config = state.portfolioConfig,
            existingOrdersToday = state.paperOrders
        )

        val berkshire = PositionSizerEngine.allocatePortfolioWeights(
            targets = MarketDataRepository.BERKSHIRE_13F_TARGETS,
            budget = state.portfolioConfig.budget,
            maxPositionPct = 0.30
        )

        _uiState.update {
            it.copy(
                customQuantity = activeQty,
                selectedLeverage = effLeverage,
                positionSizeResult = sizer,
                berkshireAllocation = berkshire,
                cryptoEstimate = cryptoEst,
                riskReport = riskRep
            )
        }
    }

    /**
     * Submits a paper order ONLY after passing all 14 pre-trade risk gates AND
     * verifying explicit single-order `"yes"` or `"yes <order_id>"` human confirmation.
     */
    fun executePaperOrderWithYesConfirmation(userConfirmationText: String) {
        val state = _uiState.value
        val risk = state.riskReport ?: return
        if (!risk.passedAllRequired) {
            _uiState.update {
                it.copy(orderActionBanner = "REJECTED: Order failed pre-trade risk checks. Fix failed gates first.")
            }
            return
        }

        val (validYes, grammarMsg) = RiskEngine.validateExplicitYesApproval(
            userInput = userConfirmationText,
            expectedOrderId = risk.orderFingerprintId
        )
        if (!validYes) {
            _uiState.update { it.copy(orderActionBanner = "REJECTED: $grammarMsg") }
            return
        }

        val symbol = state.selectedSymbol
        val (_, marketType) = MarketDataRepository.SYMBOL_CATALOG[symbol] ?: (symbol to MarketType.US_STOCK)
        val est = state.cryptoEstimate
        val marginReq = est?.initialMargin ?: (state.customQuantity * state.customEntryPrice)

        val newOrder = PaperOrder(
            id = risk.orderFingerprintId,
            userId = state.user?.uid ?: "local_paper_trader",
            orderId = risk.orderFingerprintId,
            symbol = symbol,
            marketType = marketType.name,
            side = state.tradeSide,
            qty = state.customQuantity,
            entryPrice = state.customEntryPrice,
            stopPrice = state.customStopPrice,
            targetPrice = state.customTargetPrice,
            leverage = state.selectedLeverage,
            feeDollars = (est?.takerFeeDollars ?: 0.0) * 2.0,
            slippageDollars = (est?.estimatedSlippageDollars ?: 0.0) * 2.0,
            liquidationPrice = est?.liquidationPrice ?: 0.0,
            status = "FILLED",
            approvedWithYes = true
        )

        val updatedCash = (state.portfolioConfig.cash - marginReq).coerceAtLeast(0.0)
        val updatedOrders = listOf(newOrder) + state.paperOrders

        _uiState.update {
            it.copy(
                paperOrders = updatedOrders,
                portfolioConfig = it.portfolioConfig.copy(cash = updatedCash),
                orderActionBanner = "PAPER ORDER FILLED • Ticket #${newOrder.orderId} (${newOrder.side} ${newOrder.qty} ${newOrder.symbol} @ $${newOrder.entryPrice})"
            )
        }
        recalculateSizingRiskAndCrypto()

        val uid = state.user?.uid
        if (uid != null) {
            viewModelScope.launch {
                firestoreRepo.submitApprovedPaperOrder(uid, newOrder, updatedCash)
            }
        }
    }

    fun closePaperPosition(order: PaperOrder) {
        val state = _uiState.value
        val latestPrice = state.quotes.find { it.symbol == order.symbol }?.price ?: order.entryPrice
        val isShort = order.side.uppercase() in listOf("SELL", "SHORT")
        val grossPnl = if (isShort) {
            (order.entryPrice - latestPrice) * order.qty
        } else {
            (latestPrice - order.entryPrice) * order.qty
        }
        val netPnl = grossPnl - order.feeDollars - order.slippageDollars
        val returnedMargin = (order.qty * order.entryPrice) / order.leverage.coerceAtLeast(1)
        val updatedCash = (state.portfolioConfig.cash + returnedMargin + netPnl).coerceAtLeast(0.0)

        val updatedList = state.paperOrders.map {
            if (it.orderId == order.orderId) it.copy(status = "CLOSED") else it
        }
        _uiState.update {
            it.copy(
                paperOrders = updatedList,
                portfolioConfig = it.portfolioConfig.copy(cash = updatedCash),
                orderActionBanner = "PAPER POSITION CLOSED • #${order.orderId} Net PnL $${(netPnl * 100.0).toInt() / 100.0}"
            )
        }
        recalculateSizingRiskAndCrypto()

        val uid = state.user?.uid
        if (uid != null) {
            viewModelScope.launch {
                firestoreRepo.closePaperOrder(uid, order, updatedCash)
            }
        }
    }

    fun updatePortfolioBudgetConfig(
        budget: Double,
        maxLossPerTrade: Double,
        maxOrderDollars: Double,
        cashBuffer: Double,
        minRewardRisk: Double
    ) {
        val current = _uiState.value.portfolioConfig
        val updated = current.copy(
            budget = budget.coerceAtLeast(100.0),
            maxLossPerTrade = maxLossPerTrade.coerceAtLeast(5.0),
            maxOrderDollars = maxOrderDollars.coerceAtLeast(50.0),
            cashBuffer = cashBuffer.coerceAtLeast(0.0),
            minRewardRisk = minRewardRisk.coerceAtLeast(0.5),
            paperTradingEnabled = true,
            liveTradingEnabled = false
        )
        _uiState.update { it.copy(portfolioConfig = updated) }
        recalculateSizingRiskAndCrypto(autoUpdateQuantityFromSizer = true)

        val uid = _uiState.value.user?.uid
        if (uid != null) {
            viewModelScope.launch {
                firestoreRepo.savePortfolioConfig(uid, updated)
            }
        }
    }

    fun requestGeminiMarketBrief(customQuestion: String = "") {
        val state = _uiState.value
        val quote = state.quotes.find { it.symbol == state.selectedSymbol } ?: return
        val entry = state.entrySignal ?: return
        val exit = state.exitPlan ?: return

        _uiState.update { it.copy(isGeneratingAiBrief = true, aiErrorMessage = null) }
        viewModelScope.launch {
            val result = geminiRepo.generateMarketBrief(
                quote = quote,
                entrySignal = entry,
                exitPlan = exit,
                quarterlyMetrics = state.quarterlyFinancials,
                catalysts = state.newsCatalysts,
                customQuestion = customQuestion
            )
            result.fold(
                onSuccess = { brief ->
                    _uiState.update { it.copy(aiBrief = brief, isGeneratingAiBrief = false) }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isGeneratingAiBrief = false,
                            aiErrorMessage = err.localizedMessage ?: "Gemini analysis temporarily unavailable."
                        )
                    }
                }
            )
        }
    }

    fun addAlertRule(symbol: String, kind: String, threshold: Double, note: String) {
        val id = "al_${System.currentTimeMillis()}"
        val rule = PriceAlertRule(
            id = id,
            userId = _uiState.value.user?.uid ?: "local",
            symbol = symbol.trim().uppercase(),
            kind = kind,
            threshold = threshold,
            note = note,
            status = "armed"
        )
        _uiState.update { it.copy(alerts = listOf(rule) + it.alerts) }
        _uiState.value.user?.uid?.let { uid ->
            viewModelScope.launch { firestoreRepo.saveAlertRule(uid, rule) }
        }
    }

    fun removeAlertRule(alertId: String) {
        _uiState.update { state -> state.copy(alerts = state.alerts.filterNot { it.id == alertId }) }
        _uiState.value.user?.uid?.let { uid ->
            viewModelScope.launch { firestoreRepo.deleteAlertRule(uid, alertId) }
        }
    }

    fun toggleWatchlistSymbol(symbol: String) {
        val clean = symbol.trim().uppercase()
        val existing = _uiState.value.watchlist.any { it.symbol.equals(clean, ignoreCase = true) }
        val (_, marketType) = MarketDataRepository.SYMBOL_CATALOG[clean] ?: (clean to MarketType.US_STOCK)
        if (existing) {
            _uiState.update { st -> st.copy(watchlist = st.watchlist.filterNot { it.symbol.equals(clean, ignoreCase = true) }) }
            _uiState.value.user?.uid?.let { uid ->
                viewModelScope.launch { firestoreRepo.removeWatchlistItem(uid, clean) }
            }
        } else {
            val item = WatchlistItem(
                id = clean,
                userId = _uiState.value.user?.uid ?: "local",
                symbol = clean,
                marketType = marketType.name,
                note = "${marketType.badge} Watchlist"
            )
            _uiState.update { st -> st.copy(watchlist = listOf(item) + st.watchlist) }
            _uiState.value.user?.uid?.let { uid ->
                viewModelScope.launch { firestoreRepo.addWatchlistItem(uid, clean, marketType, item.note) }
            }
        }
    }
}
