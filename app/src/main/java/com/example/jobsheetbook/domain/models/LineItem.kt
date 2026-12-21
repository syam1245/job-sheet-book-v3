package com.example.jobsheetbook.domain.models

import androidx.annotation.Keep
import com.google.gson.annotations.SerializedName

@Keep
enum class LineItemKind {
    @SerializedName("SPARE") SPARE,
    @SerializedName("SERVICE") SERVICE,
    @SerializedName("UPGRADE") UPGRADE,
    @SerializedName("SERVICE_CHARGE") SERVICE_CHARGE
}

@Keep
data class LineItem(
    @SerializedName("catalogId") val catalogId: String? = null,
    @SerializedName("name") val name: String,
    @SerializedName("variant") val variant: String? = null,
    @SerializedName("kind") val kind: LineItemKind,
    @SerializedName("quantity") val quantity: Int = 1,
    @SerializedName("unitPrice") val unitPrice: Int = 0,
    @SerializedName("accountsCostSnapshot") val accountsCostSnapshot: Int? = null
) {
    val lineTotal: Int
        get() = (quantity.coerceAtLeast(0).toLong() * unitPrice.coerceAtLeast(0).toLong())
            .coerceAtMost(Int.MAX_VALUE.toLong())
            .toInt()
}
