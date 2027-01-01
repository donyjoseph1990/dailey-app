package com.thornhill.dailey.data

import java.util.Locale
import kotlin.math.roundToInt

data class CountryPreset(
    val id: String,
    val name: String,
    val shortName: String,
    val currencyCode: String,
    val symbol: String,
    val approxPerUsd: Double // Editable default only; user sets actual rate in Setup/Settings
)

val COUNTRY_PRESETS: List<CountryPreset> = listOf(
    CountryPreset("IN", "India", "India", "INR", "₹", 92.0),
    CountryPreset("SA", "Saudi Arabia", "Saudi", "SAR", "SAR", 3.75),
    CountryPreset("AE", "United Arab Emirates", "UAE", "AED", "AED", 3.67),
    CountryPreset("QA", "Qatar", "Qatar", "QAR", "QAR", 3.64),
    CountryPreset("KW", "Kuwait", "Kuwait", "KWD", "KWD", 0.31),
    CountryPreset("OM", "Oman", "Oman", "OMR", "OMR", 0.385),
    CountryPreset("BH", "Bahrain", "Bahrain", "BHD", "BHD", 0.377),
    CountryPreset("US", "United States", "US", "USD", "$", 1.0),
    CountryPreset("GB", "United Kingdom", "UK", "GBP", "£", 0.79),
    CountryPreset("EU", "Eurozone", "Europe", "EUR", "€", 0.92),
    CountryPreset("SG", "Singapore", "Singapore", "SGD", "S$", 1.34),
    CountryPreset("MY", "Malaysia", "Malaysia", "MYR", "RM", 4.45),
    CountryPreset("CA", "Canada", "Canada", "CAD", "C$", 1.40),
    CountryPreset("AU", "Australia", "Australia", "AUD", "A$", 1.56),
    CountryPreset("PH", "Philippines", "Philippines", "PHP", "₱", 58.0),
    CountryPreset("NP", "Nepal", "Nepal", "NPR", "Rs", 147.0),
    CountryPreset("LK", "Sri Lanka", "Sri Lanka", "LKR", "Rs", 295.0),
    CountryPreset("BD", "Bangladesh", "Bangladesh", "BDT", "৳", 120.0),
    CountryPreset("PK", "Pakistan", "Pakistan", "PKR", "Rs", 278.0)
)

data class CountryPairPreset(val label: String, val primaryId: String, val secondaryId: String)

val POPULAR_COUNTRY_PAIRS: List<CountryPairPreset> = listOf(
    CountryPairPreset("Saudi + India", "SA", "IN"),
    CountryPairPreset("UAE + India", "AE", "IN"),
    CountryPairPreset("Qatar + India", "QA", "IN"),
    CountryPairPreset("Kuwait + India", "KW", "IN"),
    CountryPairPreset("Oman + India", "OM", "IN"),
    CountryPairPreset("Bahrain + India", "BH", "IN"),
    CountryPairPreset("Saudi + Qatar", "SA", "QA"),
    CountryPairPreset("UAE + Saudi", "AE", "SA"),
    CountryPairPreset("USA + India", "US", "IN"),
    CountryPairPreset("UK + India", "GB", "IN")
)

fun countryById(id: String): CountryPreset? =
    COUNTRY_PRESETS.firstOrNull { it.id.equals(id, ignoreCase = true) }

fun countryByCurrency(code: String): CountryPreset? =
    COUNTRY_PRESETS.firstOrNull { it.currencyCode.equals(code, ignoreCase = true) }

fun countryBalanceLabel(code: String): String {
    val c = countryByCurrency(code)
    return if (c != null) "${c.shortName} Balance (${c.currencyCode})" else "$code Balance"
}

fun defaultUnitsPerPrimary(primary: CountryPreset, secondary: CountryPreset): Double {
    if (primary.currencyCode == secondary.currencyCode || primary.approxPerUsd <= 0.0) return 1.0
    val raw = secondary.approxPerUsd / primary.approxPerUsd
    return if (raw >= 1.0) (raw * 100.0).roundToInt() / 100.0 else (raw * 10000.0).roundToInt() / 10000.0
}

fun fmtRateInput(v: Double): String = when {
    v <= 0.0 -> "1"
    v >= 1.0 -> String.format(Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')
    else -> String.format(Locale.US, "%.4f", v).trimEnd('0').trimEnd('.')
}
