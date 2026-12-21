package com.example.jobsheetbook.data.local.entities

import androidx.annotation.Keep
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.google.gson.annotations.SerializedName

/**
 * User-managed component rate entry (e.g. Laptop charger 65W C-type Dell - ₹2200).
 * Kept separate from [com.example.jobsheetbook.domain.catalog.ServiceCatalog] so
 * supplier/accounts costs stay distinct from customer service billing templates.
 */
@Keep
@Entity(
    tableName = "component_rates",
    indices = [
        Index(value = ["isDeleted", "updatedAt"]),
        Index(value = ["category"])
    ]
)
data class ComponentRateEntity(
    @PrimaryKey
    @SerializedName("id")
    val id: String,
    @SerializedName("name")
    val name: String,
    @SerializedName("brand")
    val brand: String = "",
    @SerializedName("specOrVariant")
    val specOrVariant: String = "",
    @SerializedName("category")
    val category: String = "",
    @SerializedName("accountsCost")
    val accountsCost: Int = 0,
    @SerializedName("customerPrice")
    val customerPrice: Int? = null,
    @SerializedName("supplier")
    val supplier: String = "",
    @SerializedName("notes")
    val notes: String = "",
    @SerializedName("updatedAt")
    val updatedAt: Long = System.currentTimeMillis(),
    @SerializedName("isDeleted")
    val isDeleted: Boolean = false
) {
    fun toMap(): Map<String, Any?> = mapOf(
        "id" to id,
        "name" to name,
        "brand" to brand,
        "specOrVariant" to specOrVariant,
        "category" to category,
        "accountsCost" to accountsCost,
        "customerPrice" to customerPrice,
        "supplier" to supplier,
        "notes" to notes,
        "updatedAt" to updatedAt,
        "isDeleted" to isDeleted
    )

    companion object {
        fun fromMap(map: Map<String, Any?>, documentId: String? = null): ComponentRateEntity {
            val id = (map["id"] as? String)?.takeIf { it.isNotBlank() }
                ?: documentId?.takeIf { it.isNotBlank() }
                ?: throw IllegalArgumentException("ComponentRate missing id")
            val name = (map["name"] as? String)?.trim().orEmpty()
            if (name.isBlank()) {
                throw IllegalArgumentException("ComponentRate $id missing name")
            }
            return ComponentRateEntity(
                id = id,
                name = name,
                brand = (map["brand"] as? String).orEmpty(),
                specOrVariant = (map["specOrVariant"] as? String).orEmpty(),
                category = (map["category"] as? String).orEmpty(),
                accountsCost = (map["accountsCost"] as? Number)?.toInt()?.coerceAtLeast(0) ?: 0,
                customerPrice = (map["customerPrice"] as? Number)?.toInt()?.coerceAtLeast(0),
                supplier = (map["supplier"] as? String).orEmpty(),
                notes = (map["notes"] as? String).orEmpty(),
                updatedAt = (map["updatedAt"] as? Number)?.toLong() ?: 0L,
                isDeleted = (map["isDeleted"] as? Boolean) ?: false
            )
        }
    }
}
