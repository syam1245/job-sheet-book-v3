package com.example.jobsheetbook.domain.catalog

import com.example.jobsheetbook.domain.models.LineItem
import com.example.jobsheetbook.domain.models.LineItemKind

object RemarksBuilder {

    fun buildRemarks(items: List<LineItem>, freeText: String = ""): String {
        val itemPart = items
            .filter { it.kind != LineItemKind.SERVICE_CHARGE }
            .joinToString(", ") { item ->
                if (!item.variant.isNullOrBlank()) {
                    "${item.name} (${item.variant})"
                } else {
                    item.name
                }
            }

        return when {
            itemPart.isNotBlank() && freeText.isNotBlank() -> "$itemPart | $freeText"
            itemPart.isNotBlank() -> itemPart
            else -> freeText
        }
    }

    fun parseFreeText(remarks: String, hasLineItems: Boolean): String {
        if (!hasLineItems) return remarks
        val pipeIndex = remarks.indexOf(" | ")
        return if (pipeIndex != -1) {
            remarks.substring(pipeIndex + 3)
        } else {
            ""
        }
    }
}
