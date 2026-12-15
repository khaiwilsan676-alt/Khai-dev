package com.hurry.voicechat

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Google Play one-time coin purchases. The server is the only authority that
 * credits coins: it verifies the purchase token with Google Play and stores
 * that token idempotently before acknowledging the purchase.
 */
internal class GooglePlayCoinBilling(
    context: Context,
    private val userId: String,
    private val onVerified: (JSONObject) -> Unit,
    private val onStatus: (String) -> Unit
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val productIds = listOf(
        "zyora_coins_100", "zyora_coins_299", "zyora_coins_499",
        "zyora_coins_600", "zyora_coins_800", "zyora_coins_1000"
    )
    private val products = mutableMapOf<String, ProductDetails>()
    private var connected = false

    private val client = BillingClient.newBuilder(appContext)
        .setListener { result, purchases ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK && purchases != null) {
                purchases.forEach(::processPurchase)
            } else if (result.responseCode != BillingClient.BillingResponseCode.USER_CANCELED) {
                onStatus("Google Play: ${result.debugMessage}")
            }
        }
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder().enableOneTimeProducts().build()
        )
        .build()

    fun connect() {
        if (connected || client.isReady) {
            connected = true
            loadProducts()
            restoreUnfinishedPurchases()
            return
        }
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    connected = true
                    loadProducts()
                    restoreUnfinishedPurchases()
                } else {
                    onStatus("Google Play Billing unavailable: ${result.debugMessage}")
                }
            }
            override fun onBillingServiceDisconnected() {
                connected = false
                onStatus("Google Play disconnected. Please retry.")
            }
        })
    }

    private fun loadProducts() {
        val requested = productIds.map {
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(it)
                .setProductType(BillingClient.ProductType.INAPP)
                .build()
        }
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(requested)
            .build()
        client.queryProductDetailsAsync(params) { result, query ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                products.clear()
                query.productDetailsList.forEach { products[it.productId] = it }
                val missing = productIds.filterNot(products::containsKey)
                if (missing.isNotEmpty()) {
                    onStatus("Add these one-time product IDs in Play Console: ${missing.joinToString()}")
                } else {
                    onStatus("Google Play products ready.")
                }
            } else {
                onStatus("Could not load Play products: ${result.debugMessage}")
            }
        }
    }

    fun launch(activity: Activity, productId: String) {
        if (!client.isReady) {
            onStatus("Connecting to Google Play. Please tap again.")
            connect()
            return
        }
        val details = products[productId]
        if (details == null) {
            onStatus("Product $productId is not available in Play Console yet.")
            loadProducts()
            return
        }
        val productParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(details)
            .build()
        val params = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productParams))
            .build()
        val result = client.launchBillingFlow(activity, params)
        if (result.responseCode != BillingClient.BillingResponseCode.OK &&
            result.responseCode != BillingClient.BillingResponseCode.USER_CANCELED
        ) {
            onStatus("Could not start payment: ${result.debugMessage}")
        }
    }

    private fun restoreUnfinishedPurchases() {
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()
        client.queryPurchasesAsync(params) { result, purchases ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                purchases.filter { it.purchaseState == Purchase.PurchaseState.PURCHASED }
                    .forEach(::processPurchase)
            }
        }
    }

    private fun processPurchase(purchase: Purchase) {
        if (purchase.purchaseState == Purchase.PurchaseState.PENDING) {
            onStatus("Payment is pending. Coins will be added after Google confirms it.")
            return
        }
        if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED) return
        val productId = purchase.products.firstOrNull() ?: return
        if (productId !in productIds) {
            onStatus("Unknown Zyora coin product. Contact support before retrying.")
            return
        }
        scope.launch {
            // Resolve the suspend Firebase token before entering the blocking HTTP dispatcher.
            val idToken = SocketIOConfig.getFirebaseIdToken()
            val result = if (idToken != null) {
                withContext(Dispatchers.IO) {
                    verifyOnServer(userId, productId, purchase.purchaseToken, idToken)
                }
            } else {
                null
            }
            if (result != null && result.optBoolean("success")) {
                onVerified(result)
                onStatus("Payment verified. Coins added to your wallet.")
            } else {
                onStatus("Payment received by Google, but server verification is pending. Reopen Wallet to retry; do not pay again.")
            }
        }
    }

    private fun verifyOnServer(
        userId: String,
        productId: String,
        token: String,
        idToken: String
    ): JSONObject? {
        return runCatching {
            val connection = (URL("https://zyora-server-emo9.onrender.com/api/wallet/google-play/verify")
                .openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20000
                readTimeout = 30000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Authorization", "Bearer $idToken")
                setRequestProperty("Cache-Control", "no-store")
            }
            try {
                val payload = JSONObject()
                    .put("userId", userId)
                    .put("productId", productId)
                    .put("purchaseToken", token)
                connection.outputStream.use {
                    it.write(payload.toString().toByteArray(Charsets.UTF_8))
                }
                val stream = if (connection.responseCode in 200..299) connection.inputStream else connection.errorStream
                val body = stream?.bufferedReader()?.use { it.readText() } ?: return null
                val response = JSONObject(body)
                if (connection.responseCode in 200..299) response else null
            } finally {
                connection.disconnect()
            }
        }.getOrNull()
    }

    fun close() {
        connected = false
        if (client.isReady) client.endConnection()
    }
}
