package com.app.payables.theme

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// Dimensions.kt
// Centralized sizing system for spacing, radii, icons, cards, menus, and reusable title metrics.

data class Spacing(
    val default: Dp = 0.dp,
    val xs: Dp = 4.dp,
    val sm: Dp = 8.dp,
    val md: Dp = 16.dp,
    val lg: Dp = 32.dp,
    val xl: Dp = 64.dp,
    val card: Dp = 20.dp,
    val cardToHeader: Dp = 20.dp,
    val section: Dp = 24.dp,
    // Extra margin applied in addition to navigation bar inset
    val navBarContentBottomMargin: Dp = 4.dp,
    // Material 3 Expressive Top App Bar bottom clearance
    val appBarBottomClearance: Dp = 24.dp,
)

data class Radii(
    val xs: Dp = cornerExtraSmall,
    val sm: Dp = cornerSmall,
    val md: Dp = cornerMedium,
    val lg: Dp = cornerLarge,
    val largeIncreased: Dp = cornerLargeIncreased,
    val xl: Dp = cornerExtraLarge,
    val extraLargeIncreased: Dp = cornerExtraLargeIncreased,
    val xxl: Dp = cornerExtraExtraLarge,
    val groupOuter: Dp = cornerGroupOuter,
    val groupInner: Dp = cornerGroupInner,
    val groupPressed: Dp = cornerGroupPressed,
    val badge: Dp = cornerIconBadge,
    val sheetTop: Dp = cornerSheetTop,
    val swatch: Dp = cornerColorSwatch,
    val chip: Dp = cornerChip,
)

data class IconSizes(
    val xs: Dp = 16.dp,
    val sm: Dp = 20.dp,
    val md: Dp = 24.dp,
    val lg: Dp = 32.dp,
    val badgeContainer: Dp = 44.dp,
    val serviceIcon: Dp = 48.dp,
    val heroBadgeContainer: Dp = 60.dp,
    val detailHeroIcon: Dp = 80.dp,
    val aboutHeroIcon: Dp = 88.dp,
)

data class CardDimensions(
    val elevation: Dp = 0.dp,
    val elevatedElevation: Dp = 2.dp,
    val topBarElevation: Dp = 3.dp,
    val stackedGap: Dp = 2.dp,
    val swatchSize: Dp = 36.dp,
    val categorySwatchSize: Dp = 32.dp,
)

data class TitleDimensions(
    // Vertical space from the TopAppBar bottom edge to the hero title's top edge
    val payablesTitleTopPadding: Dp = 32.dp,
    // Horizontal padding commonly applied to the title container
    val payablesTitleHorizontalPadding: Dp = 16.dp,
    // Space between the hero title and the first section header below
    val payablesTitleToOverviewSpacing: Dp = 64.dp,
)

data class MenuDimensions(
    val width: Dp = 168.dp,
    val offsetX: Dp = (-16).dp,
    val offsetY: Dp = 4.dp,
    val itemHorizontalPadding: Dp = 16.dp,
    val itemVerticalPadding: Dp = 10.dp,
)

data class AppDimensions(
    val spacing: Spacing = Spacing(),
    val radii: Radii = Radii(),
    val iconSizes: IconSizes = IconSizes(),
    val cardDimensions: CardDimensions = CardDimensions(),
    val titleDimensions: TitleDimensions = TitleDimensions(),
    val menuDimensions: MenuDimensions = MenuDimensions(),
)

val LocalAppDimensions = compositionLocalOf { AppDimensions() }
