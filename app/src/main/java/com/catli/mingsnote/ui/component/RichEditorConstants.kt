package com.catli.mingsnote.ui.component

/**
 * 富文本编辑器核心常量
 * 仅包含真正需要复用的常量
 */
internal object RichEditorConstants {
    // 基础常量
    const val MAX_CACHE_SIZE = 20
    const val IMAGE_WIDTH_RATIO = 0.85f
    const val DEFAULT_TEXT_SIZE_SP = 16f

    // 时间常量
    const val SCROLL_DETECTION_THRESHOLD_MS = 100L
    const val SCROLL_RESET_DELAY_MS = 100L

    // 文本标记
    const val IMAGE_MARKER_PREFIX = "[[IMAGE:"
    const val IMAGE_MARKER_SUFFIX = "]]"
    const val OBJECT_REPLACEMENT_CHAR = '\uFFFC'
}