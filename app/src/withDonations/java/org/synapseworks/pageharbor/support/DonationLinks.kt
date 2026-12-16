package org.synapseworks.pageharbor.support

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import java.util.Locale
import org.synapseworks.pageharbor.donations.R

internal enum class DonationProvider(val label: Int, val url: String) {
    GitHub(R.string.donation_github, "https://github.com/sponsors/lucianRME"),
    Revolut(R.string.donation_revolut, "https://revolut.me/lirimie"),
    PayPal(R.string.donation_paypal, "https://paypal.me/LucianIrimie"),
}

// Language paths published in the donation page's hreflang links. English uses the root.
private val donationLanguages = setOf(
    "ar", "bn", "ca", "ckb", "cs", "de", "el", "es", "et", "fa", "fil", "fr", "gl",
    "he", "hi", "id", "it", "ja", "ka", "km", "kn", "ko", "ml", "mr", "nb", "nl", "oc",
    "pl", "ro", "ru", "sk", "sv", "ta", "te", "th", "tr", "ug", "uk", "ur", "uz", "vi",
)

internal fun donationPage(locale: Locale): String {
    val language = locale.language
    val path = when (language) {
        "pt" -> if (locale.country.isEmpty() || locale.country == "BR") "pt-br" else "pt-pt"
        "sr" -> if (locale.script == "Latn" || (locale.script.isEmpty() && locale.country == "ME")) "sr-latn" else "sr-cyrl"
        "zh" -> when {
            locale.script == "Hans" -> "zh-cn"
            locale.country in setOf("HK", "MO") -> "zh-hk"
            locale.script == "Hant" || locale.country == "TW" -> "zh-tw"
            else -> "zh-cn"
        }
        "iw" -> "he"
        "in" -> "id"
        "no" -> "nb"
        "tl" -> "fil"
        in donationLanguages -> language
        else -> ""
    }
    val prefix = if (path.isEmpty()) "" else "/$path"
    return "https://synapseworks.org$prefix/donate/"
}

internal fun openDonationLink(context: Context, url: String): Boolean {
    val intent = Intent(Intent.ACTION_VIEW, url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
    return try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}
