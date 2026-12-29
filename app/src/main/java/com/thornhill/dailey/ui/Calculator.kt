package com.thornhill.dailey.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

fun evalExpression(raw: String): Double? {
    val s = raw.replace(" ", "").replace("×", "*").replace("÷", "/")
        .trimEnd('+', '-', '*', '/', '.')
    if (s.isEmpty()) return null
    var pos = 0

    fun peek(): Char? = if (pos < s.length) s[pos] else null

    fun parseNumber(): Double? {
        val start = pos
        while (peek()?.let { it.isDigit() || it == '.' } == true) pos++
        return s.substring(start, pos).toDoubleOrNull()
    }

    fun parseFactor(): Double? = when (peek()) {
        '+' -> { pos++; parseFactor() }
        '-' -> { pos++; parseFactor()?.let { -it } }
        else -> parseNumber()
    }

    fun parseTerm(): Double? {
        var left = parseFactor() ?: return null
        while (peek() == '*' || peek() == '/') {
            val op = s[pos++]
            val right = parseFactor() ?: return left
            left = if (op == '*') left * right else {
                if (right == 0.0) return null else left / right
            }
        }
        return left
    }

    fun parseExpr(): Double? {
        var left = parseTerm() ?: return null
        while (peek() == '+' || peek() == '-') {
            val op = s[pos++]
            val right = parseTerm() ?: return left
            left = if (op == '+') left + right else left - right
        }
        return left
    }

    val v = parseExpr()
    return if (v != null && v.isFinite()) v else null
}

@Composable
fun CalculatorKeypad(
    expression: String,
    onExpressionChange: (String) -> Unit,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    onDone: () -> Unit = {}
) {
    val rows = listOf(
        listOf("7", "8", "9", "÷"),
        listOf("4", "5", "6", "×"),
        listOf("1", "2", "3", "-"),
        listOf(".", "0", "⌫", "+")
    )
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                row.forEach { key ->
                    val isOp = key in listOf("÷", "×", "-", "+")
                    Surface(
                        onClick = {
                            when (key) {
                                "⌫" -> onExpressionChange(expression.dropLast(1))
                                else -> onExpressionChange(expression + key)
                            }
                        },
                        modifier = Modifier.weight(1f).height(42.dp),
                        shape = RoundedCornerShape(8.dp),
                        color = if (isOp) accentColor.copy(alpha = 0.16f)
                        else MaterialTheme.colorScheme.surfaceContainerHighest
                    ) {
                        Box(contentAlignment = androidx.compose.ui.Alignment.Center) {
                            Text(
                                text = key,
                                fontSize = if (isOp) 19.sp else 17.sp,
                                fontWeight = if (isOp) FontWeight.Bold else FontWeight.Medium,
                                color = if (isOp) accentColor else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Surface(
                onClick = { onExpressionChange("") },
                modifier = Modifier.weight(1f).height(40.dp),
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Box(contentAlignment = androidx.compose.ui.Alignment.Center) {
                    Text("C", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.error)
                }
            }
            Surface(
                onClick = {
                    val res = evalExpression(expression)
                    if (res != null) {
                        onExpressionChange(String.format(Locale.US, "%.2f", res).trimEnd('0').trimEnd('.'))
                    }
                },
                modifier = Modifier.weight(1f).height(40.dp),
                shape = RoundedCornerShape(8.dp),
                color = accentColor.copy(alpha = 0.22f)
            ) {
                Box(contentAlignment = androidx.compose.ui.Alignment.Center) {
                    Text("=", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = accentColor)
                }
            }
            Surface(
                onClick = {
                    val res = evalExpression(expression)
                    if (res != null && expression.any { it in listOf('+', '-', '×', '÷') }) {
                        onExpressionChange(String.format(Locale.US, "%.2f", res).trimEnd('0').trimEnd('.'))
                    }
                    onDone()
                },
                modifier = Modifier.weight(2f).height(40.dp),
                shape = RoundedCornerShape(8.dp),
                color = accentColor
            ) {
                Box(contentAlignment = androidx.compose.ui.Alignment.Center) {
                    Text("Done", fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        }
    }
}
