package com.thornhill.dailey.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
fun CalculatorKeypad(expression: String, onExpressionChange: (String) -> Unit) {
    val rows = listOf(
        listOf("7", "8", "9", "÷"),
        listOf("4", "5", "6", "×"),
        listOf("1", "2", "3", "-"),
        listOf(".", "0", "⌫", "+")
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                row.forEach { key ->
                    val isOp = key in listOf("÷", "×", "-", "+")
                    FilledTonalButton(
                        onClick = {
                            when (key) {
                                "⌫" -> onExpressionChange(expression.dropLast(1))
                                else -> onExpressionChange(expression + key)
                            }
                        },
                        modifier = Modifier.weight(1f).height(46.dp),
                        colors = if (isOp) {
                            ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer
                            )
                        } else ButtonDefaults.filledTonalButtonColors()
                    ) {
                        Text(key, fontWeight = if (isOp) FontWeight.Bold else FontWeight.Medium)
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilledTonalButton(
                onClick = { onExpressionChange("") },
                modifier = Modifier.weight(1f).height(42.dp)
            ) { Text("Clear") }
            FilledTonalButton(
                onClick = {
                    val res = evalExpression(expression)
                    if (res != null) {
                        onExpressionChange(String.format(Locale.US, "%.2f", res).trimEnd('0').trimEnd('.'))
                    }
                },
                modifier = Modifier.weight(1f).height(42.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            ) { Text("=", fontWeight = FontWeight.Bold) }
        }
    }
}
