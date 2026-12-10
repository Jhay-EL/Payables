package com.app.payables.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.vector.ImageVector
import com.app.payables.util.storedColorToComposeColor
import kotlinx.serialization.Serializable

@Serializable
@Entity(tableName = "categories")
data class Category(
    @PrimaryKey
    val id: String,
    val name: String,
    val colorValue: Long, // Store as Long to persist Color
    val iconName: String, // Store icon name as string
    val count: String = "0",
    val isDefault: Boolean = false,
    val sortOrder: Int = 0,
) {
    // Convert to UI CategoryData
    fun toCategoryData(): com.app.payables.ui.CategoryData {
        return com.app.payables.ui.CategoryData(
            id = id,
            name = name,
            count = count,
            color = storedColorToComposeColor(colorValue),
            icon = getIconFromName(iconName),
        )
    }
    
    companion object {
        /**
         * Canonical ordered list of default category icons paired with their persisted database `iconName` keys.
         */
        @Suppress("SpellCheckingInspection")
        private val DefaultIconEntries: List<Pair<String, ImageVector>> = listOf(
            "Category" to Icons.Filled.Category,
            "PlayArrow" to Icons.Filled.PlayArrow,
            "Cloud" to Icons.Filled.Cloud,
            "Home" to Icons.Filled.Home,
            "Phone" to Icons.Filled.Phone,
            "AccountBalance" to Icons.Filled.AccountBalance,
            "ShoppingCart" to Icons.Filled.ShoppingCart,
            "Security" to Icons.Filled.Security,
            "FitnessCenter" to Icons.Filled.FitnessCenter,
            "Fast food" to Icons.Filled.Fastfood,
            "DirectionsCar" to Icons.Filled.DirectionsCar,
            "Pets" to Icons.Filled.Pets,
            "School" to Icons.Filled.School,
            "SportsEsports" to Icons.Filled.SportsEsports,
            "Work" to Icons.Filled.Work,
            "Wifi" to Icons.Filled.Wifi,
            "MusicNote" to Icons.Filled.MusicNote,
            "Book" to Icons.Filled.Book,
            "Flight" to Icons.Filled.Flight,
            "Restaurant" to Icons.Filled.Restaurant,
            // Utilities & Bills
            "Bolt" to Icons.Filled.Bolt,
            "WaterDrop" to Icons.Filled.WaterDrop,
            "Lightbulb" to Icons.Filled.Lightbulb,
            "ReceiptLong" to Icons.AutoMirrored.Filled.ReceiptLong,
            "Handyman" to Icons.Filled.Handyman,
            // Finance & Payments
            "CreditCard" to Icons.Filled.CreditCard,
            "Payments" to Icons.Filled.Payments,
            "Savings" to Icons.Filled.Savings,
            "AccountBalanceWallet" to Icons.Filled.AccountBalanceWallet,
            "TrendingUp" to Icons.AutoMirrored.Filled.TrendingUp,
            // Media & Subscriptions
            "Subscriptions" to Icons.Filled.Subscriptions,
            "Movie" to Icons.Filled.Movie,
            "Tv" to Icons.Filled.Tv,
            "Headphones" to Icons.Filled.Headphones,
            "Newspaper" to Icons.Filled.Newspaper,
            // Tech & Digital
            "Computer" to Icons.Filled.Computer,
            "Smartphone" to Icons.Filled.Smartphone,
            "SmartToy" to Icons.Filled.SmartToy,
            "Code" to Icons.Filled.Code,
            "Storage" to Icons.Filled.Storage,
            // Health, Wellness & Privacy
            "MedicalServices" to Icons.Filled.MedicalServices,
            "Medication" to Icons.Filled.Medication,
            "Spa" to Icons.Filled.Spa,
            "Eco" to Icons.Filled.Eco,
            "Lock" to Icons.Filled.Lock,
            // Shopping, Food & Transit
            "ShoppingBag" to Icons.Filled.ShoppingBag,
            "LocalCafe" to Icons.Filled.LocalCafe,
            "LocalGasStation" to Icons.Filled.LocalGasStation,
            "DirectionsBus" to Icons.Filled.DirectionsBus,
            "Hotel" to Icons.Filled.Hotel,
            // Lifestyle, Family & Creative
            "CardGiftcard" to Icons.Filled.CardGiftcard,
            "VolunteerActivism" to Icons.Filled.VolunteerActivism,
            "Favorite" to Icons.Filled.Favorite,
            "ChildCare" to Icons.Filled.ChildCare,
            "Celebration" to Icons.Filled.Celebration,
            // Creative, Community & Household
            "Palette" to Icons.Filled.Palette,
            "PhotoCamera" to Icons.Filled.PhotoCamera,
            "Groups" to Icons.Filled.Groups,
            "Checkroom" to Icons.Filled.Checkroom,
            "LocalLaundryService" to Icons.Filled.LocalLaundryService,
        )

        /** Default category icons displayed in the Add/Edit Category icon picker. */
        val DefaultIcons: List<ImageVector> = DefaultIconEntries.map { it.second }

        private val IconNameByVector: Map<ImageVector, String> =
            DefaultIconEntries.associate { (name, icon) -> icon to name }

        private val VectorByIconName: Map<String, ImageVector> = buildMap {
            DefaultIconEntries.forEach { (name, icon) -> put(name, icon) }
            // Preserve compatibility with unspaced Fastfood key
            put("Fastfood", Icons.Filled.Fastfood)
        }

        // Convert from UI CategoryData
        fun fromCategoryData(
            categoryData: com.app.payables.ui.CategoryData,
            isDefault: Boolean = false,
            sortOrder: Int = 0,
        ): Category {
            return Category(
                id = categoryData.id,
                name = categoryData.name,
                colorValue = categoryData.color.value.toLong(),
                iconName = getIconName(categoryData.icon),
                count = categoryData.count,
                isDefault = isDefault,
                sortOrder = sortOrder,
            )
        }

        /** Resolves a persisted category icon name if recognized, or null otherwise. */
        internal fun findIconByName(iconName: String): ImageVector? = VectorByIconName[iconName]

        // Map icon to string name
        private fun getIconName(icon: ImageVector): String = IconNameByVector[icon] ?: "Category"

        // Map string name to icon
        private fun getIconFromName(iconName: String): ImageVector = findIconByName(iconName) ?: Icons.Filled.Category
    }
}
