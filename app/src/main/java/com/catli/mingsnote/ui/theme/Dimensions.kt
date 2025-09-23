package com.catli.mingsnote.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 响应式尺寸系统
 * 根据屏幕尺寸和密度自动调整UI元素大小
 */
data class Dimensions(
    // 基础间距
    val spaceExtraSmall: Dp = 4.dp,
    val spaceSmall: Dp = 8.dp,
    val spaceMedium: Dp = 16.dp,
    val spaceLarge: Dp = 24.dp,
    val spaceExtraLarge: Dp = 32.dp,

    // 卡片相关
    val cardPadding: Dp = 16.dp,
    val cardSpacing: Dp = 12.dp,
    val cardCornerRadius: Dp = 16.dp,
    val cardElevation: Dp = 3.dp,

    // 按钮和图标
    val iconSizeSmall: Dp = 16.dp,
    val iconSizeMedium: Dp = 24.dp,
    val iconSizeLarge: Dp = 32.dp,
    val buttonHeight: Dp = 48.dp,
    val iconButtonSize: Dp = 40.dp,

    // 文本相关
    val minTouchTarget: Dp = 44.dp,
    val searchBarHeight: Dp = 56.dp,

    // 屏幕边距
    val screenPadding: Dp = 16.dp,
    val contentMaxWidth: Dp = 840.dp, // Material Design 推荐的内容最大宽度

    // 剪贴板对话框相关
    val clipboardPreviewTextLength: Int = 100,
    val clipboardMaxPreviewImages: Int = 4,
    val clipboardSingleImageHeight: Dp = 120.dp,
    val clipboardGridImageHeight: Dp = 80.dp,
    val clipboardImageCornerRadius: Dp = 8.dp,
    val clipboardGridImageCornerRadius: Dp = 4.dp,
    val clipboardImageSpacing: Dp = 4.dp
)

/**
 * 紧凑型屏幕尺寸（手机竖屏）
 */
val CompactDimensions = Dimensions(
    spaceExtraSmall = 4.dp,
    spaceSmall = 8.dp,
    spaceMedium = 16.dp,
    spaceLarge = 24.dp,
    spaceExtraLarge = 32.dp,

    cardPadding = 16.dp,
    cardSpacing = 12.dp,
    cardCornerRadius = 16.dp,
    cardElevation = 3.dp,

    iconSizeSmall = 16.dp,
    iconSizeMedium = 24.dp,
    iconSizeLarge = 32.dp,
    buttonHeight = 48.dp,
    iconButtonSize = 40.dp,

    minTouchTarget = 44.dp,
    searchBarHeight = 56.dp,
    screenPadding = 16.dp,
    contentMaxWidth = 840.dp,

    clipboardPreviewTextLength = 100,
    clipboardMaxPreviewImages = 4,
    clipboardSingleImageHeight = 120.dp,
    clipboardGridImageHeight = 80.dp,
    clipboardImageCornerRadius = 8.dp,
    clipboardGridImageCornerRadius = 4.dp,
    clipboardImageSpacing = 4.dp
)

/**
 * 中等屏幕尺寸（平板或手机横屏）
 */
val MediumDimensions = Dimensions(
    spaceExtraSmall = 6.dp,
    spaceSmall = 12.dp,
    spaceMedium = 20.dp,
    spaceLarge = 28.dp,
    spaceExtraLarge = 36.dp,

    cardPadding = 20.dp,
    cardSpacing = 16.dp,
    cardCornerRadius = 20.dp,
    cardElevation = 4.dp,

    iconSizeSmall = 18.dp,
    iconSizeMedium = 28.dp,
    iconSizeLarge = 36.dp,
    buttonHeight = 52.dp,
    iconButtonSize = 44.dp,

    minTouchTarget = 48.dp,
    searchBarHeight = 60.dp,
    screenPadding = 24.dp,
    contentMaxWidth = 840.dp,

    clipboardPreviewTextLength = 150,
    clipboardMaxPreviewImages = 6,
    clipboardSingleImageHeight = 160.dp,
    clipboardGridImageHeight = 100.dp,
    clipboardImageCornerRadius = 12.dp,
    clipboardGridImageCornerRadius = 6.dp,
    clipboardImageSpacing = 6.dp
)

/**
 * 大屏幕尺寸（大平板或桌面）
 */
val ExpandedDimensions = Dimensions(
    spaceExtraSmall = 8.dp,
    spaceSmall = 16.dp,
    spaceMedium = 24.dp,
    spaceLarge = 32.dp,
    spaceExtraLarge = 48.dp,

    cardPadding = 24.dp,
    cardSpacing = 20.dp,
    cardCornerRadius = 24.dp,
    cardElevation = 6.dp,

    iconSizeSmall = 20.dp,
    iconSizeMedium = 32.dp,
    iconSizeLarge = 40.dp,
    buttonHeight = 56.dp,
    iconButtonSize = 48.dp,

    minTouchTarget = 52.dp,
    searchBarHeight = 64.dp,
    screenPadding = 32.dp,
    contentMaxWidth = 1200.dp,

    clipboardPreviewTextLength = 200,
    clipboardMaxPreviewImages = 8,
    clipboardSingleImageHeight = 200.dp,
    clipboardGridImageHeight = 120.dp,
    clipboardImageCornerRadius = 16.dp,
    clipboardGridImageCornerRadius = 8.dp,
    clipboardImageSpacing = 8.dp
)

/**
 * 提供当前尺寸的 CompositionLocal
 */
val LocalDimensions = compositionLocalOf { CompactDimensions }

/**
 * 根据屏幕大小自动选择合适的尺寸
 */
@Composable
fun ProvideDimensions(
    content: @Composable () -> Unit
) {
    val configuration = LocalConfiguration.current
    val screenWidth = configuration.screenWidthDp.dp

    val dimensions = remember(screenWidth) {
        when {
            screenWidth >= 840.dp -> ExpandedDimensions
            screenWidth >= 600.dp -> MediumDimensions
            else -> CompactDimensions
        }
    }

    CompositionLocalProvider(LocalDimensions provides dimensions) {
        content()
    }
}

/**
 * 便利函数：获取当前尺寸
 */
object AppDimensions {
    val current: Dimensions
        @Composable get() = LocalDimensions.current
}