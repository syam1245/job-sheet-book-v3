package com.example.jobsheetbook.data.repository

import com.example.jobsheetbook.data.local.entities.ComponentRateEntity
import com.example.jobsheetbook.data.local.entities.JobEntity
import com.example.jobsheetbook.data.local.entities.JobEventEntity
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SerializationSafetyTest {

    private val gson = Gson()

    @Test
    fun chipLevelInfo_serializedKeysMatchPropertyNames() {
        val info = ChipLevelInfo(
            jobId = 101L,
            tmJobId = "TM-123",
            tmCost = 500,
            finalCost = 1200,
            workDone = "Replaced IC",
            tmStatus = "In Hand",
            pickedUp = true,
            pickedUpAt = 1000L,
            lastModified = 2000L,
            lastSyncUpdate = 3000L,
            isDeleted = false
        )
        val json = gson.toJson(info)
        val jsonObject = JsonParser.parseString(json).asJsonObject

        val expectedKeys = setOf(
            "jobId", "tmJobId", "tmCost", "finalCost", "workDone",
            "tmStatus", "pickedUp", "pickedUpAt", "lastModified",
            "lastSyncUpdate", "isDeleted"
        )
        assertEquals(expectedKeys, jsonObject.keySet())
        assertEquals(101L, jsonObject.get("jobId").asLong)
        assertEquals("TM-123", jsonObject.get("tmJobId").asString)
        assertEquals(500, jsonObject.get("tmCost").asInt)
        assertEquals(1200, jsonObject.get("finalCost").asInt)
        assertEquals("Replaced IC", jsonObject.get("workDone").asString)
        assertEquals("In Hand", jsonObject.get("tmStatus").asString)
        assertTrue(jsonObject.get("pickedUp").asBoolean)
        assertEquals(1000L, jsonObject.get("pickedUpAt").asLong)
        assertEquals(2000L, jsonObject.get("lastModified").asLong)
        assertEquals(3000L, jsonObject.get("lastSyncUpdate").asLong)
        assertEquals(false, jsonObject.get("isDeleted").asBoolean)

        // Verify deserialization back into ChipLevelInfo
        val deserialized = gson.fromJson(json, ChipLevelInfo::class.java)
        assertEquals(info, deserialized)
    }

    @Test
    fun jobNotificationState_serializedKeysMatchPropertyNames() {
        val state = JobNotificationState(
            jobId = 202L,
            notifyCount = 3,
            snoozedUntil = 4000L,
            lastNotifiedAt = 5000L
        )
        val json = gson.toJson(state)
        val jsonObject = JsonParser.parseString(json).asJsonObject

        val expectedKeys = setOf("jobId", "notifyCount", "snoozedUntil", "lastNotifiedAt")
        assertEquals(expectedKeys, jsonObject.keySet())
        assertEquals(202L, jsonObject.get("jobId").asLong)
        assertEquals(3, jsonObject.get("notifyCount").asInt)
        assertEquals(4000L, jsonObject.get("snoozedUntil").asLong)
        assertEquals(5000L, jsonObject.get("lastNotifiedAt").asLong)

        val deserialized = gson.fromJson(json, JobNotificationState::class.java)
        assertEquals(state, deserialized)
    }

    @Test
    fun partsOrderState_serializedKeysMatchPropertyNames() {
        val state = PartsOrderState(
            jobId = 303L,
            detectedParts = listOf("Display", "Battery"),
            orderStatus = "Ordered",
            confirmedOrder = true,
            detectedAt = 6000L,
            orderedAt = 7000L,
            arrivedAt = 8000L
        )
        val json = gson.toJson(state)
        val jsonObject = JsonParser.parseString(json).asJsonObject

        val expectedKeys = setOf(
            "jobId", "detectedParts", "orderStatus", "confirmedOrder",
            "detectedAt", "orderedAt", "arrivedAt"
        )
        assertEquals(expectedKeys, jsonObject.keySet())
        assertEquals(303L, jsonObject.get("jobId").asLong)
        assertEquals("Display", jsonObject.getAsJsonArray("detectedParts").get(0).asString)
        assertEquals("Battery", jsonObject.getAsJsonArray("detectedParts").get(1).asString)
        assertEquals("Ordered", jsonObject.get("orderStatus").asString)
        assertTrue(jsonObject.get("confirmedOrder").asBoolean)
        assertEquals(6000L, jsonObject.get("detectedAt").asLong)
        assertEquals(7000L, jsonObject.get("orderedAt").asLong)
        assertEquals(8000L, jsonObject.get("arrivedAt").asLong)

        val deserialized = gson.fromJson(json, PartsOrderState::class.java)
        assertEquals(state, deserialized)
    }

    @Test
    fun jobEntity_serializedKeysMatchPropertyNames() {
        val entity = JobEntity(
            jobId = 404L,
            customerPhone = "9876543210",
            customerName = "John Doe",
            createdAt = 1000L,
            itemType = "Laptop",
            make = "Dell",
            model = "XPS 15",
            serialNumber = "SN123",
            devicePassword = "pass",
            remarks = "Screen flicker",
            status = "Received",
            imagePaths = listOf("/path/1.jpg"),
            accessories = mapOf("Charger" to true),
            priority = "P1 Urgent",
            jobTypes = listOf("Hardware"),
            dueDate = 9000L,
            pendingReason = "Waiting for screen",
            finalCost = 4500,
            lastModified = 11000L,
            isDeleted = false,
            displayJobId = "D-00404",
            isArchived = false
        )
        val json = gson.toJson(entity)
        val jsonObject = JsonParser.parseString(json).asJsonObject

        val expectedKeys = setOf(
            "jobId", "customerPhone", "customerName", "createdAt", "itemType",
            "make", "model", "serialNumber", "devicePassword", "remarks",
            "status", "imagePaths", "accessories", "priority", "jobTypes",
            "dueDate", "pendingReason", "finalCost",
            "lastModified", "isDeleted", "displayJobId", "isArchived", "lineItems",
            "finalCostManualOverride"
        )
        assertEquals(expectedKeys, jsonObject.keySet())

        val deserialized = gson.fromJson(json, JobEntity::class.java)
        assertEquals(entity, deserialized)
    }

    @Test
    fun lineItem_serializedKeysMatchPropertyNames() {
        val item = com.example.jobsheetbook.domain.models.LineItem(
            catalogId = "display_change",
            name = "Display change",
            variant = "FHD",
            kind = com.example.jobsheetbook.domain.models.LineItemKind.SPARE,
            quantity = 2,
            unitPrice = 5000
        )
        val json = gson.toJson(item)
        val jsonObject = JsonParser.parseString(json).asJsonObject

        val expectedKeys = setOf("catalogId", "name", "variant", "kind", "quantity", "unitPrice")
        assertEquals(expectedKeys, jsonObject.keySet())
        assertEquals("display_change", jsonObject.get("catalogId").asString)
        assertEquals("Display change", jsonObject.get("name").asString)
        assertEquals("FHD", jsonObject.get("variant").asString)
        assertEquals("SPARE", jsonObject.get("kind").asString)
        assertEquals(2, jsonObject.get("quantity").asInt)
        assertEquals(5000, jsonObject.get("unitPrice").asInt)

        val deserialized = gson.fromJson(json, com.example.jobsheetbook.domain.models.LineItem::class.java)
        assertEquals(item, deserialized)
    }

    @Test
    fun lineItemKind_enumSerializedNames() {
        assertEquals("SPARE", com.example.jobsheetbook.domain.models.LineItemKind.SPARE.name)
        assertEquals("SERVICE", com.example.jobsheetbook.domain.models.LineItemKind.SERVICE.name)
        assertEquals("UPGRADE", com.example.jobsheetbook.domain.models.LineItemKind.UPGRADE.name)
        assertEquals("SERVICE_CHARGE", com.example.jobsheetbook.domain.models.LineItemKind.SERVICE_CHARGE.name)
    }

    @Test
    fun jobEntity_toMapAndFromMap_roundTripWithLineItems() {
        val lineItems = listOf(
            com.example.jobsheetbook.domain.models.LineItem(
                catalogId = "display_change",
                name = "Display change",
                variant = null,
                kind = com.example.jobsheetbook.domain.models.LineItemKind.SPARE,
                quantity = 1,
                unitPrice = 5000
            ),
            com.example.jobsheetbook.domain.models.LineItem(
                catalogId = null,
                name = "Service charge",
                variant = null,
                kind = com.example.jobsheetbook.domain.models.LineItemKind.SERVICE_CHARGE,
                quantity = 1,
                unitPrice = 500
            )
        )
        val entity = JobEntity(
            jobId = 1L,
            customerPhone = "9876543210",
            customerName = "John Doe",
            createdAt = 1000L,
            itemType = "Laptop",
            make = "Dell",
            model = "XPS",
            serialNumber = "SN1",
            devicePassword = "",
            remarks = "Display change",
            status = "Received",
            imagePaths = emptyList(),
            accessories = emptyMap(),
            priority = "P1 Urgent",
            jobTypes = emptyList(),
            dueDate = null,
            pendingReason = "",
            finalCost = 5500,
            lastModified = 2000L,
            isDeleted = false,
            displayJobId = "D-00001",
            isArchived = false,
            lineItems = lineItems
        )

        val map = entity.toMap()
        assertTrue(map.containsKey("lineItems"))
        val fromMapEntity = JobEntity.fromMap(map)

        assertEquals(entity.jobId, fromMapEntity.jobId)
        assertEquals(entity.lineItems, fromMapEntity.lineItems)
        assertEquals(2, fromMapEntity.lineItems.size)
        assertEquals("display_change", fromMapEntity.lineItems[0].catalogId)
        assertEquals(5000, fromMapEntity.lineItems[0].unitPrice)
        assertEquals(com.example.jobsheetbook.domain.models.LineItemKind.SERVICE_CHARGE, fromMapEntity.lineItems[1].kind)
    }

    @Test
    fun jobEntity_fromMap_missingOrMalformedLineItemsReturnsEmptyList() {
        val mapWithoutLineItems = mapOf<String, Any>(
            "jobId" to 2L,
            "customerPhone" to "1234567890",
            "customerName" to "Jane",
            "status" to "Received"
        )
        val entity1 = JobEntity.fromMap(mapWithoutLineItems)
        assertEquals(emptyList<com.example.jobsheetbook.domain.models.LineItem>(), entity1.lineItems)

        val mapWithMalformedLineItems = mapOf<String, Any>(
            "jobId" to 3L,
            "lineItems" to "not a list"
        )
        val entity2 = JobEntity.fromMap(mapWithMalformedLineItems)
        assertEquals(emptyList<com.example.jobsheetbook.domain.models.LineItem>(), entity2.lineItems)

        val mapWithMalformedElements = mapOf<String, Any>(
            "jobId" to 4L,
            "lineItems" to listOf("string item", 123)
        )
        val entity3 = JobEntity.fromMap(mapWithMalformedElements)
        assertEquals(emptyList<com.example.jobsheetbook.domain.models.LineItem>(), entity3.lineItems)
        assertEquals(false, entity1.finalCostManualOverride)

        val overriddenEntity = JobEntity(
            jobId = 5L,
            customerPhone = "1234567890",
            customerName = "Manual",
            itemType = "Laptop",
            make = "HP",
            model = "Envy",
            serialNumber = "",
            devicePassword = "",
            remarks = "",
            finalCost = 2400,
            finalCostManualOverride = true
        )
        val roundTripped = JobEntity.fromMap(overriddenEntity.toMap())
        assertTrue(roundTripped.finalCostManualOverride)
        assertEquals(2400, roundTripped.finalCost)
    }

    @Test
    fun jobEventEntity_serializedKeysMatchPropertyNames() {
        val event = JobEventEntity(
            eventId = "evt-123",
            jobId = 404L,
            timestamp = 2000L,
            eventType = "STATUS_CHANGE",
            description = "Changed to Delivered",
            lastModified = 3000L,
            isDeleted = false
        )
        val json = gson.toJson(event)
        val jsonObject = JsonParser.parseString(json).asJsonObject

        val expectedKeys = setOf(
            "eventId", "jobId", "timestamp", "eventType",
            "description", "lastModified", "isDeleted"
        )
        assertEquals(expectedKeys, jsonObject.keySet())

        val deserialized = gson.fromJson(json, JobEventEntity::class.java)
        assertEquals(event, deserialized)
    }

    @Test
    fun componentRateEntity_serializedKeysMatchPropertyNames() {
        val rate = ComponentRateEntity(
            id = "rate-1",
            name = "Laptop charger",
            brand = "Dell",
            specOrVariant = "65W C-type",
            category = "Charger",
            accountsCost = 2200,
            customerPrice = 2700,
            supplier = "Accounts",
            notes = "Original adapter",
            updatedAt = 5000L,
            isDeleted = false
        )
        val json = gson.toJson(rate)
        val jsonObject = JsonParser.parseString(json).asJsonObject

        val expectedKeys = setOf(
            "id", "name", "brand", "specOrVariant", "category",
            "accountsCost", "customerPrice", "supplier", "notes",
            "updatedAt", "isDeleted"
        )
        assertEquals(expectedKeys, jsonObject.keySet())

        val deserialized = gson.fromJson(json, ComponentRateEntity::class.java)
        assertEquals(rate, deserialized)
    }

    @Test
    fun lineItem_withAccountsCostSnapshot_roundTripsInJobEntityMap() {
        val item = com.example.jobsheetbook.domain.models.LineItem(
            catalogId = "rate:r1",
            name = "Dell Laptop charger",
            variant = "65W C-type",
            kind = com.example.jobsheetbook.domain.models.LineItemKind.SPARE,
            quantity = 1,
            unitPrice = 2700,
            accountsCostSnapshot = 2200
        )
        val entity = JobEntity(
            jobId = 10L,
            customerPhone = "9876543210",
            customerName = "Test",
            itemType = "Laptop",
            make = "Dell",
            model = "Latitude",
            serialNumber = "",
            devicePassword = "",
            remarks = "Charger",
            lineItems = listOf(item)
        )
        val roundTripped = JobEntity.fromMap(entity.toMap())
        assertEquals(1, roundTripped.lineItems.size)
        assertEquals(2200, roundTripped.lineItems[0].accountsCostSnapshot)
        assertEquals(2700, roundTripped.lineItems[0].unitPrice)
    }
}
