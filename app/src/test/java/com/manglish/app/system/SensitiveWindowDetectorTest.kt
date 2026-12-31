package com.manglish.app.system

import com.manglish.app.system.accessibility.SensitiveWindowDetector
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SensitiveWindowDetectorTest {

    @Test
    fun `indian upi banking and billing apps are detected as sensitive`() {
        val sensitive = listOf(
            "com.google.android.apps.nbu.paisa.user",
            "com.phonepe.app",
            "net.one97.paytm",
            "in.org.npci.upiapp",
            "com.dreamplug.androidapp",
            "com.sbi.lotusintouch",
            "com.snapwork.hdfc",
            "com.csam.icici.bank.imobile",
            "com.axis.mobile",
            "com.android.vending",
            "com.google.android.permissioncontroller",
            "com.example.mybank.netbanking",
            "com.foo.upi.wallet"
        )
        for (pkg in sensitive) {
            assertTrue("Expected sensitive package: $pkg", SensitiveWindowDetector.isSensitivePackage(pkg))
        }
    }

    @Test
    fun `normal chat apps are not blanket-blocked by package check`() {
        assertFalse(SensitiveWindowDetector.isSensitivePackage("com.whatsapp"))
        assertFalse(SensitiveWindowDetector.isSensitivePackage("com.whatsapp.w4b"))
        assertFalse(SensitiveWindowDetector.isSensitivePackage("com.instagram.android"))
        assertFalse(SensitiveWindowDetector.isSensitivePackage("org.telegram.messenger"))
        assertFalse(SensitiveWindowDetector.isSensitivePackage("com.google.android.youtube"))
        assertFalse(SensitiveWindowDetector.isSensitivePackage("com.android.chrome"))
    }

    @Test
    fun `embedded payment upi pin biometric and permission classes are detected`() {
        val classes = listOf(
            "org.npci.upi.security.pinactivitycomponent.GetCredential",
            "com.whatsapp.payments.ui.IndiaUpiPaymentActivity",
            "com.razorpay.CheckoutActivity",
            "com.android.billingclient.api.ProxyBillingActivity",
            "com.android.systemui.biometrics.AuthContainerView",
            "com.android.permissioncontroller.permission.ui.GrantPermissionsActivity"
        )
        for (cls in classes) {
            assertTrue("Expected sensitive class: $cls", SensitiveWindowDetector.isSensitiveClassName(cls))
            assertTrue(SensitiveWindowDetector.isSensitiveContext("com.whatsapp", cls))
        }
        assertTrue(SensitiveWindowDetector.isSensitiveContext("com.whatsapp", "android.widget.EditText", isPasswordEvent = true))
        assertFalse(SensitiveWindowDetector.isSensitiveContext("com.whatsapp", "com.whatsapp.Conversation", isPasswordEvent = false))
    }
}
