package com.thornhill.dailey.sync

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.thornhill.dailey.data.*
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class PdfOrientation(val label: String, val w: Int, val h: Int) {
    PORTRAIT("Portrait", 595, 842),
    LANDSCAPE("Landscape", 842, 595)
}

enum class PdfLayout(val label: String) {
    STANDARD("Standard"),
    COMPACT("Compact"),
    SUMMARY_ONLY("Summary")
}

enum class PdfPeriod(val label: String) {
    THIS_MONTH("This Month"),
    LAST_30("Last 30d"),
    ALL_TIME("All Time"),
    CUSTOM("Custom")
}

enum class PdfColumn(val label: String, val weight: Float) {
    DATE("Date", 1.15f),
    TIME("Time", 0.88f),
    TYPE("Type", 0.85f),
    CATEGORY("Category", 1.6f),
    ACCOUNT("Account", 1.35f),
    AMOUNT("Amount", 1.25f),
    TITLE("Title", 1.2f),
    NOTE("Note", 1.75f),
    POOL("Source Pool", 1.25f)
}

data class PdfExportOptions(
    val reportTitle: String = "Dailey Financial Report",
    val customNote: String = "",
    val orientation: PdfOrientation = PdfOrientation.PORTRAIT,
    val layout: PdfLayout = PdfLayout.STANDARD,
    val period: PdfPeriod = PdfPeriod.THIS_MONTH,
    val customFrom: LocalDate? = null,
    val customTo: LocalDate? = null,
    val includeIncome: Boolean = true,
    val includeExpense: Boolean = true,
    val includeTransfer: Boolean = true,
    val selectedAccountIds: Set<String> = emptySet(),
    val columns: List<PdfColumn> = listOf(
        PdfColumn.DATE, PdfColumn.TYPE, PdfColumn.CATEGORY, PdfColumn.ACCOUNT, PdfColumn.AMOUNT, PdfColumn.NOTE
    ),
    val includeSubcategoryPath: Boolean = true,
    val includeSummary: Boolean = true,
    val includeCategoryBreakdown: Boolean = true,
    val includeAccountBalances: Boolean = false,
    val includeUserEmail: Boolean = true,
    val newestFirst: Boolean = true,
    val colorCodedAmounts: Boolean = true
)

data class PdfExportResult(val file: File? = null, val count: Int = 0, val error: String? = null)

object PdfExporter {
    private val dateFmt = DateTimeFormatter.ofPattern("dd MMM yy", Locale.US)
    private val timeFmt = DateTimeFormatter.ofPattern("hh:mm a", Locale.US)
    private val genFmt = DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a", Locale.US)
    private val fileFmt = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm", Locale.US)

    fun filterTransactions(data: AppData, opts: PdfExportOptions, monthStartDay: Int): List<TransactionItem> {
        val zone = ZoneId.systemDefault()
        val now = LocalDate.now(zone)
        val startInst = when (opts.period) {
            PdfPeriod.ALL_TIME -> null
            PdfPeriod.THIS_MONTH -> periodStartInstant(PeriodFilter.THIS_MONTH, monthStartDay)
            PdfPeriod.LAST_30 -> periodStartInstant(PeriodFilter.LAST_30, monthStartDay)
            PdfPeriod.CUSTOM -> {
                val f = opts.customFrom ?: now.withDayOfMonth(1)
                val t = opts.customTo ?: now
                (if (f.isAfter(t)) t else f).atStartOfDay(zone).toInstant()
            }
        }
        val endInst = if (opts.period == PdfPeriod.CUSTOM) {
            val f = opts.customFrom ?: now.withDayOfMonth(1)
            val t = opts.customTo ?: now
            (if (f.isAfter(t)) f else t).plusDays(1).atStartOfDay(zone).toInstant()
        } else null

        val list = data.transactions.filter { tx ->
            if (tx.isDeleted) return@filter false
            if (tx.txType == "income" && !opts.includeIncome) return@filter false
            if (tx.txType == "expense" && !opts.includeExpense) return@filter false
            if (tx.txType == "transfer" && !opts.includeTransfer) return@filter false
            if (opts.selectedAccountIds.isNotEmpty()) {
                val hit = tx.accountId in opts.selectedAccountIds ||
                    (tx.toAccountId != null && tx.toAccountId in opts.selectedAccountIds)
                if (!hit) return@filter false
            }
            val inst = parseInstant(tx.txAt)
            if (startInst != null && inst.isBefore(startInst)) return@filter false
            if (endInst != null && !inst.isBefore(endInst)) return@filter false
            true
        }
        return if (opts.newestFirst) list.sortedByDescending { parseInstant(it.txAt) }
        else list.sortedBy { parseInstant(it.txAt) }
    }

    private fun periodRangeLabel(opts: PdfExportOptions, monthStartDay: Int): String {
        val zone = ZoneId.systemDefault()
        val now = LocalDate.now(zone)
        return when (opts.period) {
            PdfPeriod.ALL_TIME -> "All Time"
            PdfPeriod.THIS_MONTH -> {
                val s = periodStartInstant(PeriodFilter.THIS_MONTH, monthStartDay)?.atZone(zone)?.toLocalDate() ?: now
                "${s.format(dateFmt)} – ${now.format(dateFmt)}"
            }
            PdfPeriod.LAST_30 -> "${now.minusDays(29).format(dateFmt)} – ${now.format(dateFmt)}"
            PdfPeriod.CUSTOM -> {
                val f = opts.customFrom ?: now.withDayOfMonth(1)
                val t = opts.customTo ?: now
                val lo = if (f.isAfter(t)) t else f
                val hi = if (f.isAfter(t)) f else t
                "${lo.format(dateFmt)} – ${hi.format(dateFmt)}"
            }
        }
    }

    private fun wrapLines(raw: String, paint: Paint, maxW: Float, maxLines: Int): List<String> {
        val clean = raw.replace("\n", " ").trim()
        if (clean.isEmpty() || maxW <= 4f) return listOf("—")
        val out = mutableListOf<String>()
        var rem = clean
        while (rem.isNotEmpty() && out.size < maxLines) {
            if (paint.measureText(rem) <= maxW) { out.add(rem); break }
            if (out.size == maxLines - 1) {
                val n = paint.breakText(rem, true, (maxW - paint.measureText("…")).coerceAtLeast(1f), null)
                out.add(rem.take(n.coerceAtLeast(1)).trimEnd() + "…")
                break
            }
            val n = paint.breakText(rem, true, maxW, null).coerceAtLeast(1)
            val sp = rem.lastIndexOf(' ', n)
            val cut = if (sp > n / 2) sp else n
            out.add(rem.substring(0, cut).trimEnd())
            rem = rem.substring(cut).trimStart()
        }
        return if (out.isEmpty()) listOf("—") else out
    }

    private class Writer(val doc: PdfDocument, val w: Int, val h: Int, val m: Float, val footerLeft: String) {
        var pageNum = 0
        var y = 0f
        lateinit var page: PdfDocument.Page
        lateinit var canvas: Canvas
        var onNewPage: (() -> Unit)? = null
        private val fLine = Paint().apply { color = Color.parseColor("#CBD5E1"); strokeWidth = 0.6f }
        private val fTxt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#64748B"); textSize = 7f }

        fun openPage() {
            pageNum++
            page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, pageNum).create())
            canvas = page.canvas
            canvas.drawColor(Color.WHITE)
            y = m
        }

        fun closePage() {
            canvas.drawLine(m, h - m + 4f, w - m, h - m + 4f, fLine)
            canvas.drawText(footerLeft, m, h - m + 14f, fTxt)
            val pg = "Page $pageNum"
            canvas.drawText(pg, w - m - fTxt.measureText(pg), h - m + 14f, fTxt)
            doc.finishPage(page)
        }

        fun ensure(need: Float) {
            if (y + need > h - m - 6f) {
                closePage(); openPage(); onNewPage?.invoke()
            }
        }
    }

    private fun drawSectionTitle(wr: Writer, title: String, contentW: Float) {
        wr.ensure(24f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A"); textSize = 10f; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val ln = Paint().apply { color = Color.parseColor("#1D4ED8"); strokeWidth = 1.4f }
        wr.canvas.drawText(title, wr.m, wr.y + 10f, p)
        wr.canvas.drawLine(wr.m, wr.y + 14f, wr.m + contentW, wr.y + 14f, ln)
        wr.y += 20f
    }

    private fun drawSummaryCards(wr: Writer, txs: List<TransactionItem>, currencies: List<CurrencyItem>, contentW: Float) {
        val codes = txs.map { it.currencyCode }.distinct().sorted()
        if (codes.isEmpty()) return
        drawSectionTitle(wr, "Summary by Currency", contentW)
        val lblP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#64748B"); textSize = 7f }
        val valP = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 9.5f; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) }
        val bgP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F1F5F9") }
        val bdP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#CBD5E1"); style = Paint.Style.STROKE; strokeWidth = 0.7f }
        val gap = 6f
        val boxW = (contentW - gap * 3f) / 4f
        codes.forEach { code ->
            wr.ensure(44f)
            val inc = txs.filter { it.currencyCode == code && it.txType == "income" }.sumOf { it.amount }
            val exp = txs.filter { it.currencyCode == code && it.txType == "expense" }.sumOf { it.amount }
            val trf = txs.filter { it.currencyCode == code && it.txType == "transfer" }.sumOf { it.amount }
            val net = inc - exp
            val cards = listOf(
                Triple("$code INCOME", "+${fmtMoney(inc, code, currencies)}", "#15803D"),
                Triple("$code EXPENSE", "-${fmtMoney(exp, code, currencies)}", "#B91C1C"),
                Triple("$code TRANSFER", fmtMoney(trf, code, currencies), "#475569"),
                Triple("$code NET", fmtMoney(net, code, currencies), if (net < 0) "#B91C1C" else "#1D4ED8")
            )
            cards.forEachIndexed { i, (label, value, hex) ->
                val x = wr.m + i * (boxW + gap)
                val rect = RectF(x, wr.y, x + boxW, wr.y + 34f)
                wr.canvas.drawRoundRect(rect, 5f, 5f, bgP)
                wr.canvas.drawRoundRect(rect, 5f, 5f, bdP)
                wr.canvas.drawText(label, x + 7f, wr.y + 11f, lblP)
                valP.color = Color.parseColor(hex)
                val txt = wrapLines(value, valP, boxW - 14f, 1).first()
                wr.canvas.drawText(txt, x + 7f, wr.y + 26f, valP)
            }
            wr.y += 42f
        }
    }

    private fun drawAccountBalances(wr: Writer, data: AppData, opts: PdfExportOptions, contentW: Float) {
        val accounts = data.accounts.filter { !it.isDeleted && (opts.selectedAccountIds.isEmpty() || it.id in opts.selectedAccountIds) }
        if (accounts.isEmpty()) return
        drawSectionTitle(wr, "Account Balances Snapshot", contentW)
        val balances = computeBalances(data.accounts, data.transactions)
        val txtP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0F172A"); textSize = 7.8f }
        val boldP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0F172A"); textSize = 7.8f; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) }
        val zebraP = Paint().apply { color = Color.parseColor("#F8FAFC") }
        val lineP = Paint().apply { color = Color.parseColor("#E2E8F0"); strokeWidth = 0.5f }
        accounts.forEachIndexed { idx, acc ->
            wr.ensure(15f)
            if (idx % 2 == 1) wr.canvas.drawRect(wr.m, wr.y, wr.m + contentW, wr.y + 14f, zebraP)
            val bal = balances[acc.id] ?: 0.0
            wr.canvas.drawText("${acc.name} (${acc.groupType.replaceFirstChar { it.uppercase() }} · ${acc.currencyCode})", wr.m + 4f, wr.y + 10f, txtP)
            boldP.color = if (bal < 0) Color.parseColor("#B91C1C") else Color.parseColor("#0F172A")
            val bTxt = fmtMoney(bal, acc.currencyCode, data.currencies)
            wr.canvas.drawText(bTxt, wr.m + contentW - 4f - boldP.measureText(bTxt), wr.y + 10f, boldP)
            wr.canvas.drawLine(wr.m, wr.y + 14f, wr.m + contentW, wr.y + 14f, lineP)
            wr.y += 14f
        }
        wr.y += 8f
    }

    private fun drawBreakdown(wr: Writer, txs: List<TransactionItem>, data: AppData, opts: PdfExportOptions, contentW: Float) {
        val catMap = data.categories.associateBy { it.id }
        val txtP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0F172A"); textSize = 7.8f }
        val boldP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0F172A"); textSize = 7.8f; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) }
        val zebraP = Paint().apply { color = Color.parseColor("#F8FAFC") }
        val lineP = Paint().apply { color = Color.parseColor("#E2E8F0"); strokeWidth = 0.5f }

        listOf("expense" to "Expense Breakdown by Category", "income" to "Income Breakdown by Source").forEach { (type, title) ->
            val sub = txs.filter { it.txType == type }
            if (sub.isEmpty()) return@forEach
            drawSectionTitle(wr, title, contentW)
            val grouped = sub.groupBy { tx ->
                val cat = catMap[tx.categoryId]
                val parent = cat?.parentId?.let { catMap[it] }
                val label = when {
                    cat == null -> "Uncategorized"
                    opts.includeSubcategoryPath && parent != null -> "${parent.name} › ${cat.name}"
                    parent != null -> parent.name
                    else -> cat.name
                }
                label to tx.currencyCode
            }.map { (k, list) -> Triple(k.first, k.second, list.size to list.sumOf { it.amount }) }
                .sortedWith(compareBy({ it.second }, { -it.third.second }))
            grouped.forEachIndexed { idx, (label, code, pair) ->
                wr.ensure(15f)
                if (idx % 2 == 1) wr.canvas.drawRect(wr.m, wr.y, wr.m + contentW, wr.y + 14f, zebraP)
                val nameStr = wrapLines("$label (${pair.first})", txtP, contentW * 0.65f, 1).first()
                wr.canvas.drawText(nameStr, wr.m + 4f, wr.y + 10f, txtP)
                boldP.color = if (type == "income") Color.parseColor("#15803D") else Color.parseColor("#B91C1C")
                val amtStr = fmtMoney(pair.second, code, data.currencies)
                wr.canvas.drawText(amtStr, wr.m + contentW - 4f - boldP.measureText(amtStr), wr.y + 10f, boldP)
                wr.canvas.drawLine(wr.m, wr.y + 14f, wr.m + contentW, wr.y + 14f, lineP)
                wr.y += 14f
            }
            wr.y += 8f
        }
    }

    private fun colValue(tx: TransactionItem, col: PdfColumn, accMap: Map<String, AccountItem>, catMap: Map<String, CategoryItem>, txMap: Map<String, TransactionItem>, currencies: List<CurrencyItem>, includeSub: Boolean): String {
        val z = parseInstant(tx.txAt).atZone(ZoneId.systemDefault())
        return when (col) {
            PdfColumn.DATE -> z.format(dateFmt)
            PdfColumn.TIME -> z.format(timeFmt)
            PdfColumn.TYPE -> tx.txType.replaceFirstChar { it.uppercase() }
            PdfColumn.CATEGORY -> if (tx.txType == "transfer") "Transfer" else {
                val c = catMap[tx.categoryId]; val p = c?.parentId?.let { catMap[it] }
                when { c == null -> "—"; includeSub && p != null -> "${p.name} › ${c.name}"; else -> c.name }
            }
            PdfColumn.ACCOUNT -> {
                val from = accMap[tx.accountId]?.name ?: "—"
                if (tx.txType == "transfer") "$from → ${accMap[tx.toAccountId]?.name ?: "—"}" else from
            }
            PdfColumn.AMOUNT -> when (tx.txType) {
                "expense" -> "-${fmtMoney(tx.amount, tx.currencyCode, currencies)}"
                "income" -> "+${fmtMoney(tx.amount, tx.currencyCode, currencies)}"
                else -> if (tx.toCurrencyCode != null && tx.toCurrencyCode != tx.currencyCode && tx.toAmount != null)
                    "${fmtMoney(tx.amount, tx.currencyCode, currencies)} → ${fmtMoney(tx.toAmount, tx.toCurrencyCode, currencies)}"
                else fmtMoney(tx.amount, tx.currencyCode, currencies)
            }
            PdfColumn.TITLE -> tx.title?.takeIf { it.isNotBlank() } ?: "—"
            PdfColumn.NOTE -> tx.note?.takeIf { it.isNotBlank() } ?: "—"
            PdfColumn.POOL -> tx.sourcePoolId?.let { txMap[it] }?.let { pool ->
                val pn = catMap[pool.categoryId]?.name ?: pool.title ?: "Income"
                "$pn (${parseInstant(pool.txAt).atZone(ZoneId.systemDefault()).format(dateFmt)})"
            } ?: "—"
        }
    }

    fun generatePdf(context: Context, data: AppData, email: String, monthStartDay: Int, opts: PdfExportOptions): PdfExportResult = runCatching {
        val txs = filterTransactions(data, opts, monthStartDay)
        val accMap = data.accounts.associateBy { it.id }
        val catMap = data.categories.associateBy { it.id }
        val txMap = data.transactions.associateBy { it.id }
        val m = 28f
        val contentW = opts.orientation.w - m * 2f
        val genNow = java.time.ZonedDateTime.now().format(genFmt)
        val doc = PdfDocument()
        try {
            val wr = Writer(doc, opts.orientation.w, opts.orientation.h, m, "Generated by Dailey · $genNow")
            wr.openPage()
            val hdrBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0F172A") }
            val titleP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 15f; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) }
            val subP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#CBD5E1"); textSize = 8f }
            val safeTitle = opts.reportTitle.trim().ifBlank { "Dailey Financial Report" }
            val rangeTxt = periodRangeLabel(opts, monthStartDay)
            wr.canvas.drawRoundRect(RectF(m, wr.y, m + contentW, wr.y + 46f), 6f, 6f, hdrBg)
            wr.canvas.drawText(wrapLines(safeTitle, titleP, contentW * 0.68f, 1).first(), m + 12f, wr.y + 22f, titleP)
            wr.canvas.drawText(rangeTxt, m + contentW - 12f - subP.measureText(rangeTxt), wr.y + 21f, subP)
            val meta = listOfNotNull(if (opts.includeUserEmail && email.isNotBlank()) email else null, "${txs.size} entries", if (opts.selectedAccountIds.isNotEmpty()) "${opts.selectedAccountIds.size} account(s)" else "All accounts").joinToString("  ·  ")
            wr.canvas.drawText(wrapLines(meta, subP, contentW - 24f, 1).first(), m + 12f, wr.y + 36f, subP)
            wr.y += 54f
            if (opts.customNote.isNotBlank()) {
                val np = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#334155"); textSize = 7.8f }
                val nLines = wrapLines(opts.customNote, np, contentW - 16f, 3)
                val nh = nLines.size * 10.5f + 10f
                wr.canvas.drawRoundRect(RectF(m, wr.y, m + contentW, wr.y + nh), 4f, 4f, Paint().apply { color = Color.parseColor("#F1F5F9") })
                nLines.forEachIndexed { i, ln -> wr.canvas.drawText(ln, m + 8f, wr.y + 12f + i * 10.5f, np) }
                wr.y += nh + 8f
            }
            if (opts.includeSummary) drawSummaryCards(wr, txs, data.currencies, contentW)
            if (opts.includeAccountBalances) drawAccountBalances(wr, data, opts, contentW)
            if (opts.includeCategoryBreakdown) drawBreakdown(wr, txs, data, opts, contentW)
            if (opts.layout != PdfLayout.SUMMARY_ONLY && opts.columns.isNotEmpty()) {
                val cols = opts.columns
                val totalWt = cols.sumOf { it.weight.toDouble() }.toFloat()
                val colW = cols.map { contentW * (it.weight / totalWt) }
                val isCompact = opts.layout == PdfLayout.COMPACT
                val fs = when { isCompact -> 6.4f; opts.orientation == PdfOrientation.PORTRAIT && cols.size >= 8 -> 6.0f; opts.orientation == PdfOrientation.PORTRAIT && cols.size >= 7 -> 6.6f; else -> 7.4f }
                val hdrP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = fs; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) }
                val rowP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0F172A"); textSize = fs }
                val hdrFill = Paint().apply { color = Color.parseColor("#1E3A8A") }
                val zFill = Paint().apply { color = Color.parseColor("#F8FAFC") }
                val bLine = Paint().apply { color = Color.parseColor("#E2E8F0"); strokeWidth = 0.5f }
                fun drawHdr() {
                    wr.canvas.drawRect(m, wr.y, m + contentW, wr.y + 16f, hdrFill)
                    var cx = m
                    cols.forEachIndexed { i, c ->
                        val cw = colW[i]
                        if (c == PdfColumn.AMOUNT) wr.canvas.drawText(c.label, cx + cw - 4f - hdrP.measureText(c.label), wr.y + 11f, hdrP)
                        else wr.canvas.drawText(c.label, cx + 4f, wr.y + 11f, hdrP)
                        cx += cw
                    }
                    wr.y += 16f
                }
                drawSectionTitle(wr, "Transactions (${txs.size})", contentW)
                if (txs.isEmpty()) {
                    wr.canvas.drawText("No transactions match the selected filters.", m, wr.y + 10f, rowP)
                } else {
                    wr.ensure(24f); drawHdr(); wr.onNewPage = { drawHdr() }
                    val lh = fs + 2.6f
                    val maxL = if (isCompact) 1 else 2
                    txs.forEachIndexed { rIdx, tx ->
                        val cellLines = cols.mapIndexed { i, c -> wrapLines(colValue(tx, c, accMap, catMap, txMap, data.currencies, opts.includeSubcategoryPath), rowP, colW[i] - 8f, maxL) }
                        val rowH = (cellLines.maxOf { it.size } * lh + 5f).coerceAtLeast(if (isCompact) 12.5f else 14f)
                        wr.ensure(rowH)
                        if (rIdx % 2 == 1) wr.canvas.drawRect(m, wr.y, m + contentW, wr.y + rowH, zFill)
                        var cx = m
                        cols.forEachIndexed { i, c ->
                            val cw = colW[i]
                            rowP.color = if (c == PdfColumn.AMOUNT && opts.colorCodedAmounts) when (tx.txType) {
                                "income" -> Color.parseColor("#15803D"); "expense" -> Color.parseColor("#B91C1C"); else -> Color.parseColor("#334155")
                            } else Color.parseColor("#0F172A")
                            rowP.typeface = if (c == PdfColumn.AMOUNT) Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) else Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                            cellLines[i].forEachIndexed { li, txt ->
                                val baseline = wr.y + fs + 2.5f + li * lh
                                if (c == PdfColumn.AMOUNT) wr.canvas.drawText(txt, cx + cw - 4f - rowP.measureText(txt), baseline, rowP)
                                else wr.canvas.drawText(txt, cx + 4f, baseline, rowP)
                            }
                            cx += cw
                        }
                        wr.canvas.drawLine(m, wr.y + rowH, m + contentW, wr.y + rowH, bLine)
                        wr.y += rowH
                    }
                    wr.onNewPage = null
                }
            }
            wr.closePage()
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            val slug = safeTitle.replace(Regex("[^A-Za-z0-9]+"), "-").trim('-').ifBlank { "Dailey-Report" }.take(32)
            val file = File(dir, "$slug-${java.time.ZonedDateTime.now().format(fileFmt)}.pdf")
            FileOutputStream(file).use { doc.writeTo(it) }
            PdfExportResult(file = file, count = txs.size)
        } finally { doc.close() }
    }.getOrElse { PdfExportResult(error = it.message ?: "PDF generation failed") }

    fun sharePdf(context: Context, file: File, subject: String): String? = runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            clipData = ClipData.newRawUri(subject, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "Share PDF Report"))
        null
    }.getOrElse { it.message ?: "Unable to share PDF" }
}
