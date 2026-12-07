package com.example.data

import android.content.Context
import android.util.Log
import com.example.R
import com.example.domain.MarketType
import com.example.domain.PaperOrder
import com.example.domain.PortfolioConfig
import com.example.domain.PriceAlertRule
import com.example.domain.WatchlistItem
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import org.json.JSONObject

class FirestoreRepository(context: Context) {

    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(
        context.getString(R.string.firestore_database_id)
    )

    private fun handleFirestoreError(
        error: Exception,
        operationType: String,
        path: String
    ) {
        val currentUser = FirebaseAuth.getInstance().currentUser
        val errorInfo = JSONObject().apply {
            put("error", error.message ?: "Unknown Firestore error")
            if (error is FirebaseFirestoreException) {
                put("code", error.code.name)
            }
            put("operationType", operationType)
            put("path", path)
            put("authInfo", JSONObject().apply {
                put("userId", currentUser?.uid ?: "unauthenticated")
                put("email", currentUser?.email ?: "")
                put("emailVerified", currentUser?.isEmailVerified ?: false)
                put("isAnonymous", currentUser?.isAnonymous ?: false)
            })
        }
        Log.e("FirestoreError", errorInfo.toString())
    }

    fun observePortfolioConfig(userId: String): Flow<PortfolioConfig> = callbackFlow {
        val path = "users/$userId/portfolios/default"
        val registration = db.document(path)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    handleFirestoreError(error, "GET", path)
                    return@addSnapshotListener
                }
                val config = snapshot?.toObject(PortfolioConfig::class.java)
                    ?: PortfolioConfig(id = "default", userId = userId)
                trySend(config)
            }
        awaitClose { registration.remove() }
    }

    fun observeOrders(userId: String): Flow<List<PaperOrder>> = callbackFlow {
        val path = "users/$userId/orders"
        val registration = db.collection(path)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    handleFirestoreError(error, "LIST", path)
                    return@addSnapshotListener
                }
                val orders = snapshot?.toObjects(PaperOrder::class.java) ?: emptyList()
                trySend(orders)
            }
        awaitClose { registration.remove() }
    }

    fun observeAlerts(userId: String): Flow<List<PriceAlertRule>> = callbackFlow {
        val path = "users/$userId/alerts"
        val registration = db.collection(path)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    handleFirestoreError(error, "LIST", path)
                    return@addSnapshotListener
                }
                val alerts = snapshot?.toObjects(PriceAlertRule::class.java) ?: emptyList()
                trySend(alerts)
            }
        awaitClose { registration.remove() }
    }

    fun observeWatchlist(userId: String): Flow<List<WatchlistItem>> = callbackFlow {
        val path = "users/$userId/watchlists"
        val registration = db.collection(path)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    handleFirestoreError(error, "LIST", path)
                    return@addSnapshotListener
                }
                val items = snapshot?.toObjects(WatchlistItem::class.java) ?: emptyList()
                trySend(items)
            }
        awaitClose { registration.remove() }
    }

    suspend fun seedDefaultWorkspaceIfNeeded(userId: String): Result<Unit> = runCatching {
        val portfolioPath = "users/$userId/portfolios/default"
        try {
            val doc = db.document(portfolioPath).get().await()
            if (!doc.exists()) {
                val defaultConfig = PortfolioConfig(
                    id = "default",
                    userId = userId,
                    cash = 25000.0,
                    budget = 5000.0,
                    maxLossPerTrade = 50.0,
                    maxPositionPct = 0.25,
                    maxOrderDollars = 2500.0,
                    cashBuffer = 1000.0,
                    minRewardRisk = 1.5,
                    maxDailyLoss = 150.0,
                    maxTradesPerDay = 4,
                    defaultLeverage = 1,
                    maxLeverage = 20,
                    paperTradingEnabled = true,
                    liveTradingEnabled = false
                )
                db.document(portfolioPath).set(defaultConfig).await()
            }

            val watchlistPath = "users/$userId/watchlists"
            val watchlistSnap = db.collection(watchlistPath).limit(1).get().await()
            if (watchlistSnap.isEmpty) {
                val defaults = listOf(
                    WatchlistItem(id = "TSLA", userId = userId, symbol = "TSLA", marketType = MarketType.US_STOCK.name, note = "15m ORB Flagship Setup"),
                    WatchlistItem(id = "AAPL", userId = userId, symbol = "AAPL", marketType = MarketType.US_STOCK.name, note = "Berkshire Top Holding • 20D High Watch"),
                    WatchlistItem(id = "NVDA", userId = userId, symbol = "NVDA", marketType = MarketType.US_STOCK.name, note = "AI Semiconductor Momentum + Congress PTR"),
                    WatchlistItem(id = "BTC-USDT", userId = userId, symbol = "BTC-USDT", marketType = MarketType.CRYPTO_SPOT.name, note = "Bitcoin Spot Core"),
                    WatchlistItem(id = "BTC-PERP", userId = userId, symbol = "BTC-PERP", marketType = MarketType.CRYPTO_FUTURES.name, note = "Bitcoin Perpetual Futures (1x-20x)"),
                    WatchlistItem(id = "ETH-PERP", userId = userId, symbol = "ETH-PERP", marketType = MarketType.CRYPTO_FUTURES.name, note = "Ethereum Perpetual Futures (1x-20x)")
                )
                for (item in defaults) {
                    db.collection(watchlistPath).document(item.id).set(item).await()
                }
            }

            val alertsPath = "users/$userId/alerts"
            val alertsSnap = db.collection(alertsPath).limit(1).get().await()
            if (alertsSnap.isEmpty) {
                val defaultAlerts = listOf(
                    PriceAlertRule(id = "al_tsla_target", userId = userId, symbol = "TSLA", kind = "target", threshold = 370.04, note = "TSLA Oct 19 ORB +1R Target", status = "armed"),
                    PriceAlertRule(id = "al_tsla_stop", userId = userId, symbol = "TSLA", kind = "stop", threshold = 358.32, note = "TSLA ORB Midpoint Protective Stop", status = "armed"),
                    PriceAlertRule(id = "al_btc_breakout", userId = userId, symbol = "BTC-USDT", kind = "above", threshold = 95000.0, note = "BTC Spot Breakout Trigger", status = "armed"),
                    PriceAlertRule(id = "al_nyse_bell", userId = userId, symbol = "NYSE", kind = "opening_bell", threshold = 930.0, note = "NYSE 09:30 ET Opening Bell", status = "armed")
                )
                for (alert in defaultAlerts) {
                    db.collection(alertsPath).document(alert.id).set(alert).await()
                }
            }
        } catch (e: Exception) {
            handleFirestoreError(e, "WRITE", portfolioPath)
            throw e
        }
    }

    suspend fun savePortfolioConfig(userId: String, config: PortfolioConfig): Result<Unit> = runCatching {
        val path = "users/$userId/portfolios/default"
        try {
            val safeConfig = config.copy(
                id = "default",
                userId = userId,
                paperTradingEnabled = true,
                liveTradingEnabled = false, // Hard safety enforcement
                defaultLeverage = config.defaultLeverage.coerceIn(1, 20),
                maxLeverage = config.maxLeverage.coerceIn(1, 20)
            )
            db.document(path).set(safeConfig).await()
        } catch (e: Exception) {
            handleFirestoreError(e, "WRITE", path)
            throw e
        }
    }

    suspend fun submitApprovedPaperOrder(
        userId: String,
        order: PaperOrder,
        updatedCash: Double
    ): Result<Unit> = runCatching {
        require(order.approvedWithYes) { "Order must have explicit 'yes' human confirmation." }
        require(order.leverage in 1..20) { "Futures leverage must be between 1x and 20x." }
        val orderPath = "users/$userId/orders/${order.orderId}"
        val portfolioPath = "users/$userId/portfolios/default"
        try {
            val safeOrder = order.copy(
                id = order.orderId,
                userId = userId,
                approvedWithYes = true
            )
            db.document(orderPath).set(safeOrder).await()
            db.document(portfolioPath).update("cash", updatedCash.coerceAtLeast(0.0)).await()
        } catch (e: Exception) {
            handleFirestoreError(e, "CREATE", orderPath)
            throw e
        }
    }

    suspend fun closePaperOrder(
        userId: String,
        order: PaperOrder,
        returnedCashWithPnl: Double
    ): Result<Unit> = runCatching {
        val orderPath = "users/$userId/orders/${order.orderId}"
        val portfolioPath = "users/$userId/portfolios/default"
        try {
            val closed = order.copy(status = "CLOSED")
            db.document(orderPath).set(closed).await()
            db.document(portfolioPath).update("cash", returnedCashWithPnl.coerceAtLeast(0.0)).await()
        } catch (e: Exception) {
            handleFirestoreError(e, "UPDATE", orderPath)
            throw e
        }
    }

    suspend fun saveAlertRule(userId: String, rule: PriceAlertRule): Result<Unit> = runCatching {
        val docId = rule.id.ifBlank { "al_${System.currentTimeMillis()}" }
        val path = "users/$userId/alerts/$docId"
        try {
            db.document(path).set(rule.copy(id = docId, userId = userId)).await()
        } catch (e: Exception) {
            handleFirestoreError(e, "WRITE", path)
            throw e
        }
    }

    suspend fun deleteAlertRule(userId: String, alertId: String): Result<Unit> = runCatching {
        val path = "users/$userId/alerts/$alertId"
        try {
            db.document(path).delete().await()
        } catch (e: Exception) {
            handleFirestoreError(e, "DELETE", path)
            throw e
        }
    }

    suspend fun addWatchlistItem(userId: String, symbol: String, marketType: MarketType, note: String): Result<Unit> = runCatching {
        val clean = symbol.trim().uppercase()
        val path = "users/$userId/watchlists/$clean"
        try {
            val item = WatchlistItem(
                id = clean,
                userId = userId,
                symbol = clean,
                marketType = marketType.name,
                note = note
            )
            db.document(path).set(item).await()
        } catch (e: Exception) {
            handleFirestoreError(e, "CREATE", path)
            throw e
        }
    }

    suspend fun removeWatchlistItem(userId: String, symbol: String): Result<Unit> = runCatching {
        val path = "users/$userId/watchlists/${symbol.trim().uppercase()}"
        try {
            db.document(path).delete().await()
        } catch (e: Exception) {
            handleFirestoreError(e, "DELETE", path)
            throw e
        }
    }
}
