package com.example.livestickermaker.store

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.android.billingclient.api.acknowledgePurchase
import com.android.billingclient.api.queryProductDetails
import com.android.billingclient.api.queryPurchasesAsync
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The one-time "Unlimited" purchase through Google Play: unlocks GIFs and
 * removes the daily limit. (Ads stay on.)
 */
object Purchases {
    /**
     * The product ID you create in Google Play Console
     * (Monetize → Products → One-time products). It must match exactly.
     */
    const val UNLIMITED_PRODUCT_ID = "unlimited"
    /** Shown until Google Play tells us the real price in the person's currency. */
    const val FALLBACK_PRICE = "$2.99"

    private const val TAG = "Purchases"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _hasUnlimited = MutableStateFlow(false)
    val hasUnlimited: StateFlow<Boolean> = _hasUnlimited.asStateFlow()

    private val _price = MutableStateFlow(FALLBACK_PRICE)
    val price: StateFlow<String> = _price.asStateFlow()

    private lateinit var prefs: SharedPreferences
    private var client: BillingClient? = null
    private var product: ProductDetails? = null

    fun start(context: Context) {
        if (client != null) return
        val appContext = context.applicationContext
        prefs = appContext.getSharedPreferences("purchases", Context.MODE_PRIVATE)
        // Remember the purchase on the phone so it works even when offline.
        _hasUnlimited.value = prefs.getBoolean("unlimited", false)

        val billing = BillingClient.newBuilder(appContext)
            .setListener { result, purchases ->
                if (result.responseCode == BillingClient.BillingResponseCode.OK && purchases != null) {
                    handle(purchases, isFullList = false)
                } else if (result.responseCode != BillingClient.BillingResponseCode.USER_CANCELED) {
                    Log.w(TAG, "Purchase didn't finish: ${result.debugMessage}")
                }
            }
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .enableAutoServiceReconnection()
            .build()
        client = billing
        billing.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    scope.launch {
                        restore()
                        loadProduct()
                    }
                } else {
                    Log.w(TAG, "Google Play billing unavailable: ${result.debugMessage}")
                }
            }

            override fun onBillingServiceDisconnected() {}
        })
    }

    private suspend fun loadProduct() {
        val billing = client ?: return
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(listOf(
                QueryProductDetailsParams.Product.newBuilder()
                    .setProductId(UNLIMITED_PRODUCT_ID)
                    .setProductType(BillingClient.ProductType.INAPP)
                    .build()
            ))
            .build()
        val result = billing.queryProductDetails(params)
        product = result.productDetailsList?.firstOrNull()
        product?.oneTimePurchaseOfferDetailsList?.firstOrNull()?.formattedPrice?.let { _price.value = it }
    }

    /** Opens Google Play's purchase screen. Returns false if the store isn't ready. */
    fun buy(activity: Activity): Boolean {
        val billing = client ?: return false
        val details = product ?: run {
            scope.launch { loadProduct() }
            return false
        }
        val offerToken = details.oneTimePurchaseOfferDetailsList?.firstOrNull()?.offerToken
        val productParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(details)
            .apply { if (offerToken != null) setOfferToken(offerToken) }
            .build()
        val result = billing.launchBillingFlow(
            activity,
            BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(productParams)).build(),
        )
        return result.responseCode == BillingClient.BillingResponseCode.OK
    }

    /** Checks with Google Play for an earlier purchase (e.g. on a new phone). */
    suspend fun restore() {
        val billing = client ?: return
        val result = billing.queryPurchasesAsync(
            QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()
        )
        if (result.billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
            handle(result.purchasesList, isFullList = true)
        }
    }

    private fun handle(purchases: List<Purchase>, isFullList: Boolean) {
        val owned = purchases.filter {
            UNLIMITED_PRODUCT_ID in it.products && it.purchaseState == Purchase.PurchaseState.PURCHASED
        }
        if (owned.isNotEmpty()) {
            setUnlimited(true)
        } else if (isFullList) {
            setUnlimited(false) // e.g. the purchase was refunded
        }
        for (purchase in owned.filter { !it.isAcknowledged }) {
            // Google refunds purchases that aren't confirmed within 3 days.
            scope.launch {
                client?.acknowledgePurchase(
                    AcknowledgePurchaseParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()
                )
            }
        }
    }

    private fun setUnlimited(value: Boolean) {
        _hasUnlimited.value = value
        prefs.edit().putBoolean("unlimited", value).apply()
    }
}
