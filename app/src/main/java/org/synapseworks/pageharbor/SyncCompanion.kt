package org.synapseworks.pageharbor

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import java.security.MessageDigest

internal object SyncCompanion {
    const val PACKAGE = "org.synapseworks.rmesync"

    fun trusted(context: Context): Boolean =
        trustedPackage(context, PACKAGE, BuildConfig.SYNC_SIGNER_SHA256)

    fun pdfReceiver(context: Context): ComponentName? {
        if (!trusted(context)) return null
        val expected = ComponentName(PACKAGE, "$PACKAGE.MainActivity")
        val request = Intent(Intent.ACTION_SEND).setType("application/pdf").setPackage(PACKAGE)
        val available = context.packageManager.queryIntentActivities(request, PackageManager.MATCH_DEFAULT_ONLY)
        return expected.takeIf {
            available.any { result ->
                val activity = result.activityInfo
                activity.packageName == expected.packageName && activity.name == expected.className &&
                    activity.exported && activity.enabled && activity.applicationInfo.enabled &&
                    (activity.permission == null || context.checkSelfPermission(activity.permission) == PackageManager.PERMISSION_GRANTED)
            }
        }
    }

    @Suppress("DEPRECATION")
    internal fun trustedPackage(context: Context, target: String, pin: String): Boolean {
        val pm = context.packageManager
        if (pin.isNotEmpty() && !pin.matches(Regex("[0-9a-fA-F]{64}"))) return false
        return try {
            val current = if (Build.VERSION.SDK_INT >= 28) {
                val signing = pm.getPackageInfo(target, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo
                    ?: return false
                if (signing.hasMultipleSigners()) return false
                signing.apkContentsSigners?.singleOrNull()
            } else {
                pm.getPackageInfo(target, PackageManager.GET_SIGNATURES).signatures?.singleOrNull()
            } ?: return false
            if (pin.isEmpty()) {
                return pm.checkSignatures(context.packageName, target) == PackageManager.SIGNATURE_MATCH
            }
            // Only Android can attest a rotation lineage. Never accept a parallel
            // co-signer or fall back to same-publisher matching on a pin mismatch.
            val digest = pin.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
            if (Build.VERSION.SDK_INT >= 28) {
                pm.hasSigningCertificate(target, digest, PackageManager.CERT_INPUT_SHA256)
            } else {
                MessageDigest.isEqual(digest, MessageDigest.getInstance("SHA-256").digest(current.toByteArray()))
            }
        } catch (_: PackageManager.NameNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }
}
