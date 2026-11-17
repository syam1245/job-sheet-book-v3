package com.example.jobsheetbook.data.repository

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
            estimatedCost = 5000,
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
            "dueDate", "pendingReason", "estimatedCost", "finalCost",
            "lastModified", "isDeleted", "displayJobId", "isArchived"
        )
        assertEquals(expectedKeys, jsonObject.keySet())

        val deserialized = gson.fromJson(json, JobEntity::class.java)
        assertEquals(entity, deserialized)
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
}
