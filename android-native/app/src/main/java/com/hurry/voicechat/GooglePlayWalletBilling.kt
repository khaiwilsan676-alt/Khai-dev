package com.hurry.voicechat

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Handler
import android.os.Looper
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlinx.coroutines.runBlocking

/**
 * Google Play one-time consumable coin purchases.
 * The backend verifies each token with Google Play and credits MongoDB exactly once.
 */
class GooglePlayWalletBilling(
    context: Context,
    private val userId: String,
    private val onStatus: (String) -> Unit,
    private val onVerified: (JSONObject) -> Unit
) : PurchasesUpdatedListener {
    private val activity = context.findActivity()
    private val main = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val details = ConcurrentHashMap<String, ProductDetails>()
    private val verifying = ConcurrentHashMap.newKeySet<String>()
    @Volatile private var connected = false

    private val billingClient = BillingClient.newBuilder(context.applicationContext)
        .setListener(this)
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder().enableOneTimeProducts().build()
        )
        .build()

    init {
        connect()
    }

    private fun connect() {
        billingClient.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                connected = result.responseCode == BillingClient.BillingResponseCode.OK
                if (!connected) {
                    postStatus("Google Play Billing unavailable: ${result.debugMessage}")
                    return
                }
                loadProducts()
                recoverUnfinishedPurchases()
            }

            override fun onBillingServiceDisconnected() {
                connected = false
                postStatus("Google Play disconnected. Reconnecting…")
                main.postDelayed({ if (!billingClient.isReady) connect() }, 1500)
            }
        })
    }

    private fun loadProducts() {
        val ids = listOf(
            "zyora_coins_1", "zyora_coins_91", "zyora_coins_100", "zyora_coins_299", "zyora_coins_499",
            "zyora_coins_600", "zyora_coins_800", "zyora_coins_1000"
        )
        val products = ids.map {
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(it)
                .setProductType(BillingClient.ProductType.INAPP)
                .build()
        }
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(products)
            .build()
        billingClient.queryProductDetailsAsync(params) { result, queryResult ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                queryResult.productDetailsList.forEach { details[it.productId] = it }
                postStatus(if (details.isNotEmpty()) "Google Play ready" else "Coin products are not active in Play Console yet.")
            } else {
                postStatus("Could not load coin packages: ${result.debugMessage}")
            }
        }
    }

    fun launch(productId: String) {
        if (!connected || !billingClient.isReady) {
            postStatus("Google Play is connecting. Please try again in a moment.")
            if (!billingClient.isReady) connect()
            return
        }
        val product = details[productId]
        if (product == null) {
            loadProducts()
            postStatus("This coin package is not available in Google Play yet.")
            return
        }
        val host = activity
        if (host == null || host.isFinishing || host.isDestroyed) {
            postStatus("Please reopen the wallet and try again.")
            return
        }
        val productParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(product)
            .build()
        val params = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productParams))
            .build()
        val result = billingClient.launchBillingFlow(host, params)
        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            postStatus("Could not start Google Play payment: ${result.debugMessage}")
        }
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> purchases.orEmpty().forEach(::verifyPurchase)
            BillingClient.BillingResponseCode.USER_CANCELED -> postStatus("Payment cancelled.")
            else -> postStatus("Google Play payment error: ${result.debugMessage}")
        }
    }

    private fun recoverUnfinishedPurchases() {
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()
        billingClient.queryPurchasesAsync(params) { result, queryResult ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                queryResult
                    .filter { it.purchaseState == Purchase.PurchaseState.PURCHASED }
                    .forEach(::verifyPurchase)
            }
        }
    }

    private fun verifyPurchase(purchase: Purchase) {
        if (purchase.purchaseState == Purchase.PurchaseState.PENDING) {
            postStatus("Payment is pending. Coins will be added after Google confirms it.")
            return
        }
        if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED) return
        val productId = purchase.products.firstOrNull() ?: return
        val token = purchase.purchaseToken
        if (!verifying.add(token)) return
        postStatus("Payment received. Verifying securely…")
        executor.execute {
            try {
                val idToken = runBlocking { SocketIOConfig.getFirebaseIdToken() }
                    ?: throw IllegalStateException("Please sign in again to verify this purchase.")
                val connection = (URL("https://zyora-server-emo9.onrender.com/api/wallet/google-play/verify")
                    .openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 20000
                    readTimeout = 25000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    setRequestProperty("Authorization", "Bearer $idToken")
                    setRequestProperty("Cache-Control", "no-store")
                }
                try {
                    val body = JSONObject()
                        .put("userId", userId)
                        .put("productId", productId)
                        .put("purchaseToken", token)
                    connection.outputStream.use {
                        it.write(body.toString().toByteArray(Charsets.UTF_8))
                    }
                    val code = connection.responseCode
                    val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                    val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                    val json = runCatching { JSONObject(response) }.getOrNull()
                    if (code !in 200..299 || json?.optBoolean("success") != true) {
                        throw IllegalStateException(json?.optString("error")?.takeIf { it.isNotBlank() }
                            ?: "Purchase verification failed. Open Wallet again to retry.")
                    }
                    main.post {
                        postStatus("Coins added to your wallet.")
                        onVerified(json)
                    }
                } finally {
                    connection.disconnect()
                }
            } catch (error: Exception) {
                postStatus(error.message ?: "Purchase verification failed. Please retry from Wallet.")
            } finally {
                verifying.remove(token)
            }
        }
    }

    private fun postStatus(message: String) {
        // A successful Play connection is a silent background state, not a user-facing popup.
        if (message.equals("Google Play ready", ignoreCase = true)) return
        main.post { onStatus(message) }
    }

    fun close() {
        runCatching { billingClient.endConnection() }
        executor.shutdown()
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return current as? Activity
}
