package com.example.jobsheetbook.data.local.entities

import androidx.annotation.Keep
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.jobsheetbook.domain.models.LineItem
import com.example.jobsheetbook.domain.models.LineItemKind
import com.google.gson.annotations.SerializedName

@Keep
@Entity(
    tableName = "jobs",
    indices = [
        Index(value = ["customerPhone"]),
        Index(value = ["isDeleted", "isArchived", "status", "createdAt"]),
        Index(value = ["isDeleted", "dueDate"]),
        Index(value = ["lastModified"])
    ]
)
data class JobEntity(
    @PrimaryKey
    @SerializedName("jobId")
    val jobId: Long,
    @SerializedName("customerPhone")
    val customerPhone: String,
    @SerializedName("customerName")
    val customerName: String,
    @SerializedName("createdAt")
    val createdAt: Long = System.currentTimeMillis(),
    @SerializedName("itemType")
    val itemType: String, // Laptop/Desktop/Tablet
    @SerializedName("make")
    val make: String,
    @SerializedName("model")
    val model: String,
    @SerializedName("serialNumber")
    val serialNumber: String,
    @SerializedName("devicePassword")
    val devicePassword: String,
    @SerializedName("remarks")
    val remarks: String,
    @SerializedName("status")
    val status: String = "Received",
    // KNOWN LIMITATION: imagePaths stores absolute local file:// URIs (e.g. /data/user/0/.../files/img.jpg).
    // These paths are synced to Firestore but are only valid on the device that captured the images.
    // On other devices, the paths will be broken. Cross-device image access requires Firebase Storage.
    // Tracked in TECH_DEBT.md — do not fix speculatively without user request.
    @SerializedName("imagePaths")
    val imagePaths: List<String> = emptyList(),
    // Accessories (Stored as JSON via Converter)
    @SerializedName("accessories")
    val accessories: Map<String, Boolean> = emptyMap(),
    
    // Priority (Deprecated, keeping column with default to avoid DB migration)
    @SerializedName("priority")
    val priority: String = "P2 Standard",
    @SerializedName("jobTypes")
    val jobTypes: List<String> = emptyList(),
    @SerializedName("dueDate")
    val dueDate: Long? = null,
    @SerializedName("pendingReason")
    val pendingReason: String = "",
    
    // Cost tracking
    @SerializedName("finalCost")
    val finalCost: Int = 0,
    
    // Sync fields
    @SerializedName("lastModified")
    val lastModified: Long = System.currentTimeMillis(),
    @SerializedName("isDeleted")
    val isDeleted: Boolean = false,
    
    // Digital formatted ID (Deprecated in DB, keeping column to avoid migration)
    @SerializedName("displayJobId")
    val displayJobId: String? = null,
    
    // Archive
    @SerializedName("isArchived")
    val isArchived: Boolean = false,

    @androidx.room.ColumnInfo(defaultValue = "[]")
    @SerializedName("lineItems")
    val lineItems: List<LineItem> = emptyList(),

    @androidx.room.ColumnInfo(defaultValue = "0")
    @SerializedName("finalCostManualOverride")
    val finalCostManualOverride: Boolean = false
) {
    val displayId: String
        get() = if (!displayJobId.isNullOrBlank()) displayJobId else String.format(java.util.Locale.ROOT, "D-%05d", jobId)

    fun toMap(): Map<String, Any?> {
        return mapOf(
            "jobId" to jobId,
            "customerPhone" to customerPhone,
            "customerName" to customerName,
            "createdAt" to createdAt,
            "itemType" to itemType,
            "make" to make,
            "model" to model,
            "serialNumber" to serialNumber,
            "remarks" to remarks,
            "status" to status,
            "imagePaths" to imagePaths,
            "accessories" to accessories,
            "priority" to priority,
            "jobTypes" to jobTypes,
            "dueDate" to dueDate,
            "pendingReason" to pendingReason,
            "finalCost" to finalCost,
            "lastModified" to lastModified,
            "isDeleted" to isDeleted,
            "displayJobId" to displayJobId,
            "isArchived" to isArchived,
            "finalCostManualOverride" to finalCostManualOverride,
            "lineItems" to lineItems.map { item ->
                buildMap {
                    put("catalogId", item.catalogId)
                    put("name", item.name)
                    put("variant", item.variant)
                    put("kind", item.kind.name)
                    put("quantity", item.quantity)
                    put("unitPrice", item.unitPrice)
                    item.accountsCostSnapshot?.let { put("accountsCostSnapshot", it) }
                }
            }
        )
    }

    companion object {
        fun fromMap(map: Map<String, Any?>): JobEntity {
            return JobEntity(
                jobId = (map["jobId"] as? Number)?.toLong() ?: 0L,
                customerPhone = (map["customerPhone"] as? String) ?: "",
                customerName = (map["customerName"] as? String) ?: "",
                createdAt = (map["createdAt"] as? Number)?.toLong() ?: System.currentTimeMillis(),
                itemType = (map["itemType"] as? String) ?: "",
                make = (map["make"] as? String) ?: "",
                model = (map["model"] as? String) ?: "",
                serialNumber = (map["serialNumber"] as? String) ?: "",
                // Device passwords are device-local secrets and are never imported from cloud data.
                devicePassword = "",
                remarks = (map["remarks"] as? String) ?: "",
                status = (map["status"] as? String) ?: "Received",
                imagePaths = (map["imagePaths"] as? List<*>)
                    ?.mapNotNull { it as? String }
                    ?: emptyList(),
                accessories = (map["accessories"] as? Map<*, *>)
                    ?.entries
                    ?.mapNotNull { (k, v) ->
                        val key = k as? String
                        val value = v as? Boolean
                        if (key != null && value != null) key to value else null
                    }
                    ?.toMap()
                    ?: emptyMap(),
                priority = (map["priority"] as? String) ?: "P2 Standard",
                jobTypes = (map["jobTypes"] as? List<*>)
                    ?.mapNotNull { it as? String }
                    ?: emptyList(),
                dueDate = (map["dueDate"] as? Number)?.toLong(),
                pendingReason = (map["pendingReason"] as? String) ?: "",
                finalCost = (map["finalCost"] as? Number)?.toInt() ?: 0,
                // Default missing lastModified to 0L so incomplete remote records never win LWW conflict resolution.
                lastModified = (map["lastModified"] as? Number)?.toLong() ?: 0L,
                isDeleted = (map["isDeleted"] as? Boolean) ?: false,
                displayJobId = map["displayJobId"] as? String,
                isArchived = (map["isArchived"] as? Boolean) ?: false,
                lineItems = parseLineItems(map["lineItems"]),
                finalCostManualOverride = (map["finalCostManualOverride"] as? Boolean) ?: false
            )
        }

        private fun parseLineItems(raw: Any?): List<LineItem> {
            val list = raw as? List<*> ?: return emptyList()
            val result = mutableListOf<LineItem>()
            for (elem in list) {
                val itemMap = elem as? Map<*, *> ?: continue
                try {
                    val name = itemMap["name"] as? String ?: continue
                    val catalogId = itemMap["catalogId"] as? String
                    val variant = itemMap["variant"] as? String
                    val kindStr = itemMap["kind"] as? String ?: continue
                    val kind = try {
                        LineItemKind.valueOf(kindStr)
                    } catch (_: Exception) {
                        continue
                    }
                    val quantity = (itemMap["quantity"] as? Number)?.toInt()?.coerceIn(1, 99) ?: 1
                    val unitPrice = (itemMap["unitPrice"] as? Number)?.toInt()?.coerceAtLeast(0) ?: 0
                    val accountsCostSnapshot = (itemMap["accountsCostSnapshot"] as? Number)?.toInt()?.coerceAtLeast(0)
                    result.add(
                        LineItem(
                            catalogId = catalogId,
                            name = name,
                            variant = variant,
                            kind = kind,
                            quantity = quantity,
                            unitPrice = unitPrice,
                            accountsCostSnapshot = accountsCostSnapshot
                        )
                    )
                } catch (e: Exception) {
                    try {
                        android.util.Log.w("JobEntity", "Skipped malformed line item during parse", e)
                    } catch (_: RuntimeException) {
                        // android.util.Log is not mocked in plain JVM unit tests.
                    }
                }
            }
            return result
        }
    }
}
