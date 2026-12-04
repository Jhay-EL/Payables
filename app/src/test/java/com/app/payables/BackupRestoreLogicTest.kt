package com.app.payables

import com.app.payables.data.BackupData
import com.app.payables.data.BackupRestoreManager
import com.app.payables.data.Category
import com.app.payables.data.ConflictResolution
import com.app.payables.data.CustomPaymentMethod
import com.app.payables.data.Payable
import com.app.payables.data.PriceHistoryEntry
import com.app.payables.data.RestoreConflictItem
import com.app.payables.util.IconBackupHelper
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class BackupRestoreLogicTest {

    @Test
    fun backupData_roundTripPreservesAllEntitiesAndDefaults() {
        val payable = Payable(
            id = "p-1",
            title = "Netflix",
            amount = "15.99",
            description = "Standard",
            isRecurring = true,
            billingDateMillis = 19_000L * Payable.MILLIS_PER_DAY,
            billingCycle = "Monthly",
            currency = "USD",
            category = "Entertainment",
            paymentMethod = "Main Card",
            customIconUri = "file:///data/user/0/com.app.payables/files/brand_logos/netflix.png",
            priceHistory = listOf(
                PriceHistoryEntry(
                    effectiveDateMillis = 19_000L * Payable.MILLIS_PER_DAY,
                    amount = "13.99",
                    currency = "USD"
                ),
                PriceHistoryEntry(
                    effectiveDateMillis = 19_365L * Payable.MILLIS_PER_DAY,
                    amount = "15.99",
                    currency = "USD"
                )
            )
        )
        val category = Category(
            id = "c-1",
            name = "Utilities",
            colorValue = 0xFF123456L,
            iconName = "Home",
            count = "2",
            isDefault = false,
            sortOrder = 7
        )
        val method = CustomPaymentMethod(
            id = "pm-1",
            name = "Main Card",
            lastFourDigits = "4242",
            iconName = "CreditCard",
            colorValue = 0xFF654321L
        )
        val original = BackupData(
            payables = listOf(payable),
            categories = listOf(category),
            customPaymentMethods = listOf(method),
            iconFiles = mapOf("netflix.png" to "YWJj"),
            importedIconsList = listOf("file:///data/user/0/com.app.payables/files/brand_logos/netflix.png")
        )

        val json = BackupData.toJson(original)
        val decoded = BackupData.fromJsonOrNull(json)

        assertEquals(original, decoded)
    }

    @Test
    fun backupData_fromJsonOrNull_coercesLegacyMissingAndNullFields() {
        val legacyJson = """
            {
              "payables": [
                {
                  "id": "p-legacy",
                  "title": "Gym",
                  "amount": "29.00",
                  "billingDateMillis": 1700000000000,
                  "description": null,
                  "category": null
                }
              ],
              "categories": [
                {
                  "id": "c-legacy",
                  "name": "Fitness",
                  "colorValue": 123456,
                  "iconName": "FitnessCenter"
                }
              ],
              "iconFiles": null
            }
        """.trimIndent()

        val decoded = BackupData.fromJsonOrNull(legacyJson)
        assertNotNull(decoded)
        assertEquals(1, decoded!!.payables.size)
        assertEquals("", decoded.payables[0].description)
        assertEquals("Not set", decoded.payables[0].category)
        assertTrue(decoded.payables[0].priceHistory.isEmpty())
        assertEquals(0, decoded.categories[0].sortOrder)
        assertTrue(decoded.customPaymentMethods.isEmpty())
        assertTrue(decoded.iconFiles.isEmpty())
        assertTrue(decoded.importedIconsList.isEmpty())
    }

    @Test
    fun backupData_fromJsonOrNull_rejectsMalformedAndNonBackupJson() {
        assertNull(BackupData.fromJsonOrNull(""))
        assertNull(BackupData.fromJsonOrNull("{not valid json"))
        assertNull(BackupData.fromJsonOrNull("[]"))
        assertNull(BackupData.fromJsonOrNull("""{"unrelated": 123}"""))
    }

    @Test
    fun resolveRestoredIconUri_rewritesCrossDeviceFilePathToLocalBrandLogos() {
        val tempRoot = Files.createTempDirectory("payables_icon_test").toFile()
        try {
            val logosDir = File(tempRoot, "brand_logos").apply { mkdirs() }
            val restoredFile = File(logosDir, "spotify_123.png").apply { writeBytes(byteArrayOf(1, 2, 3)) }

            val oldDeviceUri = "file:///data/user/10/com.app.payables/files/brand_logos/spotify_123.png"
            val resolved = IconBackupHelper.resolveRestoredIconUri(oldDeviceUri, logosDir)

            assertNotNull(resolved)
            assertTrue(resolved!!.startsWith("file:///"))
            assertTrue(resolved.endsWith("/brand_logos/spotify_123.png"))
            assertEquals(restoredFile.canonicalPath, File(java.net.URI(resolved)).canonicalPath)

            // Remote URLs must pass through unmodified
            val remoteUrl = "https://cdn.brandfetch.io/spotify.com/icon.png"
            assertEquals(remoteUrl, IconBackupHelper.resolveRestoredIconUri(remoteUrl, logosDir))
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun buildMergePlan_handlesCategoryNameCollisionSortOrderAndApplyToAll() = runBlocking {
        val incomingPayableNew = Payable(id = "p-new", title = "Cloud", amount = "5.00", billingDateMillis = 1000L)
        val incomingPayableConflict1 = Payable(id = "p-c1", title = "Spotify", amount = "11.99", billingDateMillis = 2000L)
        val incomingPayableConflict2 = Payable(id = "p-c2", title = "HBO", amount = "9.99", billingDateMillis = 3000L)

        val existingPayable1 = Payable(id = "p-c1", title = "Spotify Old", amount = "9.99", billingDateMillis = 2000L)
        val existingPayable2 = Payable(id = "p-c2", title = "HBO Old", amount = "8.99", billingDateMillis = 3000L)

        val incomingCatNew = Category(
            id = "cat-new",
            name = "Pets",
            colorValue = 111L,
            iconName = "Pets",
            sortOrder = 9
        )
        val incomingCatSameName = Category(
            id = "cat-backup-ent",
            name = "Entertainment",
            colorValue = 222L,
            iconName = "PlayArrow",
            sortOrder = 4
        )
        val existingDefaultCat = Category(
            id = "default_entertainment",
            name = "Entertainment",
            colorValue = 333L,
            iconName = "PlayArrow",
            isDefault = true,
            sortOrder = 0
        )

        val backup = BackupData(
            payables = listOf(incomingPayableNew, incomingPayableConflict1, incomingPayableConflict2),
            categories = listOf(incomingCatNew, incomingCatSameName),
            customPaymentMethods = emptyList()
        )

        val prompted = mutableListOf<Pair<RestoreConflictItem, Int>>()
        val plan = BackupRestoreManager.buildMergePlan(
            backupData = backup,
            existingPayables = listOf(existingPayable1, existingPayable2),
            existingCategories = listOf(existingDefaultCat),
            existingPaymentMethods = emptyList(),
            resolveConflict = { item, remaining ->
                prompted += item to remaining
                // Overwrite all on the very first prompt (3 total conflicts)
                ConflictResolution.Overwrite(applyToAll = true)
            }
        )

        assertNotNull(plan)
        plan!!
        // Should only have prompted once because applyToAll = true covered remaining 2 conflicts
        assertEquals(1, prompted.size)
        assertEquals(3, prompted[0].second)

        assertEquals(listOf(incomingPayableNew), plan.payablesToInsert)
        assertEquals(listOf(incomingPayableConflict1, incomingPayableConflict2), plan.payablesToUpdate)
        assertEquals(listOf(incomingCatNew), plan.categoriesToInsert)
        // New category retains sortOrder = 9
        assertEquals(9, plan.categoriesToInsert[0].sortOrder)
        // Name-matched default category preserves existing id and isDefault = true
        assertEquals(1, plan.categoriesToUpdate.size)
        assertEquals("default_entertainment", plan.categoriesToUpdate[0].id)
        assertTrue(plan.categoriesToUpdate[0].isDefault)
        assertEquals(0, plan.skippedCount)
    }

    @Test
    fun buildMergePlan_returnsNullOnCancel() = runBlocking {
        val conflictPayable = Payable(id = "p-1", title = "Item", amount = "1.00", billingDateMillis = 1000L)
        val plan = BackupRestoreManager.buildMergePlan(
            backupData = BackupData(payables = listOf(conflictPayable)),
            existingPayables = listOf(conflictPayable),
            existingCategories = emptyList(),
            existingPaymentMethods = emptyList(),
            resolveConflict = { _, _ -> ConflictResolution.Cancel }
        )
        assertNull(plan)
    }
}
