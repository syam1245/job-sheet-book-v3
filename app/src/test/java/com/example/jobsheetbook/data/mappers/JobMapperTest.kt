package com.example.jobsheetbook.data.mappers

import com.example.jobsheetbook.data.local.DevicePasswordCrypto
import com.example.jobsheetbook.data.local.entities.JobEntity
import com.example.jobsheetbook.domain.models.JobStatus
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class JobMapperTest {

    @Before
    fun setup() {
        mockkObject(DevicePasswordCrypto)
        every { DevicePasswordCrypto.encrypt(any()) } answers {
            val raw = firstArg<String>()
            if (raw.isEmpty() || raw.startsWith("enc:v1:")) raw else "enc:v1:$raw"
        }
        every { DevicePasswordCrypto.decrypt(any()) } answers {
            val stored = firstArg<String>()
            if (stored.startsWith("enc:v1:")) stored.removePrefix("enc:v1:") else stored
        }
    }

    @After
    fun tearDown() {
        unmockkObject(DevicePasswordCrypto)
    }

    @Test
    fun `toDomain maps basic fields correctly`() {
        val entity = JobEntity(
            jobId = 1L,
            customerPhone = "1234567890",
            customerName = "John Doe",
            createdAt = 1000L,
            itemType = "Laptop",
            make = "Dell",
            model = "XPS",
            serialNumber = "SN123",
            devicePassword = "pass",
            remarks = "Broken screen",
            status = "Work in-progress",
            imagePaths = listOf("path1", "path2"),
            accessories = mapOf("adapter" to true),
            jobTypes = listOf("HW Repair"),
            dueDate = 2000L,
            pendingReason = "Waiting for parts",
            finalCost = 0,
            lastModified = 1500L,
            isDeleted = false,
            displayJobId = "D-00001",
            isArchived = false,
            lineItems = listOf(
                com.example.jobsheetbook.domain.models.LineItem(
                    catalogId = "ram_upgrade",
                    name = "RAM upgrade",
                    variant = null,
                    kind = com.example.jobsheetbook.domain.models.LineItemKind.UPGRADE,
                    quantity = 1,
                    unitPrice = 2500
                )
            )
        )

        val domain = entity.toDomain()

        assertEquals(1L, domain.jobId)
        assertEquals(JobStatus.IN_PROGRESS, domain.status)
        assertEquals("Work in-progress", domain.rawStatus)
        assertEquals("John Doe", domain.customerName)
        assertEquals(listOf("path1", "path2"), domain.imagePaths)
        assertEquals(mapOf("adapter" to true), domain.accessories)
        assertEquals(1, domain.lineItems.size)
        assertEquals("ram_upgrade", domain.lineItems[0].catalogId)
        assertEquals(2500, domain.lineItems[0].unitPrice)

        val entityBack = domain.toEntity()
        assertEquals(domain.lineItems, entityBack.lineItems)
    }

    @Test
    fun `toEntity maps back correctly preserving unknown status`() {
        val entity = JobEntity(
            jobId = 1L,
            customerPhone = "123",
            customerName = "Jane",
            itemType = "PC",
            make = "HP",
            model = "Pavilion",
            serialNumber = "",
            devicePassword = "",
            remarks = "",
            status = "Some weird legacy status" // UNKNOWN
        )

        val domain = entity.toDomain()
        assertEquals(JobStatus.UNKNOWN, domain.status)
        assertEquals("Some weird legacy status", domain.rawStatus)

        val mappedBack = domain.toEntity()
        assertEquals("Some weird legacy status", mappedBack.status)
    }

    @Test
    fun `Blank name maps to Walk-in through the mapper`() {
        val entity = JobEntity(
            jobId = 1L,
            customerPhone = "",
            customerName = "",
            createdAt = 1000L,
            itemType = "Laptop",
            make = "Dell",
            model = "XPS",
            serialNumber = "",
            devicePassword = "",
            remarks = "",
            status = "Delivered",
            imagePaths = emptyList(),
            accessories = emptyMap(),
            jobTypes = emptyList(),
            dueDate = null,
            pendingReason = "",
            finalCost = 1000,
            lastModified = 1500L,
            isDeleted = false,
            displayJobId = null,
            isArchived = false
        )

        val domain = entity.toDomain()
        assertEquals("Walk-in", domain.customerName)
    }
}
