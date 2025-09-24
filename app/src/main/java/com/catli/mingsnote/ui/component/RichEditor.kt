package com.catli.mingsnote.ui.component

import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

@Composable
fun RichEditor(
    content: String,
    onContentChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    onEditorReady: (SpanRichEditText) -> Unit = {}
) {
    val lifecycleOwner = LocalLifecycleOwner.current

    // 创建由 Compose 管理的协程作用域，用于图片加载
    val imageLoadingScope = remember {
        CoroutineScope(Dispatchers.IO + SupervisorJob())
    }

    // 使用 remember 来避免不必要的重组和回调重建
    val stableOnContentChange = remember(onContentChange) { onContentChange }
    val stableOnEditorReady = remember(onEditorReady) { onEditorReady }

    // 记住编辑器实例，避免重复创建
    var editorInstance by remember { mutableStateOf<SpanRichEditText?>(null) }

    // 生命周期观察者，用于清理资源
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    // 暂停时清理焦点，避免内存泄漏
                    editorInstance?.clearFocus()
                }
                Lifecycle.Event.ON_DESTROY -> {
                    // 销毁时清理监听器
                    editorInstance?.removeContentListener()
                }
                else -> { /* 其他事件暂不处理 */ }
            }
        }

        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            editorInstance?.removeContentListener()
            // 取消协程作用域，确保所有图片加载任务被清理
            imageLoadingScope.cancel()
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx: Context ->
            SpanRichEditText(ctx).apply {
                // 配置编辑器样式和行为
                setupEditor()

                // 设置 Compose 管理的协程作用域
                setImageLoadingScope(imageLoadingScope)

                // 设置初始内容
                setFromContent(content)

                // 配置初始状态
                post {
                    setSelection(0)
                    scrollTo(0, 0)
                }

                // 设置内容变化监听器
                addContentChangedListener { value ->
                    stableOnContentChange(value)
                }

                // 保存实例引用
                editorInstance = this

                // 通知外部编辑器已准备就绪
                stableOnEditorReady(this)
            }
        },
        update = { editor ->
            // 使用更高效的状态同步策略，带有更新序列防护
            val currentContent = editor.toContentString()
            if (currentContent != content) {
                // 避免循环更新
                if (!editor.isCurrentlyUpdating()) {
                    editor.setFromContent(content)
                }
            }
        }
    )
}

/**
 * 配置编辑器的通用样式和行为
 */
private fun SpanRichEditText.setupEditor() {
    // 匹配 Compose 文本样式并禁用额外字体填充
    setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, RichEditorConstants.DEFAULT_TEXT_SIZE_SP)
    includeFontPadding = false

    // 左对齐内容，光标保持在文本基线上
    gravity = android.view.Gravity.TOP or android.view.Gravity.START
    textAlignment = android.view.View.TEXT_ALIGNMENT_TEXT_START

    // 配置多行文本
    setHorizontallyScrolling(false)
    isSingleLine = false
}