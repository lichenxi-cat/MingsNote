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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.hilt.navigation.compose.hiltViewModel
import com.catli.mingsnote.ui.theme.AppDimensions
import com.catli.mingsnote.ui.viewmodel.SettingsViewModel
import com.catli.mingsnote.utils.LocaleHelper
import com.catli.mingsnote.utils.AppRestartHelper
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
    val accessibilityManager = context.getSystemService<AccessibilityManager>()

    val settings by viewModel.settings.collectAsState()

    var isAccessibilityEnabled by remember {
        mutableStateOf(checkAccessibilityServiceEnabled(accessibilityManager))
    }

    var isBatteryOptimizationDisabled by remember {
        mutableStateOf(checkBatteryOptimizationStatus(context))
    }

    // 定时检查状态（静默检查）
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(3000) // 每3秒检查一次
            val currentStatus = checkAccessibilityServiceEnabled(accessibilityManager)
            if (currentStatus != isAccessibilityEnabled) {
                isAccessibilityEnabled = currentStatus
            }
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

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.settings_title),
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.Default.ArrowBack,
                            contentDescription = stringResource(R.string.note_detail_back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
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

            // 如果服务未启用，显示帮助指导
            if (!isAccessibilityEnabled) {
                HelpCard()
            }

            // Features Section
            SectionHeader(title = stringResource(R.string.settings_capture_triggers))

            ToggleFeatureCard(
                icon = Icons.Default.PhotoCamera,
                title = stringResource(R.string.settings_screenshot_trigger),
                description = stringResource(R.string.settings_screenshot_trigger_desc),
                enabled = settings.isScreenshotTriggerEnabled,
                onToggle = viewModel::updateScreenshotTrigger
            )

            ToggleFeatureCard(
                icon = Icons.Default.ContentPaste,
                title = stringResource(R.string.settings_clipboard_trigger),
                description = stringResource(R.string.settings_clipboard_trigger_desc),
                enabled = settings.isClipboardTriggerEnabled,
                onToggle = viewModel::updateClipboardTrigger
            )

            Spacer(modifier = Modifier.height(8.dp))
            SectionHeader(title = stringResource(R.string.settings_confirmation))

            ToggleFeatureCard(
                icon = Icons.Default.QuestionMark,
                title = stringResource(R.string.settings_ask_before_saving),
                description = stringResource(R.string.settings_ask_before_saving_desc),
                enabled = settings.isConfirmationEnabled,
                onToggle = viewModel::updateConfirmation
            )

            Spacer(modifier = Modifier.height(8.dp))
            SectionHeader(title = stringResource(R.string.settings_language))

            LanguageSelector(
                currentLanguage = settings.languageCode,
                onLanguageChange = { languageCode ->
                    viewModel.updateLanguage(languageCode)
                    // 优雅地重启应用以应用新语言，避免状态丢失
                    AppRestartHelper.softRestart(context)
                }
            )

            Spacer(modifier = Modifier.height(8.dp))
            SectionHeader(title = stringResource(R.string.settings_features))

            FeatureCard(
                icon = Icons.Default.TextFields,
                title = stringResource(R.string.settings_smart_text_capture),
                description = stringResource(R.string.settings_smart_text_capture_desc),
                enabled = true
            )

            FeatureCard(
                icon = Icons.Default.Notifications,
                title = stringResource(R.string.settings_smart_reminders),
                description = stringResource(R.string.settings_smart_reminders_desc),
                enabled = true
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
                imageVector = if (isEnabled) Icons.Default.CheckCircle else Icons.Default.Warning,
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
                fontWeight = FontWeight.Bold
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
                        imageVector = Icons.Default.Settings,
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
                    imageVector = Icons.Default.Check,
                    contentDescription = stringResource(R.string.settings_enabled),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

@Composable
private fun ToggleFeatureCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(AppDimensions.current.cardCornerRadius),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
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
                    fontWeight = FontWeight.Medium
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
                    imageVector = Icons.Default.HelpOutline,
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
                    imageVector = Icons.Default.Info,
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
                    imageVector = if (isOptimizationDisabled) Icons.Default.BatteryAlert else Icons.Default.Warning,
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
                        imageVector = Icons.Default.CheckCircle,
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
                        imageVector = Icons.Default.Settings,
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

@Composable
private fun LanguageSelector(
    currentLanguage: String,
    onLanguageChange: (String) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(AppDimensions.current.cardCornerRadius),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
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
                        imageVector = Icons.Default.Language,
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
                    text = stringResource(R.string.settings_language_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = LocaleHelper.getLanguageDisplayName(currentLanguage),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            IconButton(
                onClick = {
                    val newLanguage = if (currentLanguage == "zh") "en" else "zh"
                    onLanguageChange(newLanguage)
                }
            ) {
                Icon(
                    imageVector = Icons.Default.Language,
                    contentDescription = stringResource(R.string.settings_language_switch),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}