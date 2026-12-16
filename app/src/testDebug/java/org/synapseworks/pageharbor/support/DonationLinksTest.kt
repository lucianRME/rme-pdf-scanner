package org.synapseworks.pageharbor.support

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class DonationLinksTest {
    @Test fun providerDestinations() {
        assertEquals(
            listOf("https://github.com/sponsors/lucianRME", "https://revolut.me/lirimie", "https://paypal.me/LucianIrimie"),
            DonationProvider.entries.map { it.url },
        )
    }

    @Test fun everyPublishedDonationLocaleHasAMatchingRoute() {
        val paths = """
            ar bn ca ckb cs de el es et fa fil fr gl he hi id it ja ka km kn ko ml mr
            nb nl oc pl pt-br pt-pt ro ru sk sr-cyrl sr-latn sv ta te th tr ug uk ur
            uz vi zh-cn zh-hk zh-tw
        """.trimIndent().split(Regex("\\s+"))
        for (path in paths) {
            assertEquals(
                path,
                "https://synapseworks.org/$path/donate/",
                donationPage(Locale.forLanguageTag(path)),
            )
        }
    }

    @Test fun websiteLocales() {
        val pages = mapOf(
            "en-IE" to "", "ga-IE" to "", "und" to "", "ro-RO" to "/ro", "ro-MD" to "/ro", "ar-EG" to "/ar",
            "fr-CA" to "/fr", "pt-BR" to "/pt-br", "pt-PT" to "/pt-pt", "sr-Latn-RS" to "/sr-latn",
            "sr-Cyrl-RS" to "/sr-cyrl", "zh-Hans-SG" to "/zh-cn", "zh-Hant-HK" to "/zh-hk",
            "zh-MO" to "/zh-hk", "zh-Hant" to "/zh-tw", "zh-TW" to "/zh-tw", "fil-PH" to "/fil",
        )
        for ((tag, prefix) in pages) {
            assertEquals(tag, "https://synapseworks.org$prefix/donate/", donationPage(Locale.forLanguageTag(tag)))
        }
    }
}
