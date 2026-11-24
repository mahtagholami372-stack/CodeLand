package ir.codeland.app.billing

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Real Google Play Billing Library v7 integration for unlocking `premium_regions_pack`.
 * Queries product details, restores existing purchases on startup, launches Play Store billing sheet,
 * and acknowledges purchases automatically.
 */
class BillingManager(
    context: Context,
    private val scope: CoroutineScope,
    private val onPremiumEntitled: (Boolean) -> Unit
) : PurchasesUpdatedListener {

    companion object {
        const val PREMIUM_SKU = "premium_regions_pack"
    }

    private val _formattedPrice = MutableStateFlow<String?>(null)
    val formattedPrice: StateFlow<String?> = _formattedPrice.asStateFlow()

    private val _billingStatusMessage = MutableStateFlow<String?>(null)
    val billingStatusMessage: StateFlow<String?> = _billingStatusMessage.asStateFlow()

    private var cachedProductDetails: ProductDetails? = null

    private val billingClient: BillingClient = BillingClient.newBuilder(context)
        .setListener(this)
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder()
                .enableOneTimeProducts()
                .build()
        )
        .build()

    init {
        connectAndQuery()
    }

    fun connectAndQuery() {
        if (billingClient.isReady) {
            queryProductDetails()
            queryExistingPurchases()
            return
        }
        billingClient.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    queryProductDetails()
                    queryExistingPurchases()
                } else {
                    _billingStatusMessage.value = "Google Play Billing در دسترس نیست (${result.responseCode})"
                }
            }

            override fun onBillingServiceDisconnected() {
                // Reconnects lazily when user triggers purchase
            }
        })
    }

    private fun queryProductDetails() {
        val productList = listOf(
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(PREMIUM_SKU)
                .setProductType(BillingClient.ProductType.INAPP)
                .build()
        )
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(productList)
            .build()

        billingClient.queryProductDetailsAsync(params) { billingResult, productDetailsList ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                val details = productDetailsList.firstOrNull { it.productId == PREMIUM_SKU }
                cachedProductDetails = details
                _formattedPrice.value = details?.oneTimePurchaseOfferDetails?.formattedPrice
            }
        }
    }

    fun queryExistingPurchases() {
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()

        billingClient.queryPurchasesAsync(params) { billingResult, purchasesList ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                val hasPremium = purchasesList.any { purchase ->
                    purchase.products.contains(PREMIUM_SKU) &&
                        purchase.purchaseState == Purchase.PurchaseState.PURCHASED
                }
                purchasesList.forEach { acknowledgeIfNeeded(it) }
                if (hasPremium) {
                    onPremiumEntitled(true)
                }
            }
        }
    }

    fun launchPurchaseFlow(activity: Activity) {
        val details = cachedProductDetails
        if (!billingClient.isReady || details == null) {
            connectAndQuery()
            _billingStatusMessage.value = "محصول '$PREMIUM_SKU' هنوز در Google Play Console ثبت نشده است."
            return
        }

        val productDetailsParamsList = listOf(
            BillingFlowParams.ProductDetailsParams.newBuilder()
                .setProductDetails(details)
                .build()
        )
        val billingFlowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(productDetailsParamsList)
            .build()

        billingClient.launchBillingFlow(activity, billingFlowParams)
    }

    override fun onPurchasesUpdated(billingResult: BillingResult, purchases: MutableList<Purchase>?) {
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                purchases?.forEach { purchase ->
                    if (purchase.products.contains(PREMIUM_SKU) &&
                        purchase.purchaseState == Purchase.PurchaseState.PURCHASED
                    ) {
                        acknowledgeIfNeeded(purchase)
                        onPremiumEntitled(true)
                        _billingStatusMessage.value = "خرید با موفقیت انجام شد!"
                    }
                }
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> {
                _billingStatusMessage.value = "خرید توسط کاربر لغو شد."
            }
            else -> {
                _billingStatusMessage.value = "خطای پرداخت: ${billingResult.debugMessage}"
            }
        }
    }

    private fun acknowledgeIfNeeded(purchase: Purchase) {
        if (purchase.purchaseState == Purchase.PurchaseState.PURCHASED && !purchase.isAcknowledged) {
            val ackParams = AcknowledgePurchaseParams.newBuilder()
                .setPurchaseToken(purchase.purchaseToken)
                .build()
            scope.launch(Dispatchers.IO) {
                billingClient.acknowledgePurchase(ackParams)
            }
        }
    }

    fun endConnection() {
        if (billingClient.isReady) {
            billingClient.endConnection()
        }
    }
}
