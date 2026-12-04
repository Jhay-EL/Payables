package com.app.payables.data

import android.content.Context
import androidx.room.withTransaction
import com.app.payables.util.AlarmScheduler
import com.app.payables.util.IconBackupHelper
import com.app.payables.util.SettingsManager
import com.app.payables.widget.WidgetUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class RestoreMode {
    MERGE,
    REPLACE_ALL
}

sealed class RestoreConflictItem {
    abstract val label: String

    data class PayableConflict(val incoming: Payable, val existing: Payable) : RestoreConflictItem() {
        override val label: String get() = "payable \"${incoming.title}\""
    }

    data class CategoryConflict(
        val incoming: Category,
        val existing: Category,
        val matchedByName: Boolean,
    ) : RestoreConflictItem() {
        override val label: String
            get() = if (matchedByName) {
                "category named \"${incoming.name}\""
            } else {
                "category \"${incoming.name}\""
            }
    }

    data class PaymentMethodConflict(
        val incoming: CustomPaymentMethod,
        val existing: CustomPaymentMethod,
    ) : RestoreConflictItem() {
        override val label: String
            get() = if (incoming.lastFourDigits.isNotBlank()) {
                "payment method \"${incoming.name}\" (•••• ${incoming.lastFourDigits})"
            } else {
                "payment method \"${incoming.name}\""
            }
    }
}

sealed class ConflictResolution {
    data class Overwrite(val applyToAll: Boolean = false) : ConflictResolution()
    data class Skip(val applyToAll: Boolean = false) : ConflictResolution()
    data object Cancel : ConflictResolution()
}

data class RestoreSummary(
    val payablesRestored: Int,
    val categoriesRestored: Int,
    val paymentMethodsRestored: Int,
    val skippedCount: Int,
    val iconsRestored: Int,
)

internal data class MergeRestorePlan(
    val payablesToInsert: List<Payable>,
    val payablesToUpdate: List<Payable>,
    val categoriesToInsert: List<Category>,
    val categoriesToUpdate: List<Category>,
    val paymentMethodsToInsert: List<CustomPaymentMethod>,
    val paymentMethodsToUpdate: List<CustomPaymentMethod>,
    val skippedCount: Int,
)

object BackupRestoreManager {

    suspend fun collectBackupData(
        context: Context,
        payableRepository: PayableRepository,
        categoryRepository: CategoryRepository,
        customPaymentMethodRepository: CustomPaymentMethodRepository,
    ): BackupData = withContext(Dispatchers.IO) {
        val payables = payableRepository.getAllPayablesList()
        val categories = categoryRepository.getNonDefaultCategoriesList()
        val customPaymentMethods = customPaymentMethodRepository.getAllCustomPaymentMethodsList()
        val iconFiles = IconBackupHelper.collectIconFiles(context)
        val importedIconsList = IconBackupHelper.getImportedIconsList(context)

        BackupData(
            payables = payables,
            categories = categories,
            customPaymentMethods = customPaymentMethods,
            iconFiles = iconFiles,
            importedIconsList = importedIconsList,
        )
    }

    suspend fun createBackupJson(
        context: Context,
        payableRepository: PayableRepository,
        categoryRepository: CategoryRepository,
        customPaymentMethodRepository: CustomPaymentMethodRepository,
    ): String {
        val backupData = collectBackupData(
            context = context,
            payableRepository = payableRepository,
            categoryRepository = categoryRepository,
            customPaymentMethodRepository = customPaymentMethodRepository,
        )
        return BackupData.toJson(backupData)
    }

    /**
     * Computes all conflicts between [backupData] and the existing database rows before
     * any writes occur, and prompts [resolveConflict] if needed.
     * Returns null if the user cancels the restore.
     */
    internal suspend fun buildMergePlan(
        backupData: BackupData,
        existingPayables: List<Payable>,
        existingCategories: List<Category>,
        existingPaymentMethods: List<CustomPaymentMethod>,
        resolveConflict: suspend (item: RestoreConflictItem, remainingConflicts: Int) -> ConflictResolution,
    ): MergeRestorePlan? {
        val payablesById = existingPayables.associateBy { (id) -> id }
        val categoriesById = existingCategories.associateBy { (id) -> id }
        val categoriesByName = existingCategories.associateBy { (_, name) -> name.trim().lowercase() }
        val paymentMethodsById = existingPaymentMethods.associateBy { (id) -> id }

        data class PendingItem<T>(val incoming: T, val conflict: RestoreConflictItem?)

        val payableItems = backupData.payables.map { incoming ->
            val existing = payablesById[incoming.id]
            PendingItem(incoming, existing?.let { RestoreConflictItem.PayableConflict(incoming, it) })
        }
        val categoryItems = backupData.categories.map { incoming ->
            val byId = categoriesById[incoming.id]
            val byName = if (byId == null) categoriesByName[incoming.name.trim().lowercase()] else null
            val conflict = when {
                byId != null -> RestoreConflictItem.CategoryConflict(incoming, byId, matchedByName = false)
                byName != null -> RestoreConflictItem.CategoryConflict(incoming, byName, matchedByName = true)
                else -> null
            }
            PendingItem(incoming, conflict)
        }
        val paymentMethodItems = backupData.customPaymentMethods.map { incoming ->
            val existing = paymentMethodsById[incoming.id]
            PendingItem(incoming, existing?.let { RestoreConflictItem.PaymentMethodConflict(incoming, it) })
        }

        val totalConflicts = payableItems.count { (_, conflict) -> conflict != null } +
            categoryItems.count { (_, conflict) -> conflict != null } +
            paymentMethodItems.count { (_, conflict) -> conflict != null }

        var remainingConflicts = totalConflicts
        var globalOverwrite: Boolean? = null
        var skippedCount = 0

        suspend fun shouldOverwrite(conflict: RestoreConflictItem): Boolean? {
            val preset = globalOverwrite
            if (preset != null) {
                remainingConflicts--
                return preset
            }
            return when (val resolution = resolveConflict(conflict, remainingConflicts)) {
                is ConflictResolution.Overwrite -> {
                    if (resolution.applyToAll) globalOverwrite = true
                    remainingConflicts--
                    true
                }
                is ConflictResolution.Skip -> {
                    if (resolution.applyToAll) globalOverwrite = false
                    remainingConflicts--
                    false
                }
                ConflictResolution.Cancel -> null
            }
        }

        val payablesToInsert = mutableListOf<Payable>()
        val payablesToUpdate = mutableListOf<Payable>()
        for ((incoming, conflict) in payableItems) {
            if (conflict == null) {
                payablesToInsert += incoming
            } else {
                val overwrite = shouldOverwrite(conflict) ?: return null
                if (overwrite) {
                    payablesToUpdate += incoming
                } else {
                    skippedCount++
                }
            }
        }

        val categoriesToInsert = mutableListOf<Category>()
        val categoriesToUpdate = mutableListOf<Category>()
        for ((incoming, itemConflict) in categoryItems) {
            val conflict = itemConflict as? RestoreConflictItem.CategoryConflict
            if (conflict == null) {
                categoriesToInsert += incoming
            } else {
                val overwrite = shouldOverwrite(conflict) ?: return null
                if (overwrite) {
                    // Preserve existing ID (if matched by name) and default status so default categories aren't demoted
                    categoriesToUpdate += incoming.copy(
                        id = conflict.existing.id,
                        isDefault = conflict.existing.isDefault,
                    )
                } else {
                    skippedCount++
                }
            }
        }

        val paymentMethodsToInsert = mutableListOf<CustomPaymentMethod>()
        val paymentMethodsToUpdate = mutableListOf<CustomPaymentMethod>()
        for ((incoming, conflict) in paymentMethodItems) {
            if (conflict == null) {
                paymentMethodsToInsert += incoming
            } else {
                val overwrite = shouldOverwrite(conflict) ?: return null
                if (overwrite) {
                    paymentMethodsToUpdate += incoming
                } else {
                    skippedCount++
                }
            }
        }

        return MergeRestorePlan(
            payablesToInsert = payablesToInsert,
            payablesToUpdate = payablesToUpdate,
            categoriesToInsert = categoriesToInsert,
            categoriesToUpdate = categoriesToUpdate,
            paymentMethodsToInsert = paymentMethodsToInsert,
            paymentMethodsToUpdate = paymentMethodsToUpdate,
            skippedCount = skippedCount,
        )
    }

    /**
     * Performs a complete, transactional restore of [backupData] without triggering per-item
     * `"On every change"` cloud backup loops. Reschedules alarms and refreshes widgets once at the end.
     * Returns null if the user canceled during conflict resolution.
     */
    suspend fun restoreBackup(
        context: Context,
        database: AppDatabase,
        payableRepository: PayableRepository,
        backupData: BackupData,
        mode: RestoreMode = RestoreMode.MERGE,
        resolveConflict: suspend (item: RestoreConflictItem, remainingConflicts: Int) -> ConflictResolution,
    ): RestoreSummary? {
        val payableDao = database.payableDao()
        val categoryDao = database.categoryDao()
        val customPaymentMethodDao = database.customPaymentMethodDao()

        val existingPayables = withContext(Dispatchers.IO) { payableDao.getAllPayablesList() }
        val existingCategories = withContext(Dispatchers.IO) { categoryDao.getAllCategoriesList() }
        val existingPaymentMethods = withContext(Dispatchers.IO) { customPaymentMethodDao.getAllCustomPaymentMethodsList() }

        val (
            payablesToInsert,
            payablesToUpdate,
            categoriesToInsert,
            categoriesToUpdate,
            paymentMethodsToInsert,
            paymentMethodsToUpdate,
            skippedCount,
        ) = when (mode) {
            RestoreMode.REPLACE_ALL -> {
                val defaultById = existingCategories.asSequence().filter(Category::isDefault).associateBy { (id) -> id }
                val defaultByName = existingCategories.asSequence().filter(Category::isDefault).associateBy { (_, name) -> name.trim().lowercase() }
                val catsToInsert = mutableListOf<Category>()
                val catsToUpdate = mutableListOf<Category>()
                for (cat in backupData.categories) {
                    val matchedDefault = defaultById[cat.id] ?: defaultByName[cat.name.trim().lowercase()]
                    if (matchedDefault != null) {
                        catsToUpdate += cat.copy(id = matchedDefault.id, isDefault = true)
                    } else {
                        catsToInsert += cat
                    }
                }
                MergeRestorePlan(
                    payablesToInsert = backupData.payables,
                    payablesToUpdate = emptyList(),
                    categoriesToInsert = catsToInsert,
                    categoriesToUpdate = catsToUpdate,
                    paymentMethodsToInsert = backupData.customPaymentMethods,
                    paymentMethodsToUpdate = emptyList(),
                    skippedCount = 0,
                )
            }
            RestoreMode.MERGE -> {
                buildMergePlan(
                    backupData = backupData,
                    existingPayables = existingPayables,
                    existingCategories = existingCategories,
                    existingPaymentMethods = existingPaymentMethods,
                    resolveConflict = resolveConflict,
                ) ?: return null
            }
        }

        // Write icon files first so resolveRestoredIconUri sees the restored files on disk
        withContext(Dispatchers.IO) {
            IconBackupHelper.restoreIconFiles(
                context = context,
                iconFiles = backupData.iconFiles,
                importedIconsList = backupData.importedIconsList,
                clearExisting = (mode == RestoreMode.REPLACE_ALL),
            )
        }

        val logosDir = IconBackupHelper.getBrandLogosDir(context)
        fun Payable.withNormalizedIcon(): Payable {
            val resolved = IconBackupHelper.resolveRestoredIconUri(customIconUri, logosDir)
            return if (resolved != customIconUri) copy(customIconUri = resolved) else this
        }
        fun CustomPaymentMethod.withNormalizedIcon(): CustomPaymentMethod {
            val resolved = IconBackupHelper.resolveRestoredIconUri(customIconUri, logosDir)
            return if (resolved != customIconUri) copy(customIconUri = resolved) else this
        }

        val normalizedPayablesInsert = payablesToInsert.map { it.withNormalizedIcon() }
        val normalizedPayablesUpdate = payablesToUpdate.map { it.withNormalizedIcon() }
        val normalizedMethodsInsert = paymentMethodsToInsert.map { it.withNormalizedIcon() }
        val normalizedMethodsUpdate = paymentMethodsToUpdate.map { it.withNormalizedIcon() }

        withContext(Dispatchers.IO) {
            database.withTransaction {
                if (mode == RestoreMode.REPLACE_ALL) {
                    payableDao.deleteAllPayables()
                    categoryDao.deleteAllNonDefaultCategories()
                    customPaymentMethodDao.deleteAllCustomPaymentMethods()
                }

                if (normalizedPayablesInsert.isNotEmpty()) {
                    payableDao.insertPayables(normalizedPayablesInsert)
                }
                normalizedPayablesUpdate.forEach { payableDao.updatePayable(it) }

                if (categoriesToInsert.isNotEmpty()) {
                    categoryDao.insertCategories(categoriesToInsert)
                }
                categoriesToUpdate.forEach { categoryDao.updateCategory(it) }

                if (normalizedMethodsInsert.isNotEmpty()) {
                    customPaymentMethodDao.insertCustomPaymentMethods(normalizedMethodsInsert)
                }
                normalizedMethodsUpdate.forEach { customPaymentMethodDao.updateCustomPaymentMethod(it) }

                // Refresh stored active category counts to stay consistent with restored payables
                val allPayables = payableDao.getAllPayablesList()
                val countsByCategory = allPayables
                    .asSequence()
                    .filter { !it.isPaused && !it.isFinished }
                    .groupingBy(Payable::category)
                    .eachCount()
                categoryDao.getAllCategoriesList().forEach { cat ->
                    val actualCount = (countsByCategory[cat.name] ?: 0).toString()
                    if (cat.count != actualCount) {
                        categoryDao.updateCategoryCount(cat.id, actualCount)
                    }
                }
            }

            // Clean up old alarm/notification state and reschedule once
            val alarmScheduler = AlarmScheduler(context)
            val settingsManager = SettingsManager(context)
            if (mode == RestoreMode.REPLACE_ALL) {
                existingPayables.forEach { (id) -> alarmScheduler.cancelAlarm(id) }
                settingsManager.clearAllNotifiedStates()
            } else {
                normalizedPayablesUpdate.forEach { (id) ->
                    alarmScheduler.cancelAlarm(id)
                    settingsManager.clearNotifiedState(id)
                }
            }
            payableRepository.rescheduleAllAlarms()
            WidgetUtils.notifyAllWidgetsUpdated(context)
        }

        return RestoreSummary(
            payablesRestored = normalizedPayablesInsert.size + normalizedPayablesUpdate.size,
            categoriesRestored = categoriesToInsert.size + categoriesToUpdate.size,
            paymentMethodsRestored = normalizedMethodsInsert.size + normalizedMethodsUpdate.size,
            skippedCount = skippedCount,
            iconsRestored = backupData.iconFiles.size,
        )
    }
}
