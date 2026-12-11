package com.example.util

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs

/**
 * Zero-RAM, zero-dependency recursive-descent arithmetic evaluator inspired by Kvaesitso & Raycast.
 * Safely evaluates expressions like `245*18`, `(120 + 45) / 3`, `15% * 200`, `12.5 * 4` directly
 * inside App Drawer & Search without launching a calculator app.
 *
 * Returns null if the query is not a valid arithmetic expression containing at least one operator
 * (so plain numbers like "2026" or app names don't trigger a math result card).
 */
object QuickMathEvaluator {

    private val ALLOWED_CHARS = Regex("^[0-9+\\-*/×÷().%\\s]+$")
    private val HAS_OPERATOR = Regex("[+\\-*/×÷%]")

    fun evaluateOrNull(rawInput: String): String? {
        val trimmed = rawInput.trim()
        if (trimmed.length < 2 || trimmed.length > 64) return null
        if (!ALLOWED_CHARS.matches(trimmed)) return null
        if (!HAS_OPERATOR.containsMatchIn(trimmed)) return null
        // Don't evaluate a lone leading minus like "-5" with no binary operator
        if (trimmed.startsWith("-") && !HAS_OPERATOR.containsMatchIn(trimmed.substring(1))) return null

        val normalized = trimmed
            .replace('×', '*')
            .replace('÷', '/')
            .replace(" ", "")
        if (normalized.isEmpty()) return null

        val parser = Parser(normalized)
        val value = runCatching { parser.parseExpression() }.getOrNull() ?: return null
        if (!parser.isAtEnd() || !value.isFinite()) return null
        if (abs(value) > 1e15) return null

        return formatResult(value)
    }

    private fun formatResult(value: Double): String {
        val cleaned = if (abs(value) < 1e-12) 0.0 else value
        val roundedLong = cleaned.toLong()
        if (abs(cleaned - roundedLong.toDouble()) < 1e-9) {
            return DecimalFormat("#,##0", DecimalFormatSymbols(Locale.US)).format(roundedLong)
        }
        return DecimalFormat("#,##0.######", DecimalFormatSymbols(Locale.US)).format(cleaned)
    }

    private class Parser(private val s: String) {
        private var pos = 0

        fun isAtEnd(): Boolean = pos >= s.length

        fun parseExpression(): Double {
            var left = parseTerm()
            while (pos < s.length) {
                when (s[pos]) {
                    '+' -> {
                        pos++
                        left += parseTerm()
                    }
                    '-' -> {
                        pos++
                        left -= parseTerm()
                    }
                    else -> break
                }
            }
            return left
        }

        private fun parseTerm(): Double {
            var left = parseUnary()
            while (pos < s.length) {
                when (s[pos]) {
                    '*' -> {
                        pos++
                        left *= parseUnary()
                    }
                    '/' -> {
                        pos++
                        val right = parseUnary()
                        if (abs(right) < 1e-15) throw ArithmeticException("Division by zero")
                        left /= right
                    }
                    else -> break
                }
            }
            return left
        }

        private fun parseUnary(): Double {
            if (pos < s.length) {
                if (s[pos] == '+') {
                    pos++
                    return parseUnary()
                }
                if (s[pos] == '-') {
                    pos++
                    return -parseUnary()
                }
            }
            var value = parsePrimary()
            while (pos < s.length && s[pos] == '%') {
                pos++
                value /= 100.0
            }
            return value
        }

        private fun parsePrimary(): Double {
            if (pos >= s.length) throw IllegalArgumentException("Unexpected end")
            if (s[pos] == '(') {
                pos++
                val v = parseExpression()
                if (pos >= s.length || s[pos] != ')') throw IllegalArgumentException("Unclosed '('")
                pos++
                return v
            }
            val start = pos
            var dotSeen = false
            while (pos < s.length) {
                val c = s[pos]
                if (c in '0'..'9') {
                    pos++
                } else if (c == '.' && !dotSeen) {
                    dotSeen = true
                    pos++
                } else {
                    break
                }
            }
            if (pos == start) throw IllegalArgumentException("Expected number")
            return s.substring(start, pos).toDouble()
        }
    }
}
