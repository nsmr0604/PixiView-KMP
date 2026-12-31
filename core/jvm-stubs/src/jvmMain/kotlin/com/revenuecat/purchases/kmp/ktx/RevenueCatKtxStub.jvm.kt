// デスクトップ用の RevenueCat ktx スタブ。RevenueCatStub.jvm.kt を参照すること。
package com.revenuecat.purchases.kmp.ktx

import com.revenuecat.purchases.kmp.Purchases
import com.revenuecat.purchases.kmp.models.CustomerInfo
import com.revenuecat.purchases.kmp.models.GoogleReplacementMode
import com.revenuecat.purchases.kmp.models.Offerings
import com.revenuecat.purchases.kmp.models.StoreProduct
import com.revenuecat.purchases.kmp.models.SubscriptionOption

class SuccessfulPurchase(val customerInfo: CustomerInfo)

suspend fun Purchases.awaitCustomerInfo(): CustomerInfo = CustomerInfo()

suspend fun Purchases.awaitOfferings(): Offerings = Offerings()

suspend fun Purchases.awaitPurchase(
    storeProduct: StoreProduct,
    oldProductId: String? = null,
    replacementMode: GoogleReplacementMode? = null,
): SuccessfulPurchase = SuccessfulPurchase(CustomerInfo())

suspend fun Purchases.awaitPurchase(
    subscriptionOption: SubscriptionOption,
    oldProductId: String? = null,
    replacementMode: GoogleReplacementMode? = null,
): SuccessfulPurchase = SuccessfulPurchase(CustomerInfo())
