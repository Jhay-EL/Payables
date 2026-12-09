package com.app.payables

import androidx.compose.ui.graphics.Color
import com.app.payables.data.Category
import com.app.payables.data.CategoryDao
import com.app.payables.data.CategoryRepository
import com.app.payables.data.CustomPaymentMethod
import com.app.payables.data.CustomPaymentMethodDao
import com.app.payables.data.CustomPaymentMethodRepository
import com.app.payables.data.Payable
import com.app.payables.data.PayableDao
import com.app.payables.data.PayableRepository
import com.app.payables.data.PriceHistoryEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PayableRepositoryIntegrityTest {

    @Test
    fun customPaymentMethod_renameAndDelete_cascadeToPayables() = runBlocking {
        val payableDao = FakePayableDao()
        val methodDao = FakeCustomPaymentMethodDao()
        val methodRepo = CustomPaymentMethodRepository(methodDao, context = null, payableDao = payableDao)

        val card = CustomPaymentMethod(
            id = "pm-1",
            name = "MPS",
            lastFourDigits = "5886",
            iconName = "CreditCard",
        )
        methodRepo.insertCustomPaymentMethod(card)
        payableDao.insertPayable(samplePayable(id = "p1", paymentMethod = "MPS"))
        payableDao.insertPayable(samplePayable(id = "p2", paymentMethod = "PayPal"))

        methodRepo.updateCustomPaymentMethod(card.copy(name = "MPS Gold"))
        assertEquals("MPS Gold", payableDao.getPayableById("p1")?.paymentMethod)
        assertEquals("PayPal", payableDao.getPayableById("p2")?.paymentMethod)

        methodRepo.deleteCustomPaymentMethod(card.copy(name = "MPS Gold"))
        assertEquals("Not set", payableDao.getPayableById("p1")?.paymentMethod)
        assertEquals("PayPal", payableDao.getPayableById("p2")?.paymentMethod)
    }

    @Test
    fun categoryDeletion_resetsPayablesAndActiveCountsSyncAcrossLifecycle() = runBlocking {
        val payableDao = FakePayableDao()
        val categoryDao = FakeCategoryDao()
        val categoryRepo = CategoryRepository(categoryDao, context = null, payableDao = payableDao)
        val payableRepo = PayableRepository(payableDao, context = null)

        val work = Category("c-work", "Work", Color.Blue.value.toLong(), "Work", count = "0", isDefault = true, sortOrder = 0)
        val gym = Category("c-gym", "Gym", Color.Green.value.toLong(), "FitnessCenter", count = "0", isDefault = false, sortOrder = 1)
        categoryDao.insertCategories(listOf(work, gym))

        // Insert active payable with default fields uses "Not set"
        val defaultInserted = payableRepo.insertPayable(
            id = "p-default",
            title = "Basic",
            amount = "5.00",
        )
        assertEquals("Not set", defaultInserted.category)
        assertEquals("Not set", defaultInserted.paymentMethod)

        // Active payable updates count; pausing/unpausing updates active-only count
        payableRepo.insertPayable(samplePayable(id = "p-gym-1", category = "Gym"), categoryRepo)
        payableRepo.insertPayable(samplePayable(id = "p-work-1", category = "Work"), categoryRepo)
        assertEquals("1", categoryDao.getCategoryById("c-gym")?.count)
        assertEquals("1", categoryDao.getCategoryById("c-work")?.count)

        payableRepo.pausePayable("p-gym-1", categoryRepo)
        assertEquals("0", categoryDao.getCategoryById("c-gym")?.count)

        payableRepo.unpausePayable("p-gym-1", categoryRepo)
        assertEquals("1", categoryDao.getCategoryById("c-gym")?.count)

        payableRepo.finishPayable("p-gym-1", categoryRepo)
        assertEquals("0", categoryDao.getCategoryById("c-gym")?.count)

        // Deleting custom category resets orphaned payables to "Not set" while keeping default category intact
        categoryRepo.deleteCategory("c-gym")
        assertEquals("Not set", payableDao.getPayableById("p-gym-1")?.category)
        assertEquals("Work", payableDao.getPayableById("p-work-1")?.category)

        // Bulk delete active payables zeroes active count
        payableRepo.deleteActivePayables(categoryRepo)
        assertEquals("0", categoryDao.getCategoryById("c-work")?.count)
    }

    @Test
    fun unpauseAndUnfinish_reconcilePriceHistoryAgainstNewStartDate() = runBlocking {
        val payableDao = FakePayableDao()
        val payableRepo = PayableRepository(payableDao, context = null)

        val oldStart = LocalDate.now().minusMonths(6)
        val midChange = LocalDate.now().minusMonths(2)
        val pastOnlyHistory = listOf(
            PriceHistoryEntry(oldStart.toEpochDay() * Payable.MILLIS_PER_DAY, "9.99", "EUR"),
            PriceHistoryEntry(midChange.toEpochDay() * Payable.MILLIS_PER_DAY, "11.99", "EUR"),
        )
        payableDao.insertPayable(
            samplePayable(id = "p-paused", isPaused = true, priceHistory = pastOnlyHistory)
                .copy(billingDateMillis = oldStart.toEpochDay() * Payable.MILLIS_PER_DAY),
        )

        val unpaused = payableRepo.unpausePayable("p-paused")!!
        assertEquals(LocalDate.now().toEpochDay() * Payable.MILLIS_PER_DAY, unpaused.billingDateMillis)
        assertTrue(unpaused.priceHistory.isEmpty())

        val futureEffective = LocalDate.now().plusMonths(1)
        val withFutureHistory = listOf(
            PriceHistoryEntry(oldStart.toEpochDay() * Payable.MILLIS_PER_DAY, "9.99", "EUR"),
            PriceHistoryEntry(futureEffective.toEpochDay() * Payable.MILLIS_PER_DAY, "12.99", "EUR"),
        )
        payableDao.insertPayable(
            samplePayable(id = "p-finished", isFinished = true, priceHistory = withFutureHistory)
                .copy(amount = "12.99", billingDateMillis = oldStart.toEpochDay() * Payable.MILLIS_PER_DAY),
        )

        val unfinished = payableRepo.unfinishPayable("p-finished")!!
        val todayMillis = LocalDate.now().toEpochDay() * Payable.MILLIS_PER_DAY
        assertEquals(todayMillis, unfinished.billingDateMillis)
        assertEquals(2, unfinished.priceHistory.size)
        assertEquals(todayMillis, unfinished.priceHistory[0].effectiveDateMillis)
        assertEquals("9.99", unfinished.priceHistory[0].amount)
        assertEquals(futureEffective.toEpochDay() * Payable.MILLIS_PER_DAY, unfinished.priceHistory[1].effectiveDateMillis)
        assertEquals("12.99", unfinished.priceHistory[1].amount)
    }

    @Test
    fun markAsPaid_persistsPaidThroughMillis_andFinishesOneTimeWithCategoryCountSync() = runBlocking {
        val payableDao = FakePayableDao()
        val categoryDao = FakeCategoryDao()
        val categoryRepo = CategoryRepository(categoryDao, context = null, payableDao = payableDao)
        val payableRepo = PayableRepository(payableDao, context = null)

        val cat = Category("c-soft", "Software", Color.Blue.value.toLong(), "Work", count = "0", isDefault = true, sortOrder = 0)
        categoryDao.insertCategory(cat)

        val today = LocalDate.of(2026, 12, 9)
        val recurring = Payable.create(
            id = "p-discord",
            title = "Discord",
            amount = "3.79",
            isRecurring = true,
            billingDate = LocalDate.of(2026, 7, 10),
            billingCycle = "Monthly",
            category = "Software",
        )
        val oneTime = Payable.create(
            id = "p-once",
            title = "License",
            amount = "49.00",
            isRecurring = false,
            billingDate = LocalDate.of(2026, 12, 10),
            category = "Software",
        )
        payableRepo.insertPayable(recurring, categoryRepo)
        payableRepo.insertPayable(oneTime, categoryRepo)
        assertEquals("2", categoryDao.getCategoryById("c-soft")?.count)

        val paidRecurring = payableRepo.markAsPaid("p-discord", categoryRepo, today = today)!!
        assertEquals(LocalDate.of(2026, 12, 10).toEpochDay() * Payable.MILLIS_PER_DAY, paidRecurring.paidThroughMillis)
        assertEquals(false, paidRecurring.isFinished)
        assertEquals("2", categoryDao.getCategoryById("c-soft")?.count)

        val paidOneTime = payableRepo.markAsPaid("p-once", categoryRepo, today = today)!!
        assertTrue(paidOneTime.isFinished)
        assertEquals("1", categoryDao.getCategoryById("c-soft")?.count)

        val unpaidRecurring = payableRepo.markAsUnpaid("p-discord", categoryRepo, today = today)!!
        assertEquals(null, unpaidRecurring.paidThroughMillis)

        val unpaidOneTime = payableRepo.markAsUnpaid("p-once", categoryRepo, today = today)!!
        assertEquals(false, unpaidOneTime.isFinished)
        assertEquals("2", categoryDao.getCategoryById("c-soft")?.count)
    }

    private fun samplePayable(
        id: String,
        category: String = "Not set",
        paymentMethod: String = "Not set",
        isPaused: Boolean = false,
        isFinished: Boolean = false,
        priceHistory: List<PriceHistoryEntry> = emptyList(),
    ) = Payable.create(
        id = id,
        title = "Test $id",
        amount = "11.99",
        billingDate = LocalDate.now(),
        category = category,
        paymentMethod = paymentMethod,
        isPaused = isPaused,
        isFinished = isFinished,
        priceHistory = priceHistory,
    )

    private class FakePayableDao : PayableDao {
        private val items = MutableStateFlow<Map<String, Payable>>(emptyMap())

        override fun getAllPayables(): Flow<List<Payable>> = items.map { it.values.sortedBy(Payable::billingDateMillis) }
        override suspend fun getAllPayablesList(): List<Payable> = items.value.values.sortedBy(Payable::billingDateMillis)
        override suspend fun getPayableById(id: String): Payable? = items.value[id]
        override fun getPayablesByCategory(category: String): Flow<List<Payable>> =
            items.map { map -> map.values.filter { it.category == category } }
        override fun getPayablesByRecurringStatus(isRecurring: Boolean): Flow<List<Payable>> =
            items.map { map -> map.values.filter { it.isRecurring == isRecurring } }
        override fun getPayablesByCycle(cycle: String): Flow<List<Payable>> =
            items.map { map -> map.values.filter { it.billingCycle == cycle } }
        override fun getPayablesByCurrency(currency: String): Flow<List<Payable>> =
            items.map { map -> map.values.filter { it.currency == currency } }
        override suspend fun insertPayable(payable: Payable) {
            items.value = items.value + (payable.id to payable)
        }
        override suspend fun insertPayables(payables: List<Payable>) {
            items.value = items.value + payables.associateBy(Payable::id)
        }
        override suspend fun updatePayable(payable: Payable) {
            items.value = items.value + (payable.id to payable)
        }
        override suspend fun deletePayable(payable: Payable) {
            items.value = items.value - payable.id
        }
        override suspend fun deletePayableById(id: String) {
            items.value = items.value - id
        }
        override suspend fun deleteAllPayables() {
            items.value = emptyMap()
        }
        override suspend fun deleteActivePayables() {
            items.value = items.value.filterValues { it.isPaused || it.isFinished }
        }
        override suspend fun deleteFinishedPayables() {
            items.value = items.value.filterValues { !it.isFinished }
        }
        override suspend fun deletePausedPayables() {
            items.value = items.value.filterValues { !it.isPaused }
        }
        override suspend fun resetAllPaymentMethods() {
            items.value = items.value.mapValues { (_, p) -> p.copy(paymentMethod = "Not set") }
        }
        override suspend fun renameCategory(oldName: String, newName: String) {
            items.value = items.value.mapValues { (_, p) -> if (p.category == oldName) p.copy(category = newName) else p }
        }
        override suspend fun resetCategoryToDefault(categoryName: String) {
            items.value = items.value.mapValues { (_, p) -> if (p.category == categoryName) p.copy(category = "Not set") else p }
        }
        override suspend fun renamePaymentMethod(oldName: String, newName: String) {
            items.value = items.value.mapValues { (_, p) -> if (p.paymentMethod == oldName) p.copy(paymentMethod = newName) else p }
        }
        override suspend fun resetPaymentMethodToDefault(name: String) {
            items.value = items.value.mapValues { (_, p) -> if (p.paymentMethod == name) p.copy(paymentMethod = "Not set") else p }
        }
        override suspend fun getPayablesCount(): Int = items.value.size
        override suspend fun getRecurringPayablesCount(): Int = items.value.values.count(Payable::isRecurring)
        override suspend fun getPayablesCountByCategory(category: String): Int =
            items.value.values.count { (it.category == category) && !it.isPaused && !it.isFinished }
        override suspend fun getAllUsedCurrencies(): List<String> = items.value.values.map(Payable::currency).distinct().sorted()
        override suspend fun getAllUsedCategories(): List<String> =
            items.value.values.map(Payable::category).filter { it != "Not set" }.distinct().sorted()
        override fun searchPayables(query: String): Flow<List<Payable>> = getAllPayables()
        override suspend fun getActivePayablesList(): List<Payable> =
            items.value.values.filter { !it.isPaused && !it.isFinished }
        override fun getActivePayables(): Flow<List<Payable>> =
            items.map { map -> map.values.filter { !it.isPaused && !it.isFinished } }
    }

    private class FakeCategoryDao : CategoryDao {
        private val items = MutableStateFlow<Map<String, Category>>(emptyMap())

        override fun getAllCategories(): Flow<List<Category>> = items.map { it.values.sortedBy(Category::sortOrder) }
        override suspend fun getAllCategoriesList(): List<Category> = items.value.values.sortedBy(Category::sortOrder)
        override suspend fun getNonDefaultCategoriesList(): List<Category> =
            items.value.values.filter { !it.isDefault }.sortedBy(Category::sortOrder)
        override suspend fun getMaxSortOrder(): Int = items.value.values.maxOfOrNull(Category::sortOrder) ?: -1
        override suspend fun updateCategorySortOrder(id: String, sortOrder: Int) {
            items.value[id]?.let { items.value = items.value + (id to it.copy(sortOrder = sortOrder)) }
        }
        override suspend fun getCategoryById(id: String): Category? = items.value[id]
        override suspend fun insertCategory(category: Category) {
            items.value = items.value + (category.id to category)
        }
        override suspend fun insertCategories(categories: List<Category>) {
            items.value = items.value + categories.associateBy(Category::id)
        }
        override suspend fun updateCategory(category: Category) {
            items.value = items.value + (category.id to category)
        }
        override suspend fun deleteCategory(category: Category) {
            items.value = items.value - category.id
        }
        override suspend fun deleteCategoryById(id: String) {
            items.value = items.value - id
        }
        override suspend fun getDefaultCategoriesCount(): Int = items.value.values.count(Category::isDefault)
        override suspend fun deleteAllNonDefaultCategories() {
            items.value = items.value.filterValues(Category::isDefault)
        }
        override suspend fun updateCategoryCount(id: String, count: String) {
            items.value[id]?.let { items.value = items.value + (id to it.copy(count = count)) }
        }
        override suspend fun updateCategoryCountByName(name: String, count: String) {
            items.value = items.value.mapValues { (_, c) -> if (c.name == name) c.copy(count = count) else c }
        }
    }

    private class FakeCustomPaymentMethodDao : CustomPaymentMethodDao {
        private val items = MutableStateFlow<Map<String, CustomPaymentMethod>>(emptyMap())

        override fun getAllCustomPaymentMethods(): Flow<List<CustomPaymentMethod>> = items.map { it.values.sortedBy(CustomPaymentMethod::name) }
        override suspend fun getAllCustomPaymentMethodsList(): List<CustomPaymentMethod> = items.value.values.sortedBy(CustomPaymentMethod::name)
        override suspend fun getCustomPaymentMethodById(id: String): CustomPaymentMethod? = items.value[id]
        override suspend fun insertCustomPaymentMethod(customPaymentMethod: CustomPaymentMethod) {
            items.value = items.value + (customPaymentMethod.id to customPaymentMethod)
        }
        override suspend fun insertCustomPaymentMethods(customPaymentMethods: List<CustomPaymentMethod>) {
            items.value = items.value + customPaymentMethods.associateBy(CustomPaymentMethod::id)
        }
        override suspend fun updateCustomPaymentMethod(customPaymentMethod: CustomPaymentMethod) {
            items.value = items.value + (customPaymentMethod.id to customPaymentMethod)
        }
        override suspend fun deleteCustomPaymentMethod(customPaymentMethod: CustomPaymentMethod) {
            items.value = items.value - customPaymentMethod.id
        }
        override suspend fun deleteCustomPaymentMethodById(id: String) {
            items.value = items.value - id
        }
        override suspend fun deleteAllCustomPaymentMethods() {
            items.value = emptyMap()
        }
        override suspend fun getCustomPaymentMethodsCount(): Int = items.value.size
    }
}
