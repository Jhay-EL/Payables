package com.app.payables

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.app.payables.data.AppDatabase
import com.app.payables.data.CategoryRepository
import com.app.payables.data.Migration11To12
import com.app.payables.theme.AppTheme
import com.app.payables.theme.moveItem
import com.app.payables.theme.rememberLazyListReorderState
import com.app.payables.ui.CategoryData
import com.app.payables.ui.categoriesSection
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CategoryDaoReorderTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun migration11To12_seedsSortOrderAndPersistsReordering() = runBlocking {
        val dbName = "test_category_migration_v11_v12.db"
        context.deleteDatabase(dbName)

        // Create a real v11 schema SQLite database (no sortOrder column)
        val helper = object : SQLiteOpenHelper(context, dbName, null, 11) {
            override fun onCreate(db: SQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE categories (
                        id TEXT NOT NULL PRIMARY KEY,
                        name TEXT NOT NULL,
                        colorValue INTEGER NOT NULL,
                        iconName TEXT NOT NULL,
                        count TEXT NOT NULL,
                        isDefault INTEGER NOT NULL
                    )
                """.trimIndent())
                db.execSQL("""
                    CREATE TABLE payables (
                        id TEXT NOT NULL PRIMARY KEY,
                        title TEXT NOT NULL,
                        amount TEXT NOT NULL,
                        description TEXT NOT NULL,
                        isRecurring INTEGER NOT NULL,
                        billingDateMillis INTEGER NOT NULL,
                        endDateMillis INTEGER,
                        billingCycle TEXT NOT NULL,
                        currency TEXT NOT NULL,
                        category TEXT NOT NULL,
                        paymentMethod TEXT NOT NULL,
                        website TEXT NOT NULL,
                        notes TEXT NOT NULL,
                        iconName TEXT NOT NULL,
                        customIconUri TEXT,
                        colorValue INTEGER NOT NULL,
                        iconColorValue INTEGER NOT NULL,
                        isPaused INTEGER NOT NULL,
                        pausedAtMillis INTEGER,
                        isFinished INTEGER NOT NULL,
                        finishedAtMillis INTEGER,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL,
                        savedMainCurrency TEXT,
                        savedExchangeRate REAL,
                        savedConvertedPrice REAL,
                        brandColors TEXT
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_payables_currency_isRecurring_billingCycle ON payables(currency, isRecurring, billingCycle)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_payables_category ON payables(category)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_payables_isPaused_isFinished ON payables(isPaused, isFinished)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_payables_billingDateMillis ON payables(billingDateMillis)")
                db.execSQL("CREATE TABLE custom_payment_methods (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, lastFourDigits TEXT NOT NULL, iconName TEXT NOT NULL, customIconUri TEXT, colorValue INTEGER NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE exchange_rates (currencyCode TEXT NOT NULL PRIMARY KEY, rate REAL NOT NULL, baseCurrency TEXT NOT NULL, lastUpdatedAt INTEGER NOT NULL)")

                db.execSQL("INSERT INTO categories VALUES ('default_b', 'Food & Drink', 0, 'Restaurant', '0', 1)")
                db.execSQL("INSERT INTO categories VALUES ('default_a', 'Entertainment', 0, 'PlayArrow', '0', 1)")
                db.execSQL("INSERT INTO categories VALUES ('custom_1', 'Zebra Bills', 0, 'Category', '0', 0)")
            }

            override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        helper.writableDatabase.close()
        helper.close()

        val db = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(Migration11To12())
            .build()

        try {
            val dao = db.categoryDao()
            val repo = CategoryRepository(dao)

            val initial = dao.getAllCategoriesList()
            assertEquals(listOf("default_a", "default_b", "custom_1"), initial.map { it.id })
            assertEquals(listOf(0, 1, 2), initial.map { it.sortOrder })

            // Reorder via repository and verify persistence
            repo.reorderCategories(listOf("custom_1", "default_b", "default_a"))
            val reordered = dao.getAllCategoriesList()
            assertEquals(listOf("custom_1", "default_b", "default_a"), reordered.map { it.id })
            assertEquals(listOf(0, 1, 2), reordered.map { it.sortOrder })

            // New category is appended to the bottom
            val added = CategoryData(
                id = "custom_2",
                name = "Alpha New",
                count = "0",
                color = Color.Blue,
                icon = Icons.Filled.Category,
            )
            repo.insertCategory(added)
            val afterInsert = dao.getAllCategoriesList()
            assertEquals(listOf("custom_1", "default_b", "default_a", "custom_2"), afterInsert.map { it.id })
            assertEquals(3, afterInsert.last().sortOrder)

            // Updating an existing category retains its custom sortOrder
            repo.updateCategory(added.copy(name = "Alpha Renamed"))
            val afterUpdate = dao.getAllCategoriesList()
            assertEquals("custom_2", afterUpdate.last().id)
            assertEquals("Alpha Renamed", afterUpdate.last().name)
            assertEquals(3, afterUpdate.last().sortOrder)
        } finally {
            db.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun editMode_holdAndDragAndButtonsAndAccessibilityReorderWork() {
        var committedOrder: List<String> = emptyList()
        var editedName = ""
        var deletedName = ""
        var itemListRef: List<CategoryData> = emptyList()
        var listStateRef: LazyListState? = null
        val categoryIds = setOf("c1", "c2", "c3")

        composeRule.setContent {
            val categories = remember {
                mutableStateListOf(
                    CategoryData("Entertainment", "1", Color(0xFFFF6859), Icons.Filled.Movie, id = "c1"),
                    CategoryData("Shopping", "2", Color(0xFFFFCF44), Icons.Filled.ShoppingCart, id = "c2"),
                    CategoryData("Bills", "3", Color(0xFF3B82F6), Icons.Filled.Category, id = "c3"),
                )
            }
            itemListRef = categories
            var commitCount by remember { mutableIntStateOf(0) }
            val listState = rememberLazyListState()
            listStateRef = listState
            val reorderState = rememberLazyListReorderState(
                listState = listState,
                isReorderableKey = { key -> key in categoryIds },
                sectionHeaderKey = "categories_header",
                onMoveKeys = { fromKey, toKey ->
                    val fromIdx = categories.indexOfFirst { it.id == fromKey }
                    val toIdx = categories.indexOfFirst { it.id == toKey }
                    categories.moveItem(fromIdx, toIdx)
                },
                onCommit = {
                    commitCount++
                    committedOrder = categories.map { it.id }
                },
            )

            AppTheme(darkTheme = false, useDynamicColor = false) {
                LazyColumn(state = listState) {
                    categoriesSection(
                        categories = categories,
                        isEditing = true,
                        categoriesBeingDeleted = emptyList(),
                        reorderState = reorderState,
                        onEdit = { idx -> editedName = categories[idx].name },
                        onDelete = { idx -> deletedName = categories[idx].name },
                        onMoveAccessibility = { fromIdx, toIdx ->
                            if (categories.moveItem(fromIdx, toIdx)) {
                                committedOrder = categories.map { it.id }
                            }
                        },
                    )
                }
            }
        }

        // Verify Edit and Delete buttons still respond to taps inside edit mode
        composeRule.onNodeWithContentDescription("Edit Shopping").performClick()
        assertEquals("Shopping", editedName)
        composeRule.onNodeWithContentDescription("Delete Bills").performClick()
        assertEquals("Bills", deletedName)

        // All category rows in edit mode must have identical height so bottom-slot swaps never twitch layout
        val measuredHeights = listStateRef!!.layoutInfo.visibleItemsInfo
            .filter { it.key in categoryIds }
            .map { it.size }
        assertEquals("Expected all edit-mode category cards to share identical height, got $measuredHeights", 1, measuredHeights.distinct().size)

        // Hold and drag first item downward across c2 and c3
        composeRule.onNodeWithText("Entertainment").assertIsDisplayed()
        val c1Bounds = composeRule.onNodeWithText("Entertainment").fetchSemanticsNode().boundsInRoot
        val c3Bounds = composeRule.onNodeWithText("Bills").fetchSemanticsNode().boundsInRoot
        val dragDistanceY = (c3Bounds.center.y - c1Bounds.center.y) + 20f

        composeRule.onRoot().performTouchInput {
            down(c1Bounds.center)
        }
        composeRule.mainClock.advanceTimeBy(800L)
        composeRule.waitForIdle()
        composeRule.onRoot().performTouchInput {
            moveBy(androidx.compose.ui.geometry.Offset(0f, dragDistanceY / 2f))
        }
        composeRule.waitForIdle()
        // Verify visual bounds track finger monotonically without 1-frame full-card teleport
        val midBounds = composeRule.onNodeWithText("Entertainment").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Expected dragged card center (${midBounds.center.y}) to track finger (~${c1Bounds.center.y + dragDistanceY / 2f})",
            kotlin.math.abs(midBounds.center.y - (c1Bounds.center.y + dragDistanceY / 2f)) < 45f,
        )
        composeRule.onRoot().performTouchInput {
            moveBy(androidx.compose.ui.geometry.Offset(0f, dragDistanceY / 2f))
        }
        composeRule.waitForIdle()
        composeRule.onRoot().performTouchInput {
            up()
        }
        composeRule.waitForIdle()

        assertTrue("Expected c1 to move down after hold-and-drag, got $committedOrder", committedOrder.indexOf("c1") > 0)

        // TalkBack "Move up" custom action must dynamically appear on c1 after dragging away from index 0
        val draggedActions = composeRule.onNodeWithText("Entertainment")
            .fetchSemanticsNode()
            .config[SemanticsActions.CustomActions]
        assertTrue("Expected Move up action after reordering c1 off index 0", draggedActions.any { it.label == "Move up" })

        // Verify TalkBack custom accessibility action can reorder cleanly
        val firstName = itemListRef.first().name
        val customActions = composeRule.onNodeWithText(firstName)
            .fetchSemanticsNode()
            .config[SemanticsActions.CustomActions]
        composeRule.runOnUiThread {
            assertTrue(customActions.first { it.label == "Move down" }.action())
        }
        composeRule.waitForIdle()
        assertEquals(itemListRef.map { it.id }, committedOrder)
    }
}
