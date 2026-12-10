@file:Suppress("AssignedValueIsNeverRead")

package com.app.payables.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.app.payables.R
import com.app.payables.theme.*
import com.app.payables.util.AppLanguage
import com.app.payables.util.AppLanguageManager

@Composable
fun LanguageScreen(
    onBack: () -> Unit = {},
) {
    val (spacing) = LocalAppDimensions.current
    val context = LocalContext.current
    var selectedLanguage by remember { mutableStateOf(AppLanguageManager.getSelectedLanguage()) }
    val deviceLanguageName = remember(selectedLanguage) {
        AppLanguageManager.getDeviceLanguageDisplayName(context)
    }

    val listState = rememberLazyListState()
    val titleTransitionState = rememberTitleTransitionState(lazyListState = listState)
    rememberTitleMagnetEffect(lazyListState = listState)
    val titleFlingBehavior = rememberTitleFlingBehavior(lazyListState = listState)
    val topBarScrollBehavior = rememberPinnedTopBarScrollBehavior()

    fun selectLanguage(language: AppLanguage) {
        if (selectedLanguage == language) return
        selectedLanguage = language
        AppLanguageManager.setAppLanguage(context, language)
    }

    AppTopBarScaffold(
        scrollBehavior = topBarScrollBehavior,
        topBar = {
            AppCollapsingTopBar(
                title = stringResource(R.string.settings_language_title),
                titleTransitionState = titleTransitionState,
                scrollBehavior = topBarScrollBehavior,
                onBack = onBack,
            )
        },
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding()),
            contentPadding = PaddingValues(
                start = spacing.md,
                end = spacing.md,
                top = spacing.default,
                bottom = appBarScreenBottomPadding(),
            ),
            state = listState,
            flingBehavior = titleFlingBehavior,
        ) {
            item(key = "language_header") {
                AppHeroTitle(
                    text = stringResource(R.string.settings_language_title),
                    titleTransitionState = titleTransitionState,
                )
                Text(
                    text = stringResource(R.string.language_screen_description),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = spacing.md),
                )
            }

            item(key = "language_automatic_section") {
                AppSectionHeader(text = stringResource(R.string.language_section_automatic))
                AppSegmentedListItem(
                    onClick = { selectLanguage(AppLanguage.SystemDefault) },
                    isFirst = true,
                    isLast = true,
                    selected = selectedLanguage == AppLanguage.SystemDefault,
                    leadingContent = {
                        AppIconBadge(backgroundColor = MaterialTheme.colorScheme.secondaryContainer) {
                            Icon(
                                imageVector = Icons.Filled.Smartphone,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    },
                    trailingContent = {
                        if (selectedLanguage == AppLanguage.SystemDefault) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = stringResource(R.string.common_selected),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    },
                    supportingContent = {
                        Text(
                            text = stringResource(R.string.language_system_default_subtitle, deviceLanguageName),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    },
                ) {
                    Text(
                        text = stringResource(R.string.language_system_default),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            item(key = "language_spacer") {
                Spacer(modifier = Modifier.height(spacing.section))
            }

            item(key = "language_list_section") {
                AppSectionHeader(text = stringResource(R.string.language_section_languages))
                Column {
                    val languages = AppLanguage.selectableLanguages
                    languages.forEachIndexed { index, language ->
                        val isSelected = selectedLanguage == language
                        val localizedName = stringResource(language.localizedNameRes)
                        AppSegmentedListItem(
                            onClick = { selectLanguage(language) },
                            isFirst = index == 0,
                            isLast = index == languages.lastIndex,
                            selected = isSelected,
                            leadingContent = {
                                AppIconBadge(backgroundColor = MaterialTheme.colorScheme.secondaryContainer) {
                                    Icon(
                                        imageVector = Icons.Filled.Language,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                }
                            },
                            trailingContent = {
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = stringResource(R.string.common_selected),
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            },
                            supportingContent = if (localizedName != language.nativeName) {
                                {
                                    Text(
                                        text = localizedName,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            } else {
                                null
                            },
                        ) {
                            Text(
                                text = language.nativeName,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun LanguageScreenPreview() {
    AppTheme {
        LanguageScreen()
    }
}
