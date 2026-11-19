package com.example.jobsheetbook.domain.catalog

import com.example.jobsheetbook.domain.models.LineItem
import com.example.jobsheetbook.domain.models.LineItemKind

object LineItemMath {
    const val DEFAULT_SERVICE_CHARGE = 500

    fun calculateTotal(items: List<LineItem>): Int {
        return items.sumOf { it.quantity * it.unitPrice }
    }

    fun calculatePartsSubtotal(items: List<LineItem>): Int {
        return items.filter { it.kind == LineItemKind.SPARE }.sumOf { it.quantity * it.unitPrice }
    }

    fun defaultServiceCharge(items: List<LineItem>): Int {
        val hasSpare = items.any { it.kind == LineItemKind.SPARE }
        return if (hasSpare) DEFAULT_SERVICE_CHARGE else 0
    }
}
