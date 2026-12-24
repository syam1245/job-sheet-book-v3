package com.example.jobsheetbook.domain.catalog

import com.example.jobsheetbook.domain.models.LineItem
import com.example.jobsheetbook.domain.models.LineItemKind

object LineItemMath {
    const val DEFAULT_SERVICE_CHARGE = 500

    fun calculateTotal(items: List<LineItem>): Int {
        var total = 0L
        for (item in items) {
            total += item.quantity.coerceAtLeast(0).toLong() * item.unitPrice.coerceAtLeast(0).toLong()
            if (total >= Int.MAX_VALUE) return Int.MAX_VALUE
        }
        return total.toInt()
    }

    fun calculateTotalWithServiceCharge(items: List<LineItem>, serviceCharge: Int): Int {
        val total = calculateTotal(items).toLong() + serviceCharge.coerceAtLeast(0).toLong()
        return total.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
    }

    fun calculatePartsSubtotal(items: List<LineItem>): Int {
        var total = 0L
        for (item in items) {
            if (item.kind != LineItemKind.SPARE) continue
            total += item.quantity.coerceAtLeast(0).toLong() * item.unitPrice.coerceAtLeast(0).toLong()
            if (total >= Int.MAX_VALUE) return Int.MAX_VALUE
        }
        return total.toInt()
    }

    fun defaultServiceCharge(items: List<LineItem>): Int {
        val hasSpare = items.any { it.kind == LineItemKind.SPARE }
        return if (hasSpare) DEFAULT_SERVICE_CHARGE else 0
    }
}
