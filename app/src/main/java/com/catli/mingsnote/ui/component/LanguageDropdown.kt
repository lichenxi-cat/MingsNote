package com.catli.mingsnote.ui.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.catli.mingsnote.R
import com.catli.mingsnote.constants.LanguageConstants
import com.catli.mingsnote.ui.theme.AppDimensions
import com.catli.mingsnote.ui.theme.AppIcons

/**
 * 语言选择下拉组件
 * 提供可扩展的语言选择功能
 */
@Composable
fun LanguageDropdown(
    currentLanguage: String,
    onLanguageChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }

    // 使用统一的语言常量管理
    val supportedLanguages = LanguageConstants.SUPPORTED_LANGUAGES
    val currentLanguageDisplay = LanguageConstants.getDisplayName(currentLanguage)

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(AppDimensions.current.cardCornerRadius),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        )
    ) {
        Box {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(AppDimensions.current.cardPadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppDimensions.current.spaceMedium)
            ) {
                // 语言图标
                Surface(
                    shape = RoundedCornerShape(AppDimensions.current.spaceSmall + AppDimensions.current.spaceExtraSmall),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
                    modifier = Modifier.size(AppDimensions.current.iconButtonSize + AppDimensions.current.spaceSmall)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = AppIcons.Language,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(AppDimensions.current.iconSizeMedium)
                        )
                    }
                }

                // 标题和当前选择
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
                        text = currentLanguageDisplay,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // 展开/收起图标
                Icon(
                    imageVector = if (expanded) AppIcons.ExpandLess else AppIcons.ExpandMore,
                    contentDescription = stringResource(R.string.settings_language_switch),
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            // 下拉菜单
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.fillMaxWidth()
            ) {
                supportedLanguages.forEach { (languageCode, displayName) ->
                    DropdownMenuItem(
                        text = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(AppDimensions.current.spaceSmall)
                            ) {
                                Text(
                                    text = displayName,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                if (languageCode == currentLanguage) {
                                    Icon(
                                        imageVector = AppIcons.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(AppDimensions.current.iconSizeSmall)
                                    )
                                }
                            }
                        },
                        onClick = {
                            if (languageCode != currentLanguage) {
                                onLanguageChange(languageCode)
                            }
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}