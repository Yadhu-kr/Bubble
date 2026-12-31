package com.manglish.app.system.accessibility

import java.util.Locale

object SensitiveWindowDetector {

    private val SENSITIVE_PACKAGES = setOf(
        // Google Pay / Wallet
        "com.google.android.apps.nbu.paisa.user",
        "com.google.android.apps.walletnfcrel",
        // PhonePe
        "com.phonepe.app",
        "com.phonepe.app.business",
        // Paytm
        "net.one97.paytm",
        "com.paytm.business",
        "com.paytmmall",
        // BHIM / NPCI
        "in.org.npci.upiapp",
        // CRED
        "com.dreamplug.androidapp",
        // Amazon
        "in.amazon.mShop.android.shopping",
        // Samsung Pay / Pass
        "com.samsung.android.spay",
        "com.samsung.android.spaymini",
        "com.samsung.android.samsungpass",
        // Other Indian UPI / fintech
        "com.bharatpe.app",
        "com.mobikwik_new",
        "com.freecharge.android",
        "com.myairtelapp",
        "com.jio.myjio",
        "com.naviapp",
        "com.fampay.in",
        "money.jupiter",
        "com.epifi.paisa",
        "indwin.c3.shareapp",
        "money.super.payments",
        "com.tatadigital.tcp",
        // Major Indian banks
        "com.sbi.lotusintouch",
        "com.sbi.SBIFreedomPlus",
        "com.snapwork.hdfc",
        "com.hdfcbank.payzapp",
        "com.csam.icici.bank.imobile",
        "com.axis.mobile",
        "com.msf.kbank.mobile",
        "com.canarabank.mobility",
        "com.bankofbaroda.mconnect",
        "com.fss.pnbpsp",
        "com.pnb.pnbone",
        "com.fedmobile",
        "com.fss.indus",
        "com.indusind.indie",
        "com.idfcfirstbank.optimus",
        "in.irisbyyes.app",
        "com.SIBMobile",
        "com.unionbank.ecommerce.mobile.android",
        "com.IndianBank.IndOASIS",
        "com.rblbank.mobank",
        // Global payment apps
        "com.paypal.android.p2pmobile",
        "com.venmo",
        "com.squareup.cash",
        "com.revolut.revolut",
        "com.wise.android",
        // System billing / permissions / installer / VPN
        "com.android.vending",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.vpndialogs"
    )

    private val SENSITIVE_PACKAGE_TOKENS = listOf(
        ".upi",
        "npci",
        "paytm",
        "phonepe",
        "razorpay",
        "juspay",
        "cashfree",
        "billdesk",
        "payzapp",
        "gpay",
        "wallet",
        "banking",
        "mobank",
        "ibanking",
        "netbanking",
        "bhim",
        "bharatpe",
        "mobikwik",
        "freecharge",
        "fampay",
        "supermoney",
        "paypal",
        "venmo",
        "cashapp"
    )

    private val SENSITIVE_CLASS_TOKENS = listOf(
        "org.npci.upi",
        "pinactivitycomponent",
        "getcredential",
        "clremote",
        ".payments.",
        "paymentactivity",
        "paymentsactivity",
        "upipayment",
        "upipin",
        "checkoutactivity",
        "razorpay",
        "juspay",
        "cashfree",
        "payu",
        "billdesk",
        "ccavenue",
        "stripe",
        "billingactivity",
        "proxybillingactivity",
        "biometricprompt",
        "authcontainerview",
        "confirmdevicecredential",
        "grantpermissionsactivity"
    )

    fun isSensitivePackage(pkg: String): Boolean {
        val trimmed = pkg.trim()
        if (trimmed.isEmpty()) return false
        if (ChatScreenClassifier.appKeyForPackage(trimmed) != null) return false
        if (SENSITIVE_PACKAGES.contains(trimmed)) return true
        val lower = trimmed.lowercase(Locale.US)
        return SENSITIVE_PACKAGE_TOKENS.any { lower.contains(it) }
    }

    fun isSensitiveClassName(className: String): Boolean {
        val trimmed = className.trim()
        if (trimmed.isEmpty()) return false
        val lower = trimmed.lowercase(Locale.US)
        return SENSITIVE_CLASS_TOKENS.any { lower.contains(it) }
    }

    fun isSensitiveContext(
        pkg: String,
        className: String = "",
        isPasswordEvent: Boolean = false
    ): Boolean {
        return isPasswordEvent || isSensitivePackage(pkg) || isSensitiveClassName(className)
    }
}
