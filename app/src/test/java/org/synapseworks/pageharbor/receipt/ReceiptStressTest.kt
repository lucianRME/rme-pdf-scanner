package org.synapseworks.pageharbor.receipt

import java.io.File
import java.util.Locale
import java.util.Random
import org.junit.Assert.*
import org.junit.Test
import org.synapseworks.pageharbor.receipt.ReceiptField.*

/** Independent integer-cent oracle. Cases contain no user data. Locale coverage is descriptive. */
class ReceiptStressTest {
    private val regions = listOf("IE", "RO", "UK", "DE", "FR", "IT", "ES", "US")
    private val trades = listOf("Market", "Pharmacy", "Restaurant", "Fuel", "Hardware", "Shop", "Clinic", "Invoice")
    private val conditions = listOf("clean", "spacing", "accent", "duplicate", "conflict", "absent",
        "damaged", "split", "broken", "refund", "mixed", "multipleTax", "faded", "net", "local", "negative")

    @Test fun generatedReceipts() {
        val csv = StringBuilder("split,case,region,trade,condition,field,result\n")
        var unsafe = 0
        for ((split, seed) in listOf("development" to 119, "holdout" to 5381)) {
            val rng = Random(seed.toLong())
            for (id in 0 until 960) {
                val region = (id / conditions.size % 12).let { if (it < 8) it else it % 2 }
                val ro = region == 1
                val trade = trades[rng.nextInt(trades.size)]
                val shop = "Test $trade"
                val mode = conditions[id % conditions.size]
                val currency = when (region) { 1 -> "RON"; 2 -> "GBP"; 7 -> "USD"; else -> "EUR" }
                val unit = if (rng.nextBoolean()) currency else when (currency) {
                    "EUR" -> "€"; "RON" -> "LEI"; "GBP" -> "£"; else -> "US$"
                }
                val comma = region in listOf(1,3,4,5,6)
                val space = listOf(" ", "\t", "    ")[rng.nextInt(3)]
                val cents = 200 + rng.nextInt(if (id % 3 == 0) 500000 else 10000)
                val tax = cents / 6
                val discount = 1 + rng.nextInt(95)
                val subtotal = cents - tax + discount
                val amount = if (mode == "negative") -cents else cents
                fun canonical(n: Int) = java.math.BigDecimal.valueOf(n.toLong(), 2).toPlainString()
                fun money(n: Int): String {
                    val locale = if (comma) Locale.GERMANY else Locale.US
                    val formatted = String.format(locale, "%,.2f", java.math.BigDecimal.valueOf(n.toLong(), 2))
                    return if (mode == "spacing" && n in 0..99999) formatted.dropLast(2) + " " + formatted.takeLast(2) else formatted
                }
                val day = 14 + rng.nextInt(14)
                val date = when {
                    region == 7 -> "10/$day/2026"
                    mode == "spacing" -> "$day. 10.2026"
                    ro -> "$day.10.2026"
                    rng.nextBoolean() -> "2026-10-$day"
                    else -> "$day/10/2026"
                }
                val label = when (mode) {
                    "broken" -> "T O T A L"
                    "faded" -> "T0TAL"
                    "local" -> listOf("AMOUNT DUE","DE PLATĂ","GRAND TOTAL","GESAMT","TOTAL TTC","TOTALE","TOTAL","TOTAL")[region]
                    else -> if (ro && rng.nextBoolean()) "TOTAL DE PLATĂ" else "TOTAL"
                }
                val value = when (mode) {
                    "damaged" -> money(amount).dropLast(1) + "O"
                    "split" -> "\n" + money(amount)
                    else -> money(amount)
                }
                val expected = mutableMapOf(MERCHANT to shop, DATE to "2026-10-$day", CURRENCY to currency,
                    SUBTOTAL to canonical(subtotal), DISCOUNT to canonical(-discount), TAX to canonical(tax))
                val lines = mutableListOf(shop, date, currency, "SUBTOTAL$space${money(subtotal)}",
                    (if (ro) "REDUCERE" else "Discount") + space + money(-discount))
                if (mode == "multipleTax") lines += listOf("VAT 9% 0.01", "VAT 13% ${money(tax - 1)}")
                if (mode == "net" || mode == "accent") lines +=
                    (if (ro) "TOTAL FẰRĂ TVA " else "Total excl. VÀT ") + money(cents - tax)
                val taxLabel = if (mode == "accent") "Total VÀT" else if (ro) "TOTAL TVA" else "Total VAT"
                lines += taxLabel + space + money(tax)
                if (mode !in listOf("absent", "refund")) {
                    lines += label + space + if (rng.nextBoolean()) "$unit$space$value" else "$value$space$unit"
                    if (mode == "conflict") lines += "TOTAL ${money(amount + 2)}"
                    else expected[TOTAL] = canonical(amount)
                    if (mode == "duplicate") lines += "TOTAL ${money(amount)}"
                }
                when (mode) {
                    "mixed" -> lines += listOf("Cash 1.00", "Card ${money(cents - 100)}")
                    "refund" -> { lines += "Refund ${money(-cents)}"; expected[REFUND] = canonical(-cents) }
                    "negative" -> Unit
                    else -> {
                        lines += (if (ro) "Numerar " else "Cash ") + money(cents + 100)
                        lines += (if (ro) "Rest " else "Change ") + money(100)
                        expected[TENDER] = canonical(cents + 100)
                        expected[CHANGE] = "1.00"
                    }
                }
                val text = lines.joinToString(if (rng.nextBoolean()) "\n" else "\n\n")
                val result = checkNotNull(ReceiptParser.parse(text))
                assertEquals(text, result.source)
                val fields = checkNotNull(result.draft().normalized(ReceiptRules()))
                for (field in ReceiptField.entries) {
                    val status = when {
                        fields[field] == null -> if (expected[field] == null) "abstain" else "missing"
                        fields[field] == expected[field] -> "correct"
                        else -> "incorrect"
                    }
                    if (field == TOTAL && status == "incorrect") unsafe++
                    csv.appendLine("$split,$id,${regions[region]},$trade,$mode,$field,$status")
                }
                if (mode == "clean") assertEquals(expected, fields)
            }
        }
        System.getenv("RME_AUDIT")?.let { File(it, "fields.csv").writeText(csv.toString()) }
        assertEquals(0, unsafe)
    }
}
