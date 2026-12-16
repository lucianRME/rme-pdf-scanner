package org.synapseworks.pageharbor

import android.content.pm.PackageManager
import androidx.test.platform.app.InstrumentationRegistry
import java.security.MessageDigest
import org.junit.Assert.*
import org.junit.Test

class SyncCompanionTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun configuredIdentityCannotFallBackToSamePublisher() {
        val own = context.packageName
        assertTrue(SyncCompanion.trustedPackage(context, own, ""))
        listOf("invalid", " ", "00".repeat(32), "ff".repeat(31),
            "fda3dd67784832be2ed9f7b99e9c3958d4572ddf8eed172073c6a948d2d9c234"
        ).forEach { assertFalse(SyncCompanion.trustedPackage(context, own, it)) }
        assertFalse(SyncCompanion.trustedPackage(context, "invalid.rme.absent", ""))
    }

    @Test fun missingPackageAndUnapprovedPublisherAreRefused() {
        assertFalse(SyncCompanion.trustedPackage(context, "invalid.rme.absent", "00".repeat(32)))
        assertFalse(SyncCompanion.trustedPackage(context, "android", ""))
        assertFalse(SyncCompanion.trustedPackage(context, "android", "00".repeat(32)))
        assertFalse(SyncCompanion.trustedPackage(context, "android", "invalid"))
    }

    @Test fun installedCompanionResolvesTheBrandedPdfAction() {
        org.junit.Assume.assumeTrue(
            InstrumentationRegistry.getArguments().getString("requireInstalledSync") == "true"
        )
        assertTrue(SyncCompanion.trusted(context))
        assertEquals(android.content.ComponentName(SyncCompanion.PACKAGE, "${SyncCompanion.PACKAGE}.MainActivity"),
            SyncCompanion.pdfReceiver(context))
        val action = android.content.Intent(android.content.Intent.ACTION_SEND)
            .setType("application/pdf").setPackage(SyncCompanion.PACKAGE)
        assertEquals(SyncCompanion.PACKAGE, action.resolveActivity(context.packageManager)?.packageName)
    }

    @Suppress("DEPRECATION")
    @Test fun installedCompanionWithDifferentSignerHasNoBrandedPdfReceiver() {
        org.junit.Assume.assumeTrue(
            InstrumentationRegistry.getArguments().getString("requireUntrustedSync") == "true"
        )
        assertEquals(SyncCompanion.PACKAGE, context.packageManager.getPackageInfo(SyncCompanion.PACKAGE, 0).packageName)
        assertFalse(SyncCompanion.trusted(context))
        assertNull(SyncCompanion.pdfReceiver(context))
    }

    @Suppress("DEPRECATION")
    @Test fun matchingPublisherOrConfiguredPublicCertificateIsAccepted() {
        assertTrue(SyncCompanion.trustedPackage(context, context.packageName, ""))
        val signer = context.packageManager.getPackageInfo("android", PackageManager.GET_SIGNATURES).signatures!!.single()
        val pin = MessageDigest.getInstance("SHA-256").digest(signer.toByteArray()).joinToString("") { "%02x".format(it) }
        assertTrue(SyncCompanion.trustedPackage(context, "android", pin))
    }
}
