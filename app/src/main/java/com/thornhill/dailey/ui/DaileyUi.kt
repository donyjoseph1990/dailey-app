package com.thornhill.dailey.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thornhill.dailey.data.*
import java.util.Locale

data class DaileyPalette(
    val blue: Color,
    val red: Color,
    val green: Color,
    val teal: Color,
    val amber: Color,
    val purple: Color
)

@Composable
fun rememberDaileyPalette(): DaileyPalette {
    val isDark = isSystemInDarkTheme()
    return remember(isDark) {
        if (isDark) DaileyPalette(
            blue = Color(0xFF64B5F6),
            red = Color(0xFFEF5350),
            green = Color(0xFF66BB6A),
            teal = Color(0xFF4DD0E1),
            amber = Color(0xFFFFB74D),
            purple = Color(0xFFBA68C8)
        ) else DaileyPalette(
            blue = Color(0xFF1565C0),
            red = Color(0xFFD32F2F),
            green = Color(0xFF2E7D32),
            teal = Color(0xFF00838F),
            amber = Color(0xFFEF6C00),
            purple = Color(0xFF6A1B9A)
        )
    }
}

fun accountGroupColor(groupType: String, p: DaileyPalette): Color = when (groupType.lowercase()) {
    "bank" -> p.blue
    "cash" -> p.green
    "savings" -> p.teal
    "card" -> p.amber
    "wallet" -> p.purple
    "loan" -> p.red
    else -> p.blue
}

fun txTypeColor(txType: String, p: DaileyPalette): Color = when (txType.lowercase()) {
    "income" -> p.green
    "expense" -> p.red
    "transfer" -> p.teal
    else -> p.blue
}

fun currencyLabel(code: String): String = when (code.uppercase(Locale.US)) {
    "SAR" -> "Saudi Balance (SAR)"
    "INR" -> "India Balance (INR)"
    "USD" -> "US Balance (USD)"
    else -> "$code Balance"
}

fun orderCurrencies(codes: Collection<String>, primary: String): List<String> =
    codes.distinct().sortedWith(compareBy<String>({ it != primary }, { it != "SAR" }, { it != "INR" }, { it }))

fun sumByCurrency(list: List<TransactionItem>): Map<String, Double> =
    list.groupBy { it.currencyCode }.mapValues { (_, items) -> items.sumOf { it.amount } }

fun fmtCurrencyMap(totals: Map<String, Double>, currencies: List<CurrencyItem>, primary: String): String {
    if (totals.isEmpty()) return fmtMoney(0.0, primary, currencies)
    return orderCurrencies(totals.keys, primary).joinToString("  •  ") { fmtMoney(totals[it] ?: 0.0, it, currencies) }
}

fun fmtPct(part: Double, whole: Double): String {
    if (whole <= 0.0) return "0%"
    val pct = (part / whole) * 100.0
    return if (pct > 0.0 && pct < 1.0) String.format(Locale.US, "%.1f%%", pct) else "${pct.toInt()}%"
}

@Composable
fun DaileyBadge(text: String, color: Color, modifier: Modifier = Modifier) {
    Surface(color = color.copy(alpha = 0.15f), shape = RoundedCornerShape(6.dp), modifier = modifier) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun DaileySearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.height(44.dp)
    ) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Default.Search, "Search", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text(
                        placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotEmpty()) {
                Icon(
                    Icons.Default.Close,
                    "Clear",
                    Modifier.size(18.dp).clickable { onQueryChange("") },
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DaileyAccentCard(
    accent: Color,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    highlighted: Boolean = false,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    val border = if (highlighted) BorderStroke(1.3.dp, accent.copy(alpha = 0.65f))
    else BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f))
    val clickMod = when {
        onClick != null && onLongClick != null -> Modifier.clip(shape).combinedClickable(onClick = onClick, onLongClick = onLongClick)
        onClick != null -> Modifier.clip(shape).clickable(onClick = onClick)
        else -> Modifier
    }
    Surface(shape = shape, color = containerColor, border = border, modifier = modifier.fillMaxWidth().then(clickMod)) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Box(Modifier.width(4.dp).fillMaxHeight().background(accent))
            Box(Modifier.weight(1f), content = content)
        }
    }
}

@Composable
fun DaileyFilterPill(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = if (selected) accent.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainerHigh,
        border = if (selected) BorderStroke(1.dp, accent.copy(alpha = 0.55f)) else null,
        modifier = modifier.height(34.dp)
    ) {
        Box(Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
            Text(
                label,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
fun DaileyCategoryPickerDialog(
    title: String,
    categories: List<CategoryItem>,
    selectedCategoryId: String?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    var browseParent by remember { mutableStateOf<CategoryItem?>(null) }
    val parents = remember(categories) {
        categories.filter { it.parentId == null }.sortedWith(compareBy({ it.sortOrder }, { it.name.lowercase() }))
    }
    val selParentId = remember(selectedCategoryId, categories) {
        val sel = categories.firstOrNull { it.id == selectedCategoryId }
        sel?.parentId ?: sel?.id
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            if (browseParent == null) Text(title, fontWeight = FontWeight.Bold)
            else Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { browseParent = null }, contentPadding = PaddingValues(end = 8.dp)) { Text("← Back") }
                Text(browseParent!!.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        text = {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val cur = browseParent
                if (cur == null) {
                    item {
                        Surface(
                            onClick = { onSelect(null); onDismiss() }, shape = RoundedCornerShape(10.dp),
                            color = if (selectedCategoryId == null) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("All Categories", Modifier.padding(12.dp), fontWeight = FontWeight.Medium) }
                    }
                    items(parents, key = { it.id }) { p ->
                        val kids = categories.count { it.parentId == p.id }
                        Surface(
                            onClick = { if (kids > 0) browseParent = p else { onSelect(p.id); onDismiss() } },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selParentId == p.id) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(p.name, fontWeight = if (selParentId == p.id) FontWeight.SemiBold else FontWeight.Normal, modifier = Modifier.weight(1f))
                                if (kids > 0) Text("›", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                } else {
                    val subs = categories.filter { it.parentId == cur.id }.sortedWith(compareBy({ it.sortOrder }, { it.name.lowercase() }))
                    item {
                        Surface(
                            onClick = { onSelect(cur.id); onDismiss() }, shape = RoundedCornerShape(10.dp),
                            color = if (selectedCategoryId == cur.id) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(12.dp)) {
                                Text(cur.name, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                                Text("All entries in this category & subcategories", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    item { HorizontalDivider(Modifier.padding(vertical = 4.dp)) }
                    items(subs, key = { it.id }) { s ->
                        Surface(
                            onClick = { onSelect(s.id); onDismiss() }, shape = RoundedCornerShape(10.dp),
                            color = if (selectedCategoryId == s.id) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(s.name, Modifier.padding(12.dp), fontWeight = if (selectedCategoryId == s.id) FontWeight.SemiBold else FontWeight.Normal) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}
