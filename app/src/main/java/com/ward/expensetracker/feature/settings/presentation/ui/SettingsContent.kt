package com.ward.expensetracker.feature.settings.presentation.ui

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonColors
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.PackageInfoCompat
import com.ward.expensetracker.R
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.feature.accounts.presentation.ui.ltrIsolate
import com.ward.expensetracker.feature.settings.domain.model.AppLanguage
import com.ward.expensetracker.feature.settings.domain.model.AppThemeMode
import com.ward.expensetracker.feature.settings.presentation.viewmodel.SettingsUiState
import com.ward.expensetracker.ui.theme.AppBorder
import com.ward.expensetracker.ui.theme.AppShapes
import com.ward.expensetracker.ui.theme.AppSize
import com.ward.expensetracker.ui.theme.AppSpacing
import java.util.Locale

private val ContentMaxWidth = 600.dp

private data class AppVersionInfo(
    val name: String,
    val code: Long
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsContent(
    uiState: SettingsUiState,
    onBackClick: () -> Unit,
    onLanguageSelected: (AppLanguage) -> Unit,
    onThemeModeSelected: (AppThemeMode) -> Unit,
    onDefaultCurrencySelected: (Currency) -> Unit,
    onRetryObservation: () -> Unit,
    onDismissSaveError: () -> Unit,
    modifier: Modifier = Modifier,
    isExternalOperationActive: Boolean = false,
    onManageCategoriesClick: () -> Unit = {},
    cloudAccountSection: (@Composable (controlsEnabled: Boolean) -> Unit)? = null,
    backupSection: (@Composable (controlsEnabled: Boolean) -> Unit)? = null
) {
    val context = LocalContext.current
    val versionInfo = remember(context) { readAppVersionInfo(context) }
    val backArrowIcon = remember { autoMirroredBackArrowIcon() }
    val controlsEnabled = uiState.activeOperation == null && !isExternalOperationActive
    val backCd = stringResource(R.string.settings_action_back)

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                ),
                title = {
                    Text(
                        text = stringResource(R.string.settings_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBackClick,
                        modifier = Modifier.testTag("settings_back_button")
                    ) {
                        Icon(
                            imageVector = backArrowIcon,
                            contentDescription = backCd,
                            modifier = Modifier.size(AppSize.IconStandard),
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                    navigationIconContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        }
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
        ) {
            val showInlineProgress = (
                uiState.activeOperation != null &&
                    uiState.activeOperation != com.ward.expensetracker.feature.settings.presentation.viewmodel.SettingsOperation.UPDATE_LANGUAGE
                ) || isExternalOperationActive
            if (showInlineProgress) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_saving_indicator"),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }

            if (uiState.isLoading && !uiState.hasObservedPreferences) {
                SettingsLoadingState(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
            } else {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = ContentMaxWidth)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(
                                horizontal = AppSpacing.Standard,
                                vertical = AppSpacing.Small
                            ),
                        verticalArrangement = Arrangement.spacedBy(AppSpacing.Large)
                    ) {
                        if (uiState.saveError != null) {
                            SettingsSaveErrorBanner(
                                onDismiss = onDismissSaveError
                            )
                        }

                        if (uiState.observationError != null && uiState.hasObservedPreferences) {
                            SettingsObservationErrorBanner(
                                onRetry = onRetryObservation
                            )
                        }

                        if (uiState.observationError != null && !uiState.hasObservedPreferences) {
                            SettingsSectionHeader(
                                title = stringResource(R.string.settings_section_preferences)
                            )
                            SettingsObservationErrorCard(
                                onRetry = onRetryObservation
                            )
                        } else {
                            PreferencesSection(
                                selectedLanguage = uiState.language,
                                selectedThemeMode = uiState.themeMode,
                                selectedDefaultCurrency = uiState.defaultCurrency,
                                controlsEnabled = controlsEnabled,
                                onLanguageSelected = onLanguageSelected,
                                onThemeModeSelected = onThemeModeSelected,
                                onDefaultCurrencySelected = onDefaultCurrencySelected
                            )
                        }

                        CategoriesSection(
                            controlsEnabled = controlsEnabled,
                            onManageCategoriesClick = onManageCategoriesClick
                        )

                        cloudAccountSection?.invoke(controlsEnabled)

                        backupSection?.invoke(controlsEnabled)

                        AboutSection(versionInfo = versionInfo)

                        Spacer(modifier = Modifier.height(AppSpacing.Small))
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsLoadingState(modifier: Modifier = Modifier) {
    val loadingCd = stringResource(R.string.settings_loading_cd)
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(
            modifier = Modifier
                .semantics { contentDescription = loadingCd }
                .testTag("settings_loading_indicator"),
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun PreferencesSection(
    selectedLanguage: AppLanguage,
    selectedThemeMode: AppThemeMode,
    selectedDefaultCurrency: Currency,
    controlsEnabled: Boolean,
    onLanguageSelected: (AppLanguage) -> Unit,
    onThemeModeSelected: (AppThemeMode) -> Unit,
    onDefaultCurrencySelected: (Currency) -> Unit
) {
    val segmentedColors = settingsSegmentedButtonColors()

    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.Small)) {
        SettingsSectionHeader(title = stringResource(R.string.settings_section_preferences))

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_preferences_card"),
            shape = AppShapes.Card,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(AppBorder.Thin, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                SettingsOptionGroup(
                    title = stringResource(R.string.settings_language_title)
                ) {
                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val languages = AppLanguage.entries
                        languages.forEachIndexed { index, language ->
                            SegmentedButton(
                                selected = selectedLanguage == language,
                                onClick = {
                                    if (controlsEnabled) {
                                        onLanguageSelected(language)
                                    }
                                },
                                enabled = controlsEnabled,
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = languages.size
                                ),
                                colors = segmentedColors,
                                modifier = Modifier
                                    .heightIn(min = AppSize.MinTouchTarget)
                                    .testTag("settings_language_${language.languageTag}"),
                                label = {
                                    Text(
                                        text = stringResource(language.labelRes()),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            )
                        }
                    }
                }

                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = AppSpacing.Standard),
                    color = MaterialTheme.colorScheme.outlineVariant
                )

                SettingsOptionGroup(
                    title = stringResource(R.string.settings_appearance_title)
                ) {
                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val modes = AppThemeMode.entries
                        modes.forEachIndexed { index, mode ->
                            SegmentedButton(
                                selected = selectedThemeMode == mode,
                                onClick = {
                                    if (controlsEnabled) {
                                        onThemeModeSelected(mode)
                                    }
                                },
                                enabled = controlsEnabled,
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = modes.size
                                ),
                                colors = segmentedColors,
                                modifier = Modifier
                                    .heightIn(min = AppSize.MinTouchTarget)
                                    .testTag("settings_theme_${mode.storageValue.lowercase()}"),
                                label = {
                                    Text(
                                        text = stringResource(mode.labelRes()),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            )
                        }
                    }
                }

                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = AppSpacing.Standard),
                    color = MaterialTheme.colorScheme.outlineVariant
                )

                SettingsOptionGroup(
                    title = stringResource(R.string.settings_default_currency_title),
                    helperText = stringResource(R.string.settings_default_currency_description)
                ) {
                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val currencies = Currency.entries
                        currencies.forEachIndexed { index, currency ->
                            SegmentedButton(
                                selected = selectedDefaultCurrency == currency,
                                onClick = {
                                    if (controlsEnabled) {
                                        onDefaultCurrencySelected(currency)
                                    }
                                },
                                enabled = controlsEnabled,
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = currencies.size
                                ),
                                colors = segmentedColors,
                                modifier = Modifier
                                    .heightIn(min = AppSize.MinTouchTarget)
                                    .testTag("settings_currency_${currency.code.lowercase()}"),
                                label = {
                                    Text(
                                        text = ltrIsolate(currency.code),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.semantics {
                                            contentDescription = currency.code
                                        }
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AboutSection(versionInfo: AppVersionInfo?) {
    val versionTemplate = stringResource(R.string.settings_about_version_value)
    val versionRaw = versionInfo?.let { info ->
        String.format(Locale.ROOT, versionTemplate, info.name, info.code)
    } ?: stringResource(R.string.settings_about_version_unavailable)
    val versionText = if (versionInfo != null) ltrIsolate(versionRaw) else versionRaw

    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.Small)) {
        SettingsSectionHeader(title = stringResource(R.string.settings_section_about))

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_about_card"),
            shape = AppShapes.Card,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(AppBorder.Thin, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(AppSpacing.Standard),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.Intermediate)
                ) {
                    Box(
                        modifier = Modifier
                            .size(AppSize.IconBadgeContainer)
                            .clip(AppShapes.Control)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_settings),
                            contentDescription = null,
                            modifier = Modifier.size(AppSize.IconStandard),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }

                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = AppSpacing.Standard),
                    color = MaterialTheme.colorScheme.outlineVariant
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(AppSpacing.Standard),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.settings_about_version_label),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = versionText,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .semantics { contentDescription = versionRaw }
                            .testTag("settings_about_version_value")
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = AppSpacing.Compact)
    )
}

@Composable
private fun SettingsOptionGroup(
    title: String,
    helperText: String? = null,
    control: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(AppSpacing.Standard),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Intermediate)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )

        control()

        if (helperText != null) {
            Text(
                text = helperText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SettingsSaveErrorBanner(
    onDismiss: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_save_error_banner"),
        shape = AppShapes.Control,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = AppSpacing.Standard,
                    end = AppSpacing.Small,
                    top = AppSpacing.Small,
                    bottom = AppSpacing.Small
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.Small)
        ) {
            Text(
                text = stringResource(R.string.settings_error_save_failed),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier
                    .weight(1f)
                    .semantics { liveRegion = LiveRegionMode.Polite }
            )
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .defaultMinSize(minHeight = AppSize.MinTouchTarget)
                    .testTag("settings_save_error_dismiss_button")
            ) {
                Text(
                    text = stringResource(R.string.settings_action_dismiss),
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
        }
    }
}

@Composable
private fun SettingsObservationErrorBanner(
    onRetry: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_observation_error_banner"),
        shape = AppShapes.Control,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = AppSpacing.Standard,
                    end = AppSpacing.Small,
                    top = AppSpacing.Small,
                    bottom = AppSpacing.Small
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.Small)
        ) {
            Text(
                text = stringResource(R.string.settings_error_load),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier
                    .weight(1f)
                    .semantics { liveRegion = LiveRegionMode.Polite }
            )
            TextButton(
                onClick = onRetry,
                modifier = Modifier
                    .defaultMinSize(minHeight = AppSize.MinTouchTarget)
                    .testTag("settings_observation_retry_button")
            ) {
                Text(
                    text = stringResource(R.string.home_action_retry),
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
        }
    }
}

@Composable
private fun SettingsObservationErrorCard(
    onRetry: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_observation_error_card"),
        shape = AppShapes.Card,
        color = MaterialTheme.colorScheme.errorContainer
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(AppSpacing.Standard),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.Intermediate),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = stringResource(R.string.settings_error_load),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
            Button(
                onClick = onRetry,
                modifier = Modifier
                    .defaultMinSize(minHeight = AppSize.MinTouchTarget)
                    .testTag("settings_observation_retry_button")
            ) {
                Text(text = stringResource(R.string.home_action_retry))
            }
        }
    }
}

@Composable
private fun settingsSegmentedButtonColors(): SegmentedButtonColors =
    SegmentedButtonDefaults.colors(
        activeContainerColor = MaterialTheme.colorScheme.primaryContainer,
        activeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        activeBorderColor = MaterialTheme.colorScheme.primary,
        inactiveContainerColor = MaterialTheme.colorScheme.surface,
        inactiveContentColor = MaterialTheme.colorScheme.onSurface,
        inactiveBorderColor = MaterialTheme.colorScheme.outline,
        disabledActiveContainerColor = MaterialTheme.colorScheme.surfaceVariant,
        disabledActiveContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        disabledActiveBorderColor = MaterialTheme.colorScheme.outlineVariant,
        disabledInactiveContainerColor = MaterialTheme.colorScheme.surface,
        disabledInactiveContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        disabledInactiveBorderColor = MaterialTheme.colorScheme.outlineVariant
    )

@StringRes
private fun AppLanguage.labelRes(): Int = when (this) {
    AppLanguage.ENGLISH -> R.string.settings_language_english
    AppLanguage.ARABIC -> R.string.settings_language_arabic
}

@StringRes
private fun AppThemeMode.labelRes(): Int = when (this) {
    AppThemeMode.SYSTEM -> R.string.settings_theme_system
    AppThemeMode.LIGHT -> R.string.settings_theme_light
    AppThemeMode.DARK -> R.string.settings_theme_dark
}

@Composable
private fun CategoriesSection(
    controlsEnabled: Boolean,
    onManageCategoriesClick: () -> Unit
) {
    val forwardArrowIcon = remember { autoMirroredForwardArrowIcon() }
    val manageCd = stringResource(R.string.categories_manage_title)

    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.Small)) {
        SettingsSectionHeader(title = stringResource(R.string.categories_title))

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_categories_card"),
            shape = AppShapes.Card,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(AppBorder.Thin, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        enabled = controlsEnabled,
                        onClick = onManageCategoriesClick
                    )
                    .padding(AppSpacing.Standard),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.Compact)
                ) {
                    Text(
                        text = stringResource(R.string.categories_manage_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.categories_manage_description),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = forwardArrowIcon,
                    contentDescription = manageCd,
                    modifier = Modifier.size(AppSize.IconStandard),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun autoMirroredForwardArrowIcon(): ImageVector = ImageVector.Builder(
    name = "AutoMirroredArrowForward",
    defaultWidth = AppSize.IconStandard,
    defaultHeight = AppSize.IconStandard,
    viewportWidth = 24f,
    viewportHeight = 24f,
    autoMirror = true
).apply {
    path(fill = SolidColor(androidx.compose.ui.graphics.Color.Black)) {
        moveTo(12f, 4f)
        lineToRelative(-1.41f, 1.41f)
        lineTo(16.17f, 11f)
        horizontalLineTo(4f)
        verticalLineToRelative(2f)
        horizontalLineToRelative(12.17f)
        lineToRelative(-5.58f, 5.59f)
        lineTo(12f, 20f)
        lineToRelative(8f, -8f)
        close()
    }
}.build()

private fun autoMirroredBackArrowIcon(): ImageVector = ImageVector.Builder(
    name = "AutoMirroredArrowBack",
    defaultWidth = AppSize.IconStandard,
    defaultHeight = AppSize.IconStandard,
    viewportWidth = 24f,
    viewportHeight = 24f,
    autoMirror = true
).apply {
    path(fill = SolidColor(androidx.compose.ui.graphics.Color.Black)) {
        moveTo(20f, 11f)
        horizontalLineTo(7.83f)
        lineToRelative(5.59f, -5.59f)
        lineTo(12f, 4f)
        lineToRelative(-8f, 8f)
        lineToRelative(8f, 8f)
        lineToRelative(1.41f, -1.41f)
        lineTo(7.83f, 13f)
        horizontalLineTo(20f)
        verticalLineToRelative(-2f)
        close()
    }
}.build()

private fun readAppVersionInfo(context: Context): AppVersionInfo? = try {
    val packageManager = context.packageManager
    val packageName = context.packageName
    val packageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        packageManager.getPackageInfo(
            packageName,
            PackageManager.PackageInfoFlags.of(0)
        )
    } else {
        @Suppress("DEPRECATION")
        packageManager.getPackageInfo(packageName, 0)
    }
    val versionName = packageInfo.versionName?.takeIf { it.isNotBlank() } ?: return null
    val versionCode = PackageInfoCompat.getLongVersionCode(packageInfo)
    AppVersionInfo(name = versionName, code = versionCode)
} catch (_: PackageManager.NameNotFoundException) {
    null
} catch (_: RuntimeException) {
    null
}
