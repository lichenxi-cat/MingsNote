package com.catli.mingsnote.ui.component

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.graphics.Paint
import android.net.Uri
import android.text.Editable
import android.text.Spannable
import android.text.TextWatcher
import android.text.style.DynamicDrawableSpan
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import androidx.appcompat.widget.AppCompatEditText
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.UUID

/**
 * 简化的富文本编辑器，支持插入图片作为内联元素
 * 并可以序列化为字符串，格式如 [[IMAGE:/path/to/file]]
 */
class SpanRichEditText @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : AppCompatEditText(context, attrs) {

    companion object {
        private const val TAG = "SpanRichEditText"
        private const val IMAGE_MARKER_PREFIX = "[[IMAGE:"
        private const val IMAGE_MARKER_SUFFIX = "]]"
        private const val OBJECT_REPLACEMENT_CHAR = '\uFFFC'

        // 时间相关常量
        private const val SCROLL_DETECTION_THRESHOLD_MS = 100L
        private const val SCROLL_RESET_DELAY_MS = 100L

        // 图片显示相关常量
        private const val IMAGE_WIDTH_RATIO = 0.85f
    }

    private class PathImageSpan(val path: String, drawable: BitmapDrawable) :
        DynamicDrawableSpan(ALIGN_BOTTOM) {
        private val wrapped = drawable
        override fun getDrawable() = wrapped
    }

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        isClickable = true
        isLongClickable = true
        isCursorVisible = true
        setTextIsSelectable(false)
        // 匹配 Compose 文本样式
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        setLineSpacing(0f, 1.0f)
        includeFontPadding = false
        // 左对齐内容，光标保持在文本基线上
        gravity = Gravity.TOP or Gravity.START
        textAlignment = TEXT_ALIGNMENT_TEXT_START
        setHorizontallyScrolling(false)
        isSingleLine = false
        setOnClickListener {
            if (!isFocused) requestFocus()
        }

    }

    private var adjustingSelection = false
    private var allowAutoScrollForTyping = false
    private var isProgrammaticChange = false
    private var isScrolling = false
    private var lastTouchTime = 0L
    private var lastCursorPosition = -1

    override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
        when (event.action) {
            android.view.MotionEvent.ACTION_DOWN -> {
                lastTouchTime = System.currentTimeMillis()
                isScrolling = false
            }
            android.view.MotionEvent.ACTION_MOVE -> {
                // 如果移动距离较大，认为是滚动
                val deltaTime = System.currentTimeMillis() - lastTouchTime
                if (deltaTime > SCROLL_DETECTION_THRESHOLD_MS) { // 移动认为是滚动
                    isScrolling = true
                }
            }
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                // 延迟重置滚动状态，避免滚动结束瞬间的选择变化
                postDelayed({ isScrolling = false }, SCROLL_RESET_DELAY_MS)
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        if (adjustingSelection || isScrolling) {
            super.onSelectionChanged(selStart, selEnd)
            return
        }
        val editable = editableText
        if (editable != null && selStart == selEnd && selStart <= editable.length) {
            // 1) If cursor is directly inside an image span, move it out
            if (selStart < editable.length) {
                val currentSpans = editable.getSpans(selStart, selStart, PathImageSpan::class.java)
                if (currentSpans.isNotEmpty()) {
                    val targetPos = (selStart + 1).coerceAtMost(editable.length)
                    adjustingSelection = true
                    setSelection(targetPos)
                    adjustingSelection = false
                    lastCursorPosition = targetPos
                    return
                }
            }

            // 2) Check for cross-line movement
            if (lastCursorPosition != -1) {
                val layout = layout
                if (layout != null && selStart >= 0) {
                    if (selStart < lastCursorPosition) {
                        // 向左移动

                        // 情况A：检查是否在行首且上一行有图片
                        val line = layout.getLineForOffset(selStart)
                        val lineStart = layout.getLineStart(line)

                        if (selStart == lineStart && line > 0) {
                            val prevLine = line - 1
                            val prevLineStart = layout.getLineStart(prevLine)
                            val prevLineEnd = layout.getLineEnd(prevLine)

                            val spans = editable.getSpans(prevLineStart, prevLineEnd, PathImageSpan::class.java)
                            if (spans.isNotEmpty()) {
                                val spanEnd = editable.getSpanEnd(spans[0])
                                adjustingSelection = true
                                setSelection(spanEnd.coerceAtMost(editable.length))
                                adjustingSelection = false
                                lastCursorPosition = spanEnd
                                return
                            }
                        }

                        // 情况B：检查光标是否在图片后且向左移动
                        val spans = editable.getSpans(selStart, selStart, PathImageSpan::class.java)
                        if (spans.isEmpty() && selStart > 0) {
                            val prevSpans = editable.getSpans(selStart - 1, selStart, PathImageSpan::class.java)
                            if (prevSpans.isNotEmpty()) {
                                // 我们在图片后，移动到图片前
                                val spanStart = editable.getSpanStart(prevSpans[0])
                                adjustingSelection = true
                                setSelection(spanStart.coerceAtLeast(0))
                                adjustingSelection = false
                                lastCursorPosition = spanStart
                                return
                            }
                        }
                    }
                }
            }


            lastCursorPosition = selStart
        }
        super.onSelectionChanged(selStart, selEnd)
    }

    override fun bringPointIntoView(offset: Int): Boolean {
        // 仅在“输入导致的文本变化”期间允许自动滚动到光标；其他场景一律禁止
        return if (allowAutoScrollForTyping) {
            allowAutoScrollForTyping = false
            super.bringPointIntoView(offset)
        } else {
            false
        }
    }

    override fun requestRectangleOnScreen(rect: android.graphics.Rect): Boolean {
        // 禁止 TextView 尝试滚动父视图来显示光标区域
        return false
    }

    override fun onTextChanged(text: CharSequence?, start: Int, lengthBefore: Int, lengthAfter: Int) {
        // 非编程性改动（即用户输入/IME输入）时，允许一次性自动滚动以跟随光标
        if (!isProgrammaticChange && (lengthBefore != 0 || lengthAfter != 0)) {
            allowAutoScrollForTyping = true
        }
        super.onTextChanged(text, start, lengthBefore, lengthAfter)
    }

    fun setFromContent(content: String) {
        isProgrammaticChange = true
        val editable = editableText
        editable?.clear()
        if (content.isEmpty()) return

        var index = 0
        val regex = Regex("\\[\\[IMAGE:([^\\]]+)\\]\\]")
        regex.findAll(content).forEach { m ->
            if (m.range.first > index) {
                editable?.append(content.substring(index, m.range.first))
            }
            val path = m.groupValues[1]
            insertImageAtCursor(path)
            index = m.range.last + 1
        }
        if (index < content.length) {
            editable?.append(content.substring(index))
        }
        isProgrammaticChange = false
    }

    fun toContentString(): String {
        val editable = editableText ?: return ""
        val text = editable.toString()
        if (!text.contains(OBJECT_REPLACEMENT_CHAR)) return text

        val builder = StringBuilder()
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (ch == OBJECT_REPLACEMENT_CHAR) {
                val spans = editable.getSpans(i, i + 1, PathImageSpan::class.java)
                val span = spans.firstOrNull()
                if (span != null) {
                    builder.append(IMAGE_MARKER_PREFIX)
                        .append(span.path)
                        .append(IMAGE_MARKER_SUFFIX)
                }
                i++
            } else {
                builder.append(ch)
                i++
            }
        }
        return builder.toString()
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }

    fun insertImageAtCursor(path: String) {
        val file = File(path)
        if (!file.exists()) return
        val bm = decodeScaledBitmap(file) ?: return
        val drawable = BitmapDrawable(resources, bm)
        // set bounds to display
        val maxWidth = width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val targetWidth = (maxWidth * IMAGE_WIDTH_RATIO).toInt()
        val ratio = bm.height.toFloat() / bm.width.toFloat()
        val targetHeight = (targetWidth * ratio).toInt()
        drawable.setBounds(0, 0, targetWidth, targetHeight)

        val span = PathImageSpan(path, drawable)
        val editable = editableText ?: return

        var insertPos = selectionStart.coerceAtLeast(0)

        // 确保图片从新行开始
        if (insertPos > 0 && editable[insertPos - 1] != '\n') {
            editable.insert(insertPos, "\n")
            insertPos += 1
        }

        // 为图片插入替换字符
        editable.insert(insertPos, OBJECT_REPLACEMENT_CHAR.toString())
        editable.setSpan(span, insertPos, insertPos + 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)

        // 不强制插入图片后的换行；只把光标放在图片之后（用户若回车则换到下一行）
        setSelection((insertPos + 1).coerceAtMost(editable.length))
    }


    private fun decodeScaledBitmap(file: File): Bitmap? {
        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, opts)
            val maxW = (resources.displayMetrics.widthPixels * IMAGE_WIDTH_RATIO).toInt()
            var inSample = 1
            while ((opts.outWidth / inSample) > maxW) inSample *= 2
            val real = BitmapFactory.Options().apply { inSampleSize = inSample }
            BitmapFactory.decodeFile(file.absolutePath, real)
        } catch (e: OutOfMemoryError) {
            android.util.Log.e(TAG, "Out of memory when decoding image: ${file.absolutePath}", e)
            null
        } catch (e: Exception) {
            android.util.Log.e(TAG, "Failed to decode image: ${file.absolutePath}", e)
            null
        }
    }


    override fun onTextContextMenuItem(id: Int): Boolean {
        if (id == android.R.id.paste) {
            if (handlePasteImageIfAny()) return true
        }
        return super.onTextContextMenuItem(id)
    }


    private fun handlePasteImageIfAny(): Boolean {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
        val clip = cm.primaryClip ?: return false
        for (i in 0 until clip.itemCount) {
            val item = clip.getItemAt(i)
            val uri: Uri? = item.uri
            if (uri != null) {
                val desc = clip.description
                val isImage = desc?.hasMimeType(ClipDescription.MIMETYPE_TEXT_URILIST) == true ||
                    (context.contentResolver.getType(uri)?.startsWith("image/") == true)
                if (isImage) {
                    val saved = saveUriToInternal(uri) ?: continue
                    insertImageAtCursor(saved)
                    return true
                }
            }
            // 尝试从粘贴文本中解析本地文件路径
            val text = item.coerceToText(context)?.toString()
            if (!text.isNullOrBlank()) {
                val file = File(text)
                if (file.exists() && (text.endsWith(".png", true) || text.endsWith(".jpg", true) || text.endsWith(".jpeg", true) || text.endsWith(".webp", true))) {
                    insertImageAtCursor(file.absolutePath)
                    return true
                }
            }
        }
        return false
    }

    fun insertImageFromUri(uri: Uri) {
        try {
            val saved = saveUriToInternal(uri)
            if (saved != null) {
                insertImageAtCursor(saved)
            }
        } catch (e: Exception) {
            android.util.Log.e(TAG, "Failed to insert image from URI: ${e.message}", e)
        }
    }

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent?): Boolean {
        if (keyCode == android.view.KeyEvent.KEYCODE_DEL) {
            if (deleteAdjacentImage()) return true
        }
        // 处理左箭头导航，覆盖硬件按键和部分软键盘
        if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT) {
            val e = editableText
            val cursor = selectionStart.coerceAtLeast(0)
            if (e != null && cursor > 0) {
                // 情况1：检查是否在图片后
                val spans = e.getSpans(cursor - 1, cursor, PathImageSpan::class.java)
                if (spans.isNotEmpty()) {
                    // 移动到图片前
                    val spanStart = e.getSpanStart(spans[0])
                    setSelection(spanStart.coerceAtLeast(0))
                    return true
                }

                // 情况2：检查上一个字符是否是换行且之前有图片
                if (e[cursor - 1] == '\n') {
                    val prevSpans = e.getSpans((cursor - 2).coerceAtLeast(0), cursor - 1, PathImageSpan::class.java)
                    if (prevSpans.isNotEmpty()) {
                        setSelection(e.getSpanEnd(prevSpans[0]).coerceAtMost(e.length))
                        return true
                    }
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyPreIme(keyCode: Int, event: android.view.KeyEvent?): Boolean {
        // 尝试在键盘事件到达IME之前拦截更多事件
        if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT && event?.action == android.view.KeyEvent.ACTION_DOWN) {
            return onKeyDown(keyCode, event)
        }
        return super.onKeyPreIme(keyCode, event)
    }

    private fun deleteAdjacentImage(): Boolean {
        val e = editableText ?: return false
        var cursor = selectionStart.coerceAtLeast(0)
        if (cursor > e.length) cursor = e.length
        // 在图片后的换行处
        if (cursor > 0 && e[cursor - 1] == '\n') {
            val spans = e.getSpans((cursor - 2).coerceAtLeast(0), cursor - 1, PathImageSpan::class.java)
            if (spans.isNotEmpty()) {
                val span = spans[0]
                var start = e.getSpanStart(span)
                var end = e.getSpanEnd(span)
                // 移除单个末尾换行
                if (end < e.length && e[end] == '\n') e.delete(end, end + 1)
                // 如果存在，移除前导换行
                if (start > 0 && e[start - 1] == '\n') { e.delete(start - 1, start); start -= 1; end -= 1 }
                e.removeSpan(span)
                e.delete(start, end)
                setSelection(start.coerceAtMost(e.length))
                return true
            }
        }
        // 直接在对象替换字符上
        if (cursor > 0) {
            val spans = e.getSpans(cursor - 1, cursor, PathImageSpan::class.java)
            if (spans.isNotEmpty()) {
                val span = spans[0]
                var start = e.getSpanStart(span)
                var end = e.getSpanEnd(span)
                if (end < e.length && e[end] == '\n') e.delete(end, end + 1)
                if (start > 0 && e[start - 1] == '\n') { e.delete(start - 1, start); start -= 1; end -= 1 }
                e.removeSpan(span)
                e.delete(start, end)
                setSelection(start.coerceAtMost(e.length))
                return true
            }
        }
        return false
    }

    private fun saveUriToInternal(uri: Uri): String? {
        return try {
            val dir = File(context.filesDir, "images").apply { if (!exists()) mkdirs() }
            val file = File(dir, "img_${UUID.randomUUID()}.jpg")
            context.contentResolver.openInputStream(uri).use { input ->
                if (input != null) copyToFile(input, file)
            }
            file.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    private fun copyToFile(input: InputStream, outFile: File) {
        FileOutputStream(outFile).use { out ->
            val buf = ByteArray(8 * 1024)
            while (true) {
                val len = input.read(buf)
                if (len == -1) break
                out.write(buf, 0, len)
            }
        }
    }

    fun addContentChangedListener(onChange: (String) -> Unit) {
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                onChange(toContentString())
            }
        })
    }
}


