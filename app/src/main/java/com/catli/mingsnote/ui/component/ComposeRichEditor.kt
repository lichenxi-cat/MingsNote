package com.catli.mingsnote.ui.component

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

@Composable
fun ComposeRichEditor(
    content: String,
    onContentChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    onEditorReady: (SpanRichEditText) -> Unit = {}
) {
    val settingProgrammatically = remember { mutableListOf(false) }
    AndroidView(
        modifier = modifier,
        factory = { ctx: Context ->
            SpanRichEditText(ctx).apply {
                setFromContent(content)
                // Start at top; don't auto-focus to avoid jumping to end
                post {
                    setSelection(0)
                    scrollTo(0, 0)
                }
                // Match Compose text style (16sp) and disable extra font padding
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 16f)
                includeFontPadding = false
                // left align content, keep cursor on text baseline
                gravity = android.view.Gravity.TOP or android.view.Gravity.START
                textAlignment = android.view.View.TEXT_ALIGNMENT_TEXT_START
                setHorizontallyScrolling(false)
                isSingleLine = false
                addContentChangedListener { value ->
                    if (!settingProgrammatically.first()) {
                        onContentChange(value)
                    }
                }
                onEditorReady(this)
            }
        },
        update = { editor ->
            val current = editor.toContentString()
            if (current != content) {
                settingProgrammatically[0] = true
                editor.setFromContent(content)
                settingProgrammatically[0] = false
            }
        }
    )
}