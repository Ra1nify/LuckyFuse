package io.github.ra1nify.luckyfuse.xposed.hooks.virtualtablet

/** VirtualTablet hook constants. */
object VirtualTabletConstants {

    const val CLASS_ENTITLEMENT_INFO = "com.revenuecat.purchases.EntitlementInfo"
    const val CLASS_ENTITLEMENT_INFOS = "com.revenuecat.purchases.EntitlementInfos"
    const val CLASS_CUSTOMER_INFO = "com.revenuecat.purchases.CustomerInfo"
    const val CLASS_ENTITLEMENT_INFO_FACTORIES = "com.revenuecat.purchases.common.EntitlementInfoFactoriesKt"
    
    const val CLASS_PERIOD_TYPE = "com.revenuecat.purchases.PeriodType"
    const val CLASS_STORE = "com.revenuecat.purchases.Store"
    const val CLASS_OWNERSHIP_TYPE = "com.revenuecat.purchases.OwnershipType"
    const val CLASS_VERIFICATION_RESULT = "com.revenuecat.purchases.VerificationResult"

    // Entitlement identifiers injected by the bypass.
    val DEFAULT_ENTITLEMENTS = setOf("pro")
}
