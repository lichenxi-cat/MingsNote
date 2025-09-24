package com.catli.mingsnote.ui.screen

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.hilt.navigation.compose.hiltViewModel
import com.catli.mingsnote.ui.theme.AppDimensions
import com.catli.mingsnote.ui.theme.AppIcons
import com.catli.mingsnote.ui.component.AppScaffold
import com.catli.mingsnote.ui.component.AppTopBar
import com.catli.mingsnote.ui.component.LanguageDropdown
import com.catli.mingsnote.ui.viewmodel.SettingsViewModel
import com.catli.mingsnote.utils.LocaleHelper
import com.catli.mingsnote.utils.AppRestartHelper
import com.catli.mingsnote.constants.LanguageConstants
import com.catli.mingsnote.R
import kotlinx.coroutines.delay

private const val TAG = "SettingsScreen"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onNavigateBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    val accessibilityManager = context.getSystemService<AccessibilityManager>()

    val settings by viewModel.settings.collectAsState()

    var isAccessibilityEnabled by remember {
        mutableStateOf(checkAccessibilityServiceEnabled(accessibilityManager))
    }

    var isBatteryOptimizationDisabled by remember {
        mutableStateOf(checkBatteryOptimizationStatus(context))
    }

    // 监听无障碍服务状态变化（事件驱动，避免轮询）
    DisposableEffect(accessibilityManager) {
        val listener = AccessibilityManager.AccessibilityStateChangeListener { _ ->
            // 无障碍服务状态变化时，检查我们的伪装服务状态
            val newStatus = checkAccessibilityServiceEnabled(accessibilityManager)
            if (newStatus != isAccessibilityEnabled) {
                isAccessibilityEnabled = newStatus
            }
        }

        accessibilityManager?.addAccessibilityStateChangeListener(listener)

        onDispose {
            accessibilityManager?.removeAccessibilityStateChangeListener(listener)
        }
    }

    // 生命周期监听 - 当用户从设置页面返回时立即检查状态
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                // 静默检查状态
                val currentStatus = checkAccessibilityServiceEnabled(accessibilityManager)
                if (currentStatus != isAccessibilityEnabled) {
                    isAccessibilityEnabled = currentStatus
                }

                val batteryStatus = checkBatteryOptimizationStatus(context)
                if (batteryStatus != isBatteryOptimizationDisabled) {
                    isBatteryOptimizationDisabled = batteryStatus
                }
            }
        }

        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    AppScaffold(
        topBar = {
            AppTopBar(
                title = {
                    Text(
                        text = stringResource(R.string.settings_title),
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = AppIcons.ArrowBack,
                            contentDescription = stringResource(R.string.note_detail_back)
                        )
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Service Status Card
            ServiceStatusCard(
                isEnabled = isAccessibilityEnabled,
                onEnableClick = {
                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }
            )

            // 如果服务未启用，显示帮助指导（紧跟在服务状态后面）
            if (!isAccessibilityEnabled) {
                HelpCard()
            }

            // Battery Optimization Card
            BatteryOptimizationCard(
                isOptimizationDisabled = isBatteryOptimizationDisabled,
                onDisableOptimizationClick = {
                    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                        data = Uri.parse("package:${context.packageName}")
                    }
                    context.startActivity(intent)
                }
            )

            // Features Section
            SectionHeader(title = stringResource(R.string.settings_capture_triggers))

            ToggleFeatureCard(
                icon = AppIcons.PhotoCamera,
                title = stringResource(R.string.settings_screenshot_trigger),
                description = stringResource(R.string.settings_screenshot_trigger_desc),
                enabled = settings.isScreenshotTriggerEnabled,
                onToggle = viewModel::updateScreenshotTrigger,
                isInteractable = isAccessibilityEnabled && isBatteryOptimizationDisabled,
                disabledMessage = when {
                    !isAccessibilityEnabled && !isBatteryOptimizationDisabled ->
                        stringResource(R.string.settings_screenshot_trigger_disabled_both)
                    !isAccessibilityEnabled ->
                        stringResource(R.string.settings_screenshot_trigger_disabled_accessibility)
                    !isBatteryOptimizationDisabled ->
                        stringResource(R.string.settings_screenshot_trigger_disabled_battery)
                    else -> null
                }
            )

            // 截图触发的子选项：保存前询问
            if (settings.isScreenshotTriggerEnabled && isAccessibilityEnabled && isBatteryOptimizationDisabled) {
                SubToggleFeatureCard(
                    icon = AppIcons.QuestionMark,
                    title = stringResource(R.string.settings_ask_before_saving),
                    description = stringResource(R.string.settings_ask_before_saving_desc),
                    enabled = settings.isConfirmationEnabled,
                    onToggle = viewModel::updateConfirmation
                )
            }

            ToggleFeatureCard(
                icon = AppIcons.ContentPaste,
                title = stringResource(R.string.settings_clipboard_trigger),
                description = stringResource(R.string.settings_clipboard_trigger_desc),
                enabled = settings.isClipboardTriggerEnabled,
                onToggle = viewModel::updateClipboardTrigger
            )

            Spacer(modifier = Modifier.height(8.dp))
            SectionHeader(title = stringResource(R.string.settings_language))

            LanguageDropdown(
                currentLanguage = settings.languageCode,
                onLanguageChange = { languageCode ->
                    // 确保设置保存完成后再重启，避免数据丢失
                    coroutineScope.launch {
                        viewModel.updateLanguage(languageCode)
                        // 等待设置保存完成
                        delay(LanguageConstants.LANGUAGE_SWITCH_DELAY_MS)
                        // 优雅地重启应用以应用新语言
                        AppRestartHelper.softRestart(context)
                    }
                }
            )

            Spacer(modifier = Modifier.height(8.dp))
            SectionHeader(title = stringResource(R.string.settings_features))

            ToggleFeatureCard(
                icon = AppIcons.Notifications,
                title = stringResource(R.string.settings_smart_reminders),
                description = stringResource(R.string.settings_smart_reminders_desc),
                enabled = settings.isSmartRemindersEnabled,
                onToggle = viewModel::updateSmartReminders
            )

            // About Section
            Spacer(modifier = Modifier.height(8.dp))
            SectionHeader(title = stringResource(R.string.settings_about))

            AboutCard()
        }
    }
}

@Composable
private fun ServiceStatusCard(
    isEnabled: Boolean,
    onEnableClick: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isEnabled) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.errorContainer
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = if (isEnabled) AppIcons.CheckCircle else AppIcons.Warning,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = if (isEnabled) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.error
                }
            )

            Text(
                text = if (isEnabled) {
                    stringResource(R.string.settings_service_enabled)
                } else {
                    stringResource(R.string.settings_service_disabled)
                },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )

            Text(
                text = if (isEnabled) {
                    stringResource(R.string.settings_accessibility_enabled)
                } else {
                    stringResource(R.string.settings_accessibility_disabled)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // 添加状态说明文本
            if (!isEnabled) {
                Text(
                    text = stringResource(R.string.settings_enable_description),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                )
            }

            if (!isEnabled) {
                Button(
                    onClick = onEnableClick,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.Settings,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.settings_enable_service))
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(vertical = 8.dp)
    )
}

@Composable
private fun FeatureCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String,
    enabled: Boolean
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (enabled) {
                Icon(
                    imageVector = AppIcons.Check,
                    contentDescription = stringResource(R.string.settings_enabled),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

@Composable
private fun SubToggleFeatureCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 32.dp), // 缩进显示为子选项
        shape = RoundedCornerShape(AppDimensions.current.cardCornerRadius),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(AppDimensions.current.cardPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppDimensions.current.spaceMedium)
        ) {
            Surface(
                shape = RoundedCornerShape(AppDimensions.current.spaceSmall + AppDimensions.current.spaceExtraSmall),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
                modifier = Modifier.size(AppDimensions.current.iconButtonSize + AppDimensions.current.spaceSmall)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(AppDimensions.current.iconSizeMedium)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(AppDimensions.current.spaceExtraSmall)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Switch(
                checked = enabled,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.primary,
                    checkedTrackColor = MaterialTheme.colorScheme.primaryContainer
                )
            )
        }
    }
}

@Composable
private fun ToggleFeatureCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    isInteractable: Boolean = true,
    disabledMessage: String? = null
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(AppDimensions.current.cardCornerRadius),
        colors = CardDefaults.cardColors(
            containerColor = if (isInteractable) {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
            }
        )
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(AppDimensions.current.cardPadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppDimensions.current.spaceMedium)
            ) {
                Surface(
                    shape = RoundedCornerShape(AppDimensions.current.spaceSmall + AppDimensions.current.spaceExtraSmall),
                    color = if (isInteractable) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                    } else {
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f)
                    },
                    modifier = Modifier.size(AppDimensions.current.iconButtonSize + AppDimensions.current.spaceSmall)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (isInteractable) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                            },
                            modifier = Modifier.size(AppDimensions.current.iconSizeMedium)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(AppDimensions.current.spaceExtraSmall)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        color = if (isInteractable) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                        }
                    )
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isInteractable) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                        }
                    )
                }

                Switch(
                    checked = enabled && isInteractable,
                    onCheckedChange = { newValue ->
                        if (isInteractable) {
                            onToggle(newValue)
                        }
                    },
                    enabled = isInteractable,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.primary,
                        checkedTrackColor = MaterialTheme.colorScheme.primaryContainer
                    )
                )
            }

            // 显示禁用状态的提示信息
            if (!isInteractable && disabledMessage != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = AppDimensions.current.cardPadding,
                            vertical = AppDimensions.current.spaceSmall
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppDimensions.current.spaceSmall)
                ) {
                    Icon(
                        imageVector = AppIcons.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.size(AppDimensions.current.iconSizeSmall)
                    )
                    Text(
                        text = disabledMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    )
                }
            }
        }
    }
}

@Composable
private fun HelpCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = AppIcons.Help,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    text = stringResource(R.string.settings_help_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.secondary
                )
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HelpStep(
                    step = "1",
                    text = stringResource(R.string.settings_help_step1)
                )
                HelpStep(
                    step = "2",
                    text = stringResource(R.string.settings_help_step2)
                )
                HelpStep(
                    step = "3",
                    text = stringResource(R.string.settings_help_step3)
                )
                HelpStep(
                    step = "4",
                    text = stringResource(R.string.settings_help_step4)
                )
            }

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.1f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.settings_tip_title),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Text(
                        text = stringResource(R.string.settings_tip_description),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                    )
                }
            }
        }
    }
}

@Composable
private fun HelpStep(step: String, text: String) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(24.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = step,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondary,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun AboutCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = AppIcons.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            Text(
                text = stringResource(R.string.settings_version),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Text(
                text = stringResource(R.string.settings_description),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun checkAccessibilityServiceEnabled(
    accessibilityManager: AccessibilityManager?
): Boolean {
    return try {
        val enabledServices = accessibilityManager?.getEnabledAccessibilityServiceList(
            AccessibilityServiceInfo.FEEDBACK_ALL_MASK
        ) ?: emptyList()

        // 只检测我们的伪装服务（SelectToSpeakService）
        val expectedComponentName = ComponentName(
            "com.catli.mingsnote",
            "com.google.android.accessibility.selecttospeak.SelectToSpeakService"
        )

        // 直接检查，减少日志输出
        enabledServices.forEach { service ->
            try {
                val componentName = ComponentName.unflattenFromString(service.id)
                if (componentName == expectedComponentName) {
                    return true
                }
            } catch (e: Exception) {
                // 忽略解析错误
            }
        }

        // 备用检测方法：使用字符串匹配（只检查伪装服务）
        val foundByStringMatch = enabledServices.any { service ->
            service.id.contains("com.catli.mingsnote") && service.id.contains("SelectToSpeakService")
        }

        foundByStringMatch
    } catch (e: Exception) {
        Log.e(TAG, "Error checking accessibility service", e)
        false
    }
}

@Composable
private fun BatteryOptimizationCard(
    isOptimizationDisabled: Boolean,
    onDisableOptimizationClick: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isOptimizationDisabled) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.errorContainer
            }
        )
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = if (isOptimizationDisabled) AppIcons.BatteryAlert else AppIcons.Warning,
                    contentDescription = null,
                    tint = if (isOptimizationDisabled) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                    modifier = Modifier.size(28.dp)
                )

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isOptimizationDisabled) {
                            stringResource(R.string.settings_battery_optimization_disabled)
                        } else {
                            stringResource(R.string.settings_battery_optimization_needed)
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (isOptimizationDisabled) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.error
                        }
                    )
                }

                if (isOptimizationDisabled) {
                    Icon(
                        imageVector = AppIcons.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            Text(
                text = if (isOptimizationDisabled) {
                    stringResource(R.string.settings_battery_optimization_enabled_desc)
                } else {
                    stringResource(R.string.settings_battery_optimization_disabled_desc)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (!isOptimizationDisabled) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.1f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_battery_optimization_important),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.error
                        )
                        Text(
                            text = stringResource(R.string.settings_battery_optimization_warning),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                        )
                    }
                }

                Button(
                    onClick = onDisableOptimizationClick,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Icon(
                        imageVector = AppIcons.Settings,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.settings_disable_battery_optimization))
                }
            }
        }
    }
}

private fun checkBatteryOptimizationStatus(context: android.content.Context): Boolean {
    val powerManager = context.getSystemService<PowerManager>()
    return powerManager?.isIgnoringBatteryOptimizations(context.packageName) ?: false
}

