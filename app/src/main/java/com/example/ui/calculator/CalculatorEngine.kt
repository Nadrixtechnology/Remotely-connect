package com.example.ui.calculator

import com.example.data.CalcHistoryEntry
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

data class CalculatorUiState(
    val display: String = "0",
    val expression: String = "",
    val history: List<CalcHistoryEntry> = emptyList(),
    val isError: Boolean = false
)

class CalculatorEngine(
    private val pinMatcher: (String) -> Boolean
) {
    private var currentInput: String = "0"
    private var pendingOperand: BigDecimal? = null
    private var pendingOperator: String? = null
    private var resetInputOnNextDigit: Boolean = false
    private var expressionLabel: String = ""
    private var errorState: Boolean = false
    private var keySequenceBuffer: StringBuilder = StringBuilder()
    private val historyEntries = mutableListOf<CalcHistoryEntry>()

    var state: CalculatorUiState = CalculatorUiState()
        private set

    fun pressDigit(digit: String): Boolean {
        if (errorState) {
            clearAll()
        }
        keySequenceBuffer.append(digit)
        if (keySequenceBuffer.length > 24) {
            keySequenceBuffer.delete(0, keySequenceBuffer.length - 24)
        }
        if (resetInputOnNextDigit || currentInput == "0") {
            currentInput = digit
            resetInputOnNextDigit = false
        } else if (currentInput.replace("-", "").replace(".", "").length < 14) {
            currentInput += digit
        }
        publish()
        return false
    }

    fun pressDecimal() {
        if (errorState) clearAll()
        keySequenceBuffer.clear()
        if (resetInputOnNextDigit) {
            currentInput = "0."
            resetInputOnNextDigit = false
        } else if (!currentInput.contains(".")) {
            currentInput += "."
        }
        publish()
    }

    fun pressOperator(op: String) {
        if (errorState) return
        keySequenceBuffer.clear()
        val value = currentInput.toBigDecimalOrNull() ?: BigDecimal.ZERO
        if (pendingOperand != null && pendingOperator != null && !resetInputOnNextDigit) {
            val evaluated = evaluate(pendingOperand!!, value, pendingOperator!!)
            if (evaluated == null) {
                setError()
                return
            }
            pendingOperand = evaluated
            currentInput = format(evaluated)
        } else {
            pendingOperand = value
        }
        pendingOperator = op
        expressionLabel = "${format(pendingOperand!!)} $op"
        resetInputOnNextDigit = true
        publish()
    }

    fun pressEquals(): Boolean {
        val candidate = "${keySequenceBuffer}="
        keySequenceBuffer.clear()
        if (pinMatcher(candidate)) {
            clearAll()
            return true
        }
        if (errorState) return false
        val left = pendingOperand ?: return false
        val op = pendingOperator ?: return false
        val right = currentInput.toBigDecimalOrNull() ?: BigDecimal.ZERO
        val expr = "${format(left)} $op ${format(right)}"
        val result = evaluate(left, right, op)
        if (result == null) {
            setError()
            return false
        }
        val formatted = format(result)
        historyEntries.add(
            0,
            CalcHistoryEntry(
                expression = expr,
                result = formatted,
                timestampMs = System.currentTimeMillis()
            )
        )
        if (historyEntries.size > 40) historyEntries.removeAt(historyEntries.lastIndex)
        expressionLabel = "$expr ="
        currentInput = formatted
        pendingOperand = null
        pendingOperator = null
        resetInputOnNextDigit = true
        publish()
        return false
    }

    fun pressPercent() {
        if (errorState) return
        keySequenceBuffer.clear()
        val current = currentInput.toBigDecimalOrNull() ?: return
        val result = if (pendingOperand != null && (pendingOperator == "+" || pendingOperator == "−" || pendingOperator == "-")) {
            pendingOperand!!.multiply(current).divide(BigDecimal(100), MathContext.DECIMAL128)
        } else {
            current.divide(BigDecimal(100), MathContext.DECIMAL128)
        }
        currentInput = format(result)
        resetInputOnNextDigit = false
        publish()
    }

    fun pressToggleSign() {
        if (errorState || currentInput == "0") return
        keySequenceBuffer.clear()
        currentInput = if (currentInput.startsWith("-")) {
            currentInput.removePrefix("-")
        } else {
            "-$currentInput"
        }
        publish()
    }

    fun pressBackspace() {
        if (errorState) {
            clearAll()
            return
        }
        if (keySequenceBuffer.isNotEmpty()) {
            keySequenceBuffer.deleteCharAt(keySequenceBuffer.length - 1)
        }
        if (resetInputOnNextDigit) return
        currentInput = when {
            currentInput.length <= 1 -> "0"
            currentInput.length == 2 && currentInput.startsWith("-") -> "0"
            else -> currentInput.dropLast(1)
        }
        publish()
    }

    fun clearAll() {
        currentInput = "0"
        pendingOperand = null
        pendingOperator = null
        resetInputOnNextDigit = false
        expressionLabel = ""
        errorState = false
        keySequenceBuffer.clear()
        publish()
    }

    fun clearHistory() {
        historyEntries.clear()
        publish()
    }

    fun recallHistoryEntry(entry: CalcHistoryEntry) {
        errorState = false
        currentInput = entry.result
        expressionLabel = entry.expression
        pendingOperand = null
        pendingOperator = null
        resetInputOnNextDigit = true
        keySequenceBuffer.clear()
        publish()
    }

    private fun evaluate(left: BigDecimal, right: BigDecimal, op: String): BigDecimal? {
        return try {
            when (op) {
                "+" -> left.add(right, MathContext.DECIMAL128)
                "−", "-" -> left.subtract(right, MathContext.DECIMAL128)
                "×", "*" -> left.multiply(right, MathContext.DECIMAL128)
                "÷", "/" -> {
                    if (right.compareTo(BigDecimal.ZERO) == 0) null
                    else left.divide(right, 10, RoundingMode.HALF_UP)
                }
                else -> right
            }
        } catch (_: ArithmeticException) {
            null
        }
    }

    private fun format(value: BigDecimal): String {
        val stripped = value.stripTrailingZeros()
        return if (stripped.compareTo(BigDecimal.ZERO) == 0) {
            "0"
        } else if (stripped.precision() > 12 || stripped.scale() < -9) {
            stripped.round(MathContext(10, RoundingMode.HALF_UP)).toEngineeringString()
        } else {
            stripped.toPlainString()
        }
    }

    private fun setError() {
        errorState = true
        currentInput = "Error"
        expressionLabel = ""
        pendingOperand = null
        pendingOperator = null
        resetInputOnNextDigit = true
        publish()
    }

    private fun publish() {
        state = CalculatorUiState(
            display = currentInput,
            expression = expressionLabel,
            history = historyEntries.toList(),
            isError = errorState
        )
    }
}
