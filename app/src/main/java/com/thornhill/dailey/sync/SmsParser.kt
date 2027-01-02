package com.thornhill.dailey.sync

import com.thornhill.dailey.data.PendingSmsTx
import java.security.MessageDigest
import java.time.Instant
import java.util.Locale
import java.util.UUID

object SmsParser {
    private val ignoreRegex = Regex(
        """\b(otp|one[- ]time|verification code|verify code|passcode|cvv|do not share|never share|secret code|login code|auth code|declined|failed|unsuccessful|insufficient|rejected|cancelled|could not be processed|unable to process|not completed|pre[- ]approved|apply now|loan offer|cashback up to|coupon|promo|bill generated|is due on|payment reminder|will be debited|auto[- ]debit reminder|statement generated|min(?:imum)? due)\b""",
        RegexOption.IGNORE_CASE
    )
    private val ignoreArabic = listOf("رمز التحقق", "كلمة مرور", "مرفوض", "فشل", "غير كاف")

    private val creditRegex = Regex(
        """\b(credited|received|deposited|refund(?:ed)?|cashback|salary|reversed|reversal|added to your|incoming transfer|cr\.?\s+by)\b""",
        RegexOption.IGNORE_CASE
    )
    private val debitRegex = Regex(
        """\b(debited|spent|paid|purchase|pos|withdrawn|withdrawal|sent|transferred to|transfer to|charged|deducted|auto[- ]pay|bill payment|online payment|dr\.?\s+from)\b""",
        RegexOption.IGNORE_CASE
    )
    private val creditArabic = listOf("إيداع", "ايداع", "حوالة واردة", "استلام", "راتب", "مرتجع", "استرداد")
    private val debitArabic = listOf("خصم", "شراء", "سحب", "حوالة صادرة", "مدفوعات", "نقاط البيع", "سداد")

    private val balanceCutoff = Regex(
        """(?:\b(?:avl\.?|avbl\.?|avail(?:able)?|total|clear|curr(?:ent)?|closing)\s*bal(?:ance)?\b|\bbal(?:ance)?\s*[:=\-]|\bnet\s*bal\b|الرصيد|رصيد)""",
        RegexOption.IGNORE_CASE
    )

    private val bankMap: List<Pair<List<String>, String>> = listOf(
        listOf("snb", "alahli", "al ahli", "ncb", "ahlibank") to "SNB Bank",
        listOf("alrajhi", "al rajhi", "rajhi") to "Al Rajhi Bank",
        listOf("riyadbank", "riyad bank", "riyad") to "Riyad Bank",
        listOf("alinma") to "Alinma Bank",
        listOf("albilad") to "Bank Albilad",
        listOf("aljazira", "jazira") to "Bank AlJazira",
        listOf("saudi fransi", "bsf", "fransi") to "Banque Saudi Fransi",
        listOf("sabb", "sab ") to "SAB Bank",
        listOf("arab national", "anb") to "ANB Bank",
        listOf("stcpay", "stc pay") to "STC Pay",
        listOf("urpay") to "urpay",
        listOf("barq") to "barq",
        listOf("d360") to "D360 Bank",
        listOf("tiqmo") to "Tiqmo",
        listOf("mobilypay", "mobily pay") to "Mobily Pay",
        listOf("axis") to "Axis Bank",
        listOf("sbiinb", "sbi", "state bank") to "SBI",
        listOf("hdfc") to "HDFC Bank",
        listOf("icici") to "ICICI Bank",
        listOf("federal", "fedbnk", "fedbank") to "Federal Bank",
        listOf("canara", "cnrb") to "Canara Bank",
        listOf("kotak") to "Kotak Bank",
        listOf("union bank", "uboi", "unionbank") to "Union Bank",
        listOf("baroda", "bob") to "Bank of Baroda",
        listOf("indian bank", "indbnk") to "Indian Bank",
        listOf("south indian", "sib") to "South Indian Bank",
        listOf("idfc") to "IDFC FIRST Bank",
        listOf("indusind") to "IndusInd Bank",
        listOf("pnb", "punjab national") to "PNB",
        listOf("csb") to "CSB Bank",
        listOf("yesbank", "yes bank") to "YES Bank",
        listOf("rbl") to "RBL Bank",
        listOf("paytm") to "Paytm",
        listOf("phonepe") to "PhonePe",
        listOf("gpay", "google pay") to "Google Pay",
        listOf("amazon pay", "apay") to "Amazon Pay"
    )

    private fun normalizeDigits(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            when (ch) {
                in '\u0660'..'\u0669' -> sb.append((ch - '\u0660'))
                in '\u06F0'..'\u06F9' -> sb.append((ch - '\u06F0'))
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun normCurrency(token: String): String? {
        val t = token.uppercase(Locale.US).replace(".", "").trim()
        return when {
            t in listOf("SAR", "SR", "RIYAL", "RIYALS") || token.contains("ر") || token.contains("ريال") -> "SAR"
            t in listOf("INR", "RS", "RUPEE", "RUPEES") || token.contains("₹") -> "INR"
            t in listOf("AED", "DHS", "DIRHAM") -> "AED"
            t == "QAR" -> "QAR"
            t == "KWD" -> "KWD"
            t == "OMR" -> "OMR"
            t == "BHD" -> "BHD"
            t == "USD" || token == "$" -> "USD"
            t == "GBP" || token == "£" -> "GBP"
            t == "EUR" || token == "€" -> "EUR"
            else -> null
        }
    }

    private val curToken = """(?:SAR|S\.?R\.?|INR|RS\.?|₹|AED|DHS|QAR|KWD|OMR|BHD|USD|\$|GBP|£|EUR|€|ر\.?س\.?|ريال)"""
    private val numToken = """([0-9][0-9,]*(?:\.[0-9]{1,2})?)"""
    private val curBeforeRegex = Regex("""(?i)(?<![A-Za-z])($curToken)\s*$numToken""")
    private val curAfterRegex = Regex("""(?i)$numToken\s*($curToken)""")
    private val cueAmtRegex = Regex("""(?i)\b(?:amt|amount|debited|credited|paid|spent|received|purchase|for|of|by)\s*[:=\-]?\s*$numToken""")

    private fun extractAmountAndCurrency(txClause: String, sender: String): Pair<Double, String>? {
        val safeClause = txClause.replace("₹", " ₹ ")
        curBeforeRegex.findAll(safeClause).forEach { m ->
            val cur = normCurrency(m.groupValues[1])
            val amt = m.groupValues[2].replace(",", "").toDoubleOrNull()
            if (cur != null && amt != null && amt > 0.0 && amt < 100_000_000.0) return amt to cur
        }
        curAfterRegex.findAll(safeClause).forEach { m ->
            val amt = m.groupValues[1].replace(",", "").toDoubleOrNull()
            val cur = normCurrency(m.groupValues[2])
            if (cur != null && amt != null && amt > 0.0 && amt < 100_000_000.0) return amt to cur
        }
        val m = cueAmtRegex.find(safeClause)
        if (m != null) {
            val amt = m.groupValues[1].replace(",", "").toDoubleOrNull()
            if (amt != null && amt > 0.0 && amt < 100_000_000.0) {
                val lowSender = sender.lowercase(Locale.US)
                val guessed = if (listOf("snb", "rajhi", "riyad", "alinma", "stc", "urpay", "sab", "anb").any { lowSender.contains(it) }) "SAR" else "INR"
                return amt to guessed
            }
        }
        return null
    }

    private val maskRegex = Regex(
        """(?i)(?:a/?c|acct|account|card|بطاقة|حساب)\s*(?:no\.?|number|ending|in|with|[:#\-])*\s*(?:[xX\*•]+)?\s*([0-9]{3,4})\b"""
    )
    private val maskFallbackRegex = Regex("""(?i)(?:xx|\*{2,}|••)\s*([0-9]{3,4})\b""")

    private fun extractAccountMask(text: String): String? {
        maskRegex.find(text)?.groupValues?.getOrNull(1)?.let { return "••$it" }
        maskFallbackRegex.find(text)?.groupValues?.getOrNull(1)?.let { return "••$it" }
        return null
    }

    private fun detectBankName(sender: String, body: String): String {
        val hay = "${sender.lowercase(Locale.US)} ${body.lowercase(Locale.US)}"
        bankMap.firstOrNull { (keys, _) -> keys.any { hay.contains(it) } }?.let { return it.second }
        val cleanSender = sender
            .replace(Regex("""^[A-Za-z]{2}-"""), "")
            .replace(Regex("""-[A-Za-z]$"""), "")
            .trim()
        return cleanSender.takeIf { it.length >= 2 } ?: "Bank Alert"
    }

    private val merchantRegex = Regex(
        """(?i)(?:\bmerchant\s*[:\-]\s*|\binfo\s*[:\-]\s*|\bpos\s+at\s+|\bat\s*[:\-]?\s*|\bto\s*[:\-]?\s*|\bfrom\s*[:\-]?\s*|لدى\s+)([A-Za-z0-9\u0600-\u06FF\s&'\.\-_/]{2,34})"""
    )

    private fun extractMerchant(txClause: String, bankName: String): String? {
        val m = merchantRegex.find(txClause) ?: return null
        val cleaned = m.groupValues[1]
            .split(Regex("""(?i)\b(on|via|ref|utr|avl|avbl|bal|card|a/?c|account|for|date|at)\b|;|,"""))
            .firstOrNull()?.trim() ?: return null
        if (cleaned.length < 2 || cleaned.equals("your", true) || cleaned.equals(bankName, true)) return null
        return cleaned.take(36)
    }

    private fun sha256Short(input: String): String {
        val md = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return md.take(12).joinToString("") { "%02x".format(it) }
    }

    fun parse(sender: String, rawBody: String, timestampMs: Long): PendingSmsTx? {
        val body = normalizeDigits(rawBody).replace("\r", " ").replace("\n", " ").trim()
        if (body.length < 12) return null
        if (ignoreRegex.containsMatchIn(body) || ignoreArabic.any { body.contains(it) }) return null

        val hasCredit = creditRegex.containsMatchIn(body) || creditArabic.any { body.contains(it) }
        val hasDebit = debitRegex.containsMatchIn(body) || debitArabic.any { body.contains(it) }
        if (!hasCredit && !hasDebit) return null

        val txKind = when {
            hasCredit && !hasDebit -> "credit"
            hasDebit && !hasCredit -> "debit"
            else -> {
                val cPos = listOfNotNull(creditRegex.find(body)?.range?.first).minOrNull() ?: Int.MAX_VALUE
                val dPos = listOfNotNull(debitRegex.find(body)?.range?.first).minOrNull() ?: Int.MAX_VALUE
                if (cPos < dPos) "credit" else "debit"
            }
        }

        val cutIdx = balanceCutoff.find(body)?.range?.first ?: body.length
        val txClause = if (cutIdx >= 10) body.substring(0, cutIdx) else body
        val amtCur = extractAmountAndCurrency(txClause, sender) ?: return null
        val (amount, currency) = amtCur
        val bankName = detectBankName(sender, body)
        val mask = extractAccountMask(body)
        val merchant = extractMerchant(txClause, bankName)
        val bucket = timestampMs / 120_000L
        val dedup = sha256Short("${bankName.uppercase(Locale.US)}|$txKind|$currency|${String.format(Locale.US, "%.2f", amount)}|$bucket")

        return PendingSmsTx(
            id = UUID.randomUUID().toString(),
            dedupKey = dedup,
            sender = sender.ifBlank { bankName },
            bankName = bankName,
            accountMask = mask,
            txKind = txKind,
            amount = amount,
            currencyCode = currency,
            merchant = merchant,
            rawBody = rawBody.trim().take(500),
            txAtIso = Instant.ofEpochMilli(timestampMs).toString()
        )
    }

    private val walletIgnoreRegex = Regex(
        """\b(otp|one[- ]time|verification|verify|passcode|cvv|secret code|declined|failed|unsuccessful|insufficient|rejected|cancelled|not completed|added to|ready to use|removed|expired|suspended|reward|points|coupon|promo|boarding|ticket|check[- ]in)\b""",
        RegexOption.IGNORE_CASE
    )

    fun parseWalletNotification(title: String, rawText: String, timestampMs: Long): PendingSmsTx? {
        val cleanTitle = normalizeDigits(title).replace("\r", " ").replace("\n", " ").trim()
        val cleanBody = normalizeDigits(rawText).replace("\r", " ").replace("\n", " ").trim()
        if (cleanBody.length < 4) return null
        val full = "$cleanTitle $cleanBody".trim()
        if (walletIgnoreRegex.containsMatchIn(full)) return null
        val amtCur = extractAmountAndCurrency(cleanBody, cleanTitle)
            ?: extractAmountAndCurrency(full, cleanTitle) ?: return null
        val (amount, currency) = amtCur
        val txKind = if (creditRegex.containsMatchIn(full) || creditArabic.any { full.contains(it) }) "credit" else "debit"
        val bankName = detectBankName(cleanTitle, full)
        val mask = extractAccountMask(full)
        val stripped = cleanBody
            .replace("₹", " ₹ ")
            .replace(curBeforeRegex, " ")
            .replace(curAfterRegex, " ")
            .replace(Regex("""(?i)\b(approved|completed)\b"""), " ")
            .replace(Regex("""[\-–—|•·:]+"""), " ")
            .replace(Regex("""(?i)^\s*(?:at|to|from)\s+"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
        val merchant = stripped.takeIf { it.length >= 2 && !it.equals(bankName, true) }?.take(36)
            ?: extractMerchant(cleanBody, bankName)
        val bucket = timestampMs / 120_000L
        val dedup = sha256Short("${bankName.uppercase(Locale.US)}|$txKind|$currency|${String.format(Locale.US, "%.2f", amount)}|$bucket")
        return PendingSmsTx(
            id = UUID.randomUUID().toString(),
            dedupKey = dedup,
            sender = "Samsung Wallet · ${cleanTitle.ifBlank { bankName }}",
            bankName = bankName,
            accountMask = mask,
            txKind = txKind,
            amount = amount,
            currencyCode = currency,
            merchant = merchant,
            rawBody = listOf(cleanTitle, cleanBody).filter { it.isNotBlank() }.joinToString(" — ").take(500),
            txAtIso = Instant.ofEpochMilli(timestampMs).toString()
        )
    }
}
