package org.synapseworks.pageharbor.resourcepack

import org.junit.Assert.*
import org.junit.Test
import org.synapseworks.pageharbor.translation.TranslationDirection
import org.synapseworks.pageharbor.translation.TranslationLanguage

class TranslationPackCatalogTest {
    @Test fun multilingualLoadReservesAndroidThresholdAndDeclinesMemoryPressure() {
        val mib = 1024L * 1024
        val reserve = 320 * mib
        assertFalse(MultilingualPack.canLoad(900 * mib, reserve, false))
        assertFalse(MultilingualPack.canLoad(1600 * mib - 1, reserve, false))
        assertTrue(MultilingualPack.canLoad(1600 * mib, reserve, false))
        assertFalse(MultilingualPack.canLoad(3000 * mib, reserve, true))
        assertTrue(MultilingualPack.canLoad(3000 * mib, reserve, false))
    }


    @Test fun everyAdvertisedLanguageHasOnlySupportedDirectionsAndTheRequiredPack() {
        assertEquals(translationPackLanguages.size, translationPackLanguages.map { it.name }.toSet().size)
        val supportedNames = TranslationDirection.supported.flatMap { listOf(it.source, it.target) }
            .filter { it != TranslationLanguage.ENGLISH }.map { it.label }.toSet()
        assertEquals(supportedNames, translationPackLanguages.map { it.name }.toSet())
        translationPackLanguages.forEach { language ->
            val directions = TranslationDirection.supported.filter { it.source.label == language.name || it.target.label == language.name }
            assertTrue(directions.isNotEmpty())
            assertTrue(directions.all { direction ->
                when (language.pack) {
                    TranslationPack.ROMANIAN -> direction == TranslationDirection.EnglishToRomanian
                    TranslationPack.IRISH -> direction.usesIrishPack
                    TranslationPack.MULTILINGUAL -> direction.usesMultilingualPack
                }
            })
        }
    }
}
