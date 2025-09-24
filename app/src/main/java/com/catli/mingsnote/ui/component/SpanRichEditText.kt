package com.catli.mingsnote.ui.component

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.SystemClock
import android.text.Editable
import android.text.Spannable
import android.text.TextWatcher
import android.text.style.DynamicDrawableSpan
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import androidx.appcompat.widget.AppCompatEditText
import com.catli.mingsnote.utils.BitmapDecoder
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.UUID
import kotlinx.coroutines.*
import android.util.LruCache
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.graphics.drawable.toDrawable
import androidx.core.graphics.createBitmap
import android.view.ViewConfiguration
import android.graphics.drawable.Drawable
import android.view.textclassifier.TextClassifier
import kotlin.math.abs
import com.catli.mingsnote.BuildConfig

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
        private const val PLACEHOLDER_COLOR = 0xFF_E0_E0_E0.toInt()
    }

    // 内存感知的 LRU 图片缓存（按 KB 计量），避免手动 recycle 引发崩溃
    private val bitmapCache: LruCache<String, Bitmap> = object : LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 1024L).toInt() / 8
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }

    // 协程作用域，由外部 Compose 层管理生命周期
    private var imageLoadingScope: CoroutineScope? = null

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
        // 启用内部滚动相关的视觉与行为
        isVerticalScrollBarEnabled = true
        overScrollMode = OVER_SCROLL_IF_CONTENT_SCROLLS
        setOnClickListener {
            if (!isFocused) requestFocus()
        }

        // 监听窗口 Insets，缓存 IME 高度，避免在某些设备上 rootInsets 为 null 或延迟更新
        ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            val imeInsets = insets.getInsets(WindowInsetsCompat.Type.ime())
            val nowVisible = insets.isVisible(WindowInsetsCompat.Type.ime())
            lastImeBottomInset = imeInsets.bottom
            // 根据键盘可见性，动态增加底部内边距，允许用户继续滚动到键盘之上
            updateBottomPaddingForIme(nowVisible, lastImeBottomInset)
            if (nowVisible != lastImeVisible) {
                // 键盘刚变为可见，确保当前光标行滚到可见
                post {
                    val target = selectionStart.coerceAtLeast(0)
                    ensureCaretVisible(target)
                    // 同时根据可见区域隐藏/显示光标，避免“键盘上方悬浮光标”
                    updateCursorVisibilityForVisibleArea()
                }
            }
            lastImeVisible = nowVisible
            insets
        }

        // 默认仅关闭 Smart Selection（保留基本复制/粘贴 ActionMode），避免厂商定制路径问题
        try {
            this.setTextClassifier(TextClassifier.NO_OP)
        } catch (e: SecurityException) {
            android.util.Log.w(TAG, "No permission to set TextClassifier", e)
        } catch (e: Exception) {
            android.util.Log.w(TAG, "Failed to disable Smart Selection", e)
        }

        // 保留完整的ActionMode功能，包括复制粘贴
        // MIUI系统可能出现FloatingActionMode异常，但这不影响用户使用复制粘贴功能

    }

    private var adjustingSelection = false
    private var allowAutoScrollForTyping = false
    private var isProgrammaticChange = false
    private var isInsertingImage = false
    private var isLoadingContent = false
    private var pendingImageLoads = 0
    private var isScrolling = false
    private var lastTouchTime = 0L
    private var lastCursorPosition = -1
    private var allowAutoScrollNext = false
    private var lastEnsuredVisibleOffset = -1
    private var lastEnsureTimestamp = 0L
    private var lastImeBottomInset = 0
    private var lastImeVisible = false
    private val touchSlop: Int = ViewConfiguration.get(context).scaledTouchSlop
    private var downX: Float = 0f
    private var downY: Float = 0f
    private var initialSelectionOnDown: Int = -1
    private val basePaddingLeft = paddingLeft
    private val basePaddingTop = paddingTop
    private val basePaddingRight = paddingRight
    private val basePaddingBottom = paddingBottom

    private fun updateBottomPaddingForIme(visible: Boolean, imeBottom: Int) {
        val extraGapPx = 0
        val targetBottom = basePaddingBottom + if (visible) imeBottom + extraGapPx else 0
        if (paddingBottom != targetBottom) {
            setPadding(basePaddingLeft, basePaddingTop, basePaddingRight, targetBottom)
        }
    }

    private fun updateCursorVisibilityForVisibleArea() {
        val layoutRef = layout ?: return
        val caret = selectionStart.coerceAtLeast(0)
        if (caret > (editableText?.length ?: 0)) return
        val line = layoutRef.getLineForOffset(caret)
        val top = layoutRef.getLineTop(line)
        val bottom = layoutRef.getLineBottom(line)
        val lineHeight = (bottom - top).coerceAtLeast(1)
        val visibleTop = scrollY
        // 直接依据当前 paddingBottom 推导可视底边，避免与 IME 高度重复计算
        val dynamicBottomInset = (paddingBottom - basePaddingBottom).coerceAtLeast(0)
        val visibleBottom = scrollY + height - dynamicBottomInset
        // 计算遮挡比例（底部/顶部），按比例渐隐光标
        val overlapBottomPx = (bottom - visibleBottom).coerceAtLeast(0)
        val overlapTopPx = (visibleTop - top).coerceAtLeast(0)
        val overlapBottomFraction = (overlapBottomPx.toFloat() / lineHeight.toFloat()).coerceIn(0f, 1f)
        val overlapTopFraction = (overlapTopPx.toFloat() / lineHeight.toFloat()).coerceIn(0f, 1f)
        val overlapFraction = kotlin.math.max(overlapBottomFraction, overlapTopFraction)
        if (overlapFraction >= 1f) {
            setCursorAlpha(0)
            if (isCursorVisible) isCursorVisible = false
        } else {
            val targetAlpha = (255f * (1f - overlapFraction)).toInt().coerceIn(0, 255)
            setCursorAlpha(targetAlpha)
            if (!isCursorVisible) isCursorVisible = true
        }
    }

    // 通过反射调整系统光标 Drawable 的 alpha；失败则忽略
    private var cursorAlphaInitTried = false
    private var editorObj: Any? = null
    private var cursorDrawableField: java.lang.reflect.Field? = null

    @Suppress("DiscouragedPrivateApi", "PrivateApi")
    private fun ensureCursorReflectionReady() {
        if (cursorAlphaInitTried) return
        cursorAlphaInitTried = true
        try {
            val editorField = android.widget.TextView::class.java.getDeclaredField("mEditor").apply { isAccessible = true }
            editorObj = editorField.get(this)
            val cField = editorObj?.javaClass?.getDeclaredField("mCursorDrawable")
            cField?.isAccessible = true
            cursorDrawableField = cField
        } catch (_: Throwable) {
            editorObj = null
            cursorDrawableField = null
        }
    }

    private fun setCursorAlpha(alpha: Int) {
        try {
            ensureCursorReflectionReady()
            val field = cursorDrawableField ?: return
            val editor = editorObj ?: return
            val drawables = field.get(editor) as? Array<*>
            if (drawables != null) {
                for (i in drawables.indices) {
                    val d = drawables[i] as? Drawable ?: continue
                    d.alpha = alpha
                }
                invalidate()
            }
        } catch (e: ReflectiveOperationException) {
            android.util.Log.d(TAG, "Reflection failed for cursor alpha adjustment", e)
        } catch (e: SecurityException) {
            android.util.Log.w(TAG, "No permission for cursor alpha adjustment", e)
        } catch (e: Exception) {
            android.util.Log.w(TAG, "Unexpected error adjusting cursor alpha", e)
        }
    }

    /**
     * 检查当前是否正在进行程序化内容更新
     * 用于避免 AndroidView update 时的循环更新
     */
    fun isCurrentlyUpdating(): Boolean = isProgrammaticChange

    /**
     * 强制刷新文本布局，解决图片插入后文字重叠的问题
     * 通过重新设置文本内容强制EditText重新计算布局
     */
    private fun forceLayoutRefresh() {
        val editable = editableText
        if (editable != null) {
            val currentSelection = selectionStart

            // 临时标记为程序化更新，避免触发监听器
            val wasUpdating = isProgrammaticChange
            isProgrammaticChange = true
            try {
                // 强制重新设置相同的文本，触发完整的布局重计算
                setText(editable, BufferType.EDITABLE)
                // 恢复光标位置
                setSelection(currentSelection.coerceAtMost(editableText?.length ?: 0))
            } finally {
                isProgrammaticChange = wasUpdating
            }
        }
    }

    /**
     * 设置图片加载协程作用域，由 Compose 层管理生命周期
     * @param scope 协程作用域，应使用 rememberCoroutineScope() 创建
     */
    fun setImageLoadingScope(scope: CoroutineScope) {
        this.imageLoadingScope = scope
    }

    /**
     * 获取缓存的 bitmap
     * @param path 图片路径
     * @return 有效的 bitmap 或 null
     */
    private fun getCachedBitmap(path: String): Bitmap? = bitmapCache.get(path)

    /**
     * 设置缓存 bitmap
     * @param path 图片路径
     * @param bitmap 要缓存的 bitmap
     */
    private fun setCachedBitmap(path: String, bitmap: Bitmap) {
        bitmapCache.put(path, bitmap)
    }

    override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
        when (event.action) {
            android.view.MotionEvent.ACTION_DOWN -> {
                lastTouchTime = System.currentTimeMillis()
                isScrolling = false
                downX = event.x
                downY = event.y
                // 在手势开始时禁用任何自动跟随光标的滚动
                allowAutoScrollForTyping = false
                allowAutoScrollNext = false
                initialSelectionOnDown = selectionStart.coerceAtLeast(0)
                val handled = super.onTouchEvent(event)
                // 冻结光标：按下时不改变光标位置
                if (selectionStart != initialSelectionOnDown) {
                    adjustingSelection = true
                    setSelection(initialSelectionOnDown)
                    adjustingSelection = false
                }
                return handled
            }
            android.view.MotionEvent.ACTION_MOVE -> {
                val dx = abs(event.x - downX)
                val dy = abs(event.y - downY)
                if (dx > touchSlop || dy > touchSlop) {
                    isScrolling = true
                }
                val handled = super.onTouchEvent(event) // 让内部滚动生效
                if (isScrolling) {
                    // 滚动过程中保持光标不变
                    if (initialSelectionOnDown >= 0 && selectionStart != initialSelectionOnDown) {
                        adjustingSelection = true
                        setSelection(initialSelectionOnDown)
                        adjustingSelection = false
                    }
                // 同步更新光标可见性（若超出可视区域则隐藏）
                updateCursorVisibilityForVisibleArea()
                }
                return handled
            }
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                val handled = super.onTouchEvent(event)
                if (isScrolling) {
                    // 结束滚动，不改变光标
                    if (initialSelectionOnDown >= 0 && selectionStart != initialSelectionOnDown) {
                        adjustingSelection = true
                        setSelection(initialSelectionOnDown)
                        adjustingSelection = false
                    }
                    updateCursorVisibilityForVisibleArea()
                } else {
                    // 这是一次点击，允许系统把光标落在点击处
                    // 单击后手动确保可见，但仍不触发父级滚动
                    val target = selectionStart.coerceAtLeast(0)
                    post { ensureCaretVisible(target) }
                    performClick()
                }
                // 延迟重置滚动状态，避免滚动结束瞬间的选择变化
                postDelayed({ isScrolling = false }, RichEditorConstants.SCROLL_RESET_DELAY_MS)
                // 完整手势结束后，不开启自动滚动标志，避免下一帧又把光标拉回
                allowAutoScrollNext = false
                allowAutoScrollForTyping = false
                return handled
            }
        }
        return super.onTouchEvent(event)
    }

    

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        if (adjustingSelection || isScrolling) {
            super.onSelectionChanged(selStart, selEnd)
            return
        }

        // 确保lastCursorPosition始终反映实际状态
        val shouldUpdateLastPosition = selStart == selEnd && selStart >= 0

        // 用于记录特殊情况下的最终光标位置
        var finalCursorPosition = selStart

        val editable = editableText
        if (editable != null && selStart == selEnd && selStart <= editable.length) {
            // 1) If cursor is directly inside an image span, move it out
            if (selStart < editable.length) {
                val currentSpans = editable.getSpans(selStart, selStart, PathImageSpan::class.java)
                if (currentSpans.isNotEmpty()) {
                    val targetPos = (selStart + 1).coerceAtMost(editable.length)
                    finalCursorPosition = targetPos
                    adjustingSelection = true
                    setSelection(targetPos)
                    adjustingSelection = false
                    // 继续执行，让统一逻辑更新lastCursorPosition
                    allowAutoScrollNext = true
                }
            }

            // 2) Check for cross-line movement
            if (lastCursorPosition != -1) {
                val layout = layout
                if (layout != null && selStart >= 0) {
                    if (selStart < lastCursorPosition) {
                        // 向左移动

                        // 情况1：检查是否在行首且上一行有图片
                        val line = layout.getLineForOffset(selStart)
                        val lineStart = layout.getLineStart(line)

                        if (selStart == lineStart && line > 0) {
                            val prevLine = line - 1
                            val prevLineStart = layout.getLineStart(prevLine)
                            val prevLineEnd = layout.getLineEnd(prevLine)

                            val spans = editable.getSpans(prevLineStart, prevLineEnd, PathImageSpan::class.java)
                            if (spans.isNotEmpty()) {
                                val spanEnd = editable.getSpanEnd(spans[0])
                                finalCursorPosition = spanEnd
                                adjustingSelection = true
                                setSelection(spanEnd.coerceAtMost(editable.length))
                                adjustingSelection = false
                                // 继续执行，让统一逻辑更新lastCursorPosition
                                allowAutoScrollNext = true
                            }
                        }

                        // 情况2：检查光标是否在图片后且向左移动
                        val spans = editable.getSpans(selStart, selStart, PathImageSpan::class.java)
                        if (spans.isEmpty() && selStart > 0) {
                            val prevSpans = editable.getSpans(selStart - 1, selStart, PathImageSpan::class.java)
                            if (prevSpans.isNotEmpty()) {
                                // 我们在图片后，移动到图片前
                                val spanStart = editable.getSpanStart(prevSpans[0])
                                finalCursorPosition = spanStart
                                adjustingSelection = true
                                setSelection(spanStart.coerceAtLeast(0))
                                adjustingSelection = false
                                // 继续执行，让统一逻辑更新lastCursorPosition
                                allowAutoScrollNext = true
                            }
                        }

                    } else if (selStart > lastCursorPosition) {
                        // 向右移动：如果在图片内或图片之前，移动到图片之后
                        val spansHere = editable.getSpans(selStart, selStart, PathImageSpan::class.java)
                        if (spansHere.isNotEmpty()) {
                            val spanEnd = editable.getSpanEnd(spansHere[0])
                            finalCursorPosition = spanEnd
                            adjustingSelection = true
                            setSelection(spanEnd.coerceAtMost(editable.length))
                            adjustingSelection = false
                            allowAutoScrollNext = true
                        } else if (selStart < editable.length) {
                            val nextSpans = editable.getSpans(selStart, selStart + 1, PathImageSpan::class.java)
                            if (nextSpans.isNotEmpty()) {
                                val spanEnd = editable.getSpanEnd(nextSpans[0])
                                finalCursorPosition = spanEnd
                                adjustingSelection = true
                                setSelection(spanEnd.coerceAtMost(editable.length))
                                adjustingSelection = false
                                allowAutoScrollNext = true
                            }
                        }
                    }
                }
            }
        }

        // 确保lastCursorPosition始终反映实际的光标位置
        if (shouldUpdateLastPosition) {
            lastCursorPosition = finalCursorPosition
            // 仅当是键入/IME导致的移动且当前不是在用户滚动手势中，才尝试自动滚动
            if (!isProgrammaticChange && !isScrolling) {
                allowAutoScrollNext = true
                val target = finalCursorPosition

                // 同步尝试滚动一次，提升“跟手”感
                bringPointIntoView(target)

                // 限频兜底：避免在快速连续移动中重复计算与跳动
                val now = SystemClock.uptimeMillis()
                if (target != lastEnsuredVisibleOffset || (now - lastEnsureTimestamp) > 16L) {
                    lastEnsuredVisibleOffset = target
                    lastEnsureTimestamp = now
                    post {
                        ensureCaretVisible(target)
                    }
                }
            }
        }

        super.onSelectionChanged(selStart, selEnd)
    }

    private fun ensureCaretVisible(offset: Int) {
        val layout = layout ?: return
        if (offset < 0 || offset > (editableText?.length ?: 0)) return
        val line = layout.getLineForOffset(offset)
        val top = layout.getLineTop(line)
        val bottom = layout.getLineBottom(line)
        val visibleTop = scrollY
        // 使用当前 paddingBottom（已含 IME 高度与额外间距）计算可视底边，避免重复扣减
        val dynamicBottomInset = (paddingBottom - basePaddingBottom).coerceAtLeast(0)
        val visibleBottom = scrollY + height - dynamicBottomInset
        when {
            top < visibleTop -> scrollTo(scrollX, top)
            bottom > visibleBottom -> {
                val target = bottom - (height - dynamicBottomInset)
                scrollTo(scrollX, target.coerceAtLeast(0))
                // 再用动画帧兜底，提升在第三方输入法/动画期间的成功率
                post {
                    val again = layout.getLineBottom(layout.getLineForOffset(offset))
                    val vb = scrollY + height - dynamicBottomInset
                    if (again > vb) {
                        val t2 = again - (height - dynamicBottomInset)
                        scrollTo(scrollX, t2.coerceAtLeast(0))
                    }
                }
            }
        }
    }

    override fun bringPointIntoView(offset: Int): Boolean {
        // 仅在本控件内部滚动以保证光标可见，避免触发父布局/窗口整体上移
        return if (allowAutoScrollForTyping || allowAutoScrollNext) {
            allowAutoScrollForTyping = false
            allowAutoScrollNext = false
            ensureCaretVisible(offset)
            true
        } else {
            false
        }
    }

    override fun requestRectangleOnScreen(rect: android.graphics.Rect): Boolean {
        // 始终在本控件内部处理可见性，避免触发父视图或窗口的平移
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
        android.util.Log.d(TAG, "=== LOAD CONTENT DEBUG ====")
        android.util.Log.d(TAG, "setFromContent called with content length: ${content.length}")
        android.util.Log.d(TAG, "Content preview: '${content.take(200)}...'")
        android.util.Log.d(TAG, "Contains image markers: ${content.contains("[[IMAGE:")}")

        // 设置加载标志，防止TextWatcher干扰
        isProgrammaticChange = true
        isLoadingContent = true
        pendingImageLoads = 0
        try {
            val editable = editableText
            editable?.clear()
            if (content.isEmpty()) {
                android.util.Log.d(TAG, "Content is empty, returning")
                return
            }

            var index = 0
            val regex = Regex("\\[\\[IMAGE:([^]]+)]]")
            val matches = regex.findAll(content).toList()
            android.util.Log.d(TAG, "Found ${matches.size} image marker(s)")

            // 只统计实际存在的图片文件，避免计数器不一致
            val validMatches = matches.filter { match ->
                val path = match.groupValues[1]
                File(path).exists()
            }

            pendingImageLoads = validMatches.size
            android.util.Log.d(TAG, "Valid image files to load: $pendingImageLoads out of ${matches.size} total")

            // 预加载存在的图片到缓存（异步）
            validMatches.forEachIndexed { idx, match ->
                val path = match.groupValues[1]
                android.util.Log.d(TAG, "Valid image $idx: path='$path', range=${match.range}")
                preloadImageToCache(path)
            }

            // 处理不存在的图片（跳过它们但在文本中保持标记）
            val invalidMatches = matches - validMatches.toSet()
            if (invalidMatches.isNotEmpty()) {
                android.util.Log.w(TAG, "Skipping ${invalidMatches.size} missing image files")
            }

            // 同步构建文本内容（只处理存在的图片）
            validMatches.forEachIndexed { idx, m ->
                if (m.range.first > index) {
                    val textPart = content.substring(index, m.range.first)
                    android.util.Log.d(TAG, "Adding text part: '${textPart.take(50)}...' (length=${textPart.length})")
                    editable?.append(textPart)
                }
                val path = m.groupValues[1]
                android.util.Log.d(TAG, "Inserting valid image $idx at cursor position: ${editable?.length ?: 0}")
                insertImageAtCursorSync(path)
                android.util.Log.d(TAG, "After inserting image $idx, text length: ${editable?.length ?: 0}")
                index = m.range.last + 1
            }

            // 处理剩余文本（包含不存在图片的标记）
            if (index < content.length) {
                val remainingContent = content.substring(index)
                // 移除无效图片标记，只保留纯文本
                val cleanedContent = remainingContent.replace(Regex("\\[\\[IMAGE:[^]]+]]"), "")
                if (cleanedContent.isNotEmpty()) {
                    android.util.Log.d(TAG, "Adding cleaned remaining text: '${cleanedContent.take(50)}...' (length=${cleanedContent.length})")
                    editable?.append(cleanedContent)
                }
            }

            android.util.Log.d(TAG, "Final editor text length: ${editable?.length ?: 0}")
            android.util.Log.d(TAG, "Final editor has spans: ${editable?.getSpans(0, editable.length, PathImageSpan::class.java)?.size ?: 0}")
        } finally {
            // 如果没有图片需要加载，立即重置标志
            if (pendingImageLoads == 0) {
                isProgrammaticChange = false
                isLoadingContent = false
                android.util.Log.d(TAG, "No images to load, content loading completed immediately")
            } else {
                android.util.Log.d(TAG, "Waiting for $pendingImageLoads images to finish loading")
            }
            android.util.Log.d(TAG, "=== LOAD CONTENT DEBUG END ====")
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && w != oldw) {
            recalcAllImageSpanBounds()
        }
    }

    private fun preloadImageToCache(path: String) {
        val scope = imageLoadingScope
        if (scope == null) {
            android.util.Log.w(TAG, "No coroutine scope available for preloading: $path")
            onImageLoadComplete()
            return
        }

        scope.launch {
            try {
                if (bitmapCache.get(path) == null) {
                    // 添加超时保护，避免长时间阻塞
                    val bitmap = withTimeoutOrNull(5000L) {
                        decodeScaledBitmap(File(path))
                    }
                    if (bitmap != null) {
                        bitmapCache.put(path, bitmap)
                        android.util.Log.d(TAG, "Successfully preloaded image: $path")
                    } else {
                        android.util.Log.w(TAG, "Failed to decode image or timeout: $path")
                    }
                } else {
                    android.util.Log.d(TAG, "Image already cached: $path")
                }
            } catch (e: Exception) {
                android.util.Log.e(TAG, "Exception preloading image: $path", e)
            } finally {
                // 确保在主线程调用完成回调
                withContext(Dispatchers.Main) {
                    onImageLoadComplete()
                }
            }
        }
    }

    private fun insertImageAtCursorSync(path: String) {
        android.util.Log.d(TAG, "=== INSERT IMAGE SYNC DEBUG ===")
        android.util.Log.d(TAG, "insertImageAtCursorSync called with path: $path")

        val file = File(path)
        val fileExists = file.exists()
        android.util.Log.d(TAG, "Image file exists: $fileExists")
        android.util.Log.d(TAG, "File size: ${if (fileExists) file.length() else "N/A"} bytes")

        if (!fileExists) {
            android.util.Log.w(TAG, "Image file does not exist: $path")
            // 如果正在加载内容且文件不存在，需要更新计数器以避免卡死
            if (isLoadingContent) {
                android.util.Log.d(TAG, "Image file missing during content loading, updating counter")
                onImageLoadComplete()
            }
            return
        }

        val editable = editableText
        if (editable == null) {
            android.util.Log.w(TAG, "EditableText is null")
            // 如果正在加载内容且editable为null，需要更新计数器
            if (isLoadingContent) {
                android.util.Log.d(TAG, "EditableText null during content loading, updating counter")
                onImageLoadComplete()
            }
            return
        }

        var insertPos = selectionStart.coerceAtLeast(0)
        android.util.Log.d(TAG, "Initial cursor position: $insertPos")
        android.util.Log.d(TAG, "Text length before insertion: ${editable.length}")

        // 向左跳过当前行尾部的空格/制表，规避“看似新行但前面有空白”的情况
        while (insertPos > 0 && (editable[insertPos - 1] == ' ' || editable[insertPos - 1] == '\t')) {
            insertPos -= 1
        }

        // 若正好处于图片前面，将图片插入位置移到一个新行，避免与现有图片“贴身”导致操作失败
        if (insertPos < editable.length) {
            val nextSpans = editable.getSpans(insertPos, (insertPos + 1).coerceAtMost(editable.length), PathImageSpan::class.java)
            if (nextSpans.isNotEmpty()) {
                if (editable[insertPos] != '\n') editable.insert(insertPos, "\n")
                insertPos += 1
            }
        }

        // 确保图片从新行开始（允许连插多张图片：如果正处在行首但下一字符是换行，直接复用该空行）
        if (insertPos == 0 || editable[insertPos - 1] == '\n') {
            // 已位于新行，无需额外处理
        } else {
            editable.insert(insertPos, "\n")
            insertPos += 1
        }

        // 安全检查缓存，如果有就直接使用，否则用占位符
        val cachedBitmap = getCachedBitmap(path)
        if (cachedBitmap != null) {
            // 使用缓存的图片
            val maxWidth = width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
            val targetWidth = (maxWidth * RichEditorConstants.IMAGE_WIDTH_RATIO).toInt()
            val ratio = cachedBitmap.height.toFloat() / cachedBitmap.width.toFloat()
            val targetHeight = (targetWidth * ratio).toInt()

            val drawable = cachedBitmap.toDrawable(resources)
            drawable.setBounds(0, 0, targetWidth, targetHeight)

            editable.insert(insertPos, RichEditorConstants.OBJECT_REPLACEMENT_CHAR.toString())
            val span = PathImageSpan(path, drawable)
            editable.setSpan(span, insertPos, insertPos + 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSelection((insertPos + 1).coerceAtMost(editable.length))

            // 如果正在加载内容且图片直接来自缓存，需要更新计数器
            if (isLoadingContent) {
                android.util.Log.d(TAG, "Image loaded from cache during content loading")
                onImageLoadComplete()
            }
        } else {
            // 使用占位符，异步加载
            val maxWidth = width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
            val targetWidth = (maxWidth * RichEditorConstants.IMAGE_WIDTH_RATIO).toInt()
            val placeholderHeight = targetWidth / 3

            val placeholderBitmap = createBitmap(
                targetWidth, placeholderHeight, Bitmap.Config.RGB_565
            ).apply { eraseColor(PLACEHOLDER_COLOR) }
            val placeholderDrawable = placeholderBitmap.toDrawable(resources)
            placeholderDrawable.setBounds(0, 0, targetWidth, placeholderHeight)

            editable.insert(insertPos, RichEditorConstants.OBJECT_REPLACEMENT_CHAR.toString())
            val span = PathImageSpan(path, placeholderDrawable)
            editable.setSpan(span, insertPos, insertPos + 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSelection((insertPos + 1).coerceAtMost(editable.length))

            // 异步加载实际图片，传入加载完成回调
            android.util.Log.d(TAG, "Starting async image load for placeholder")
            loadImageAsync(path, span) { onImageLoadComplete() }
        }

        android.util.Log.d(TAG, "Text length after insertion: ${editable.length}")
        android.util.Log.d(TAG, "Number of image spans: ${editable.getSpans(0, editable.length, PathImageSpan::class.java).size}")
        android.util.Log.d(TAG, "=== INSERT IMAGE SYNC DEBUG END ===")
    }

    /**
     * 处理内容加载期间的图片加载完成
     */
    private fun onImageLoadComplete() {
        pendingImageLoads = (pendingImageLoads - 1).coerceAtLeast(0)
        android.util.Log.d(TAG, "Image load completed, remaining: $pendingImageLoads")

        // 所有图片加载完成后重置标志
        if (pendingImageLoads == 0 && isLoadingContent) {
            isLoadingContent = false
            isProgrammaticChange = false
            android.util.Log.d(TAG, "All images loaded, content loading completed")

            // 手动触发一次序列化以确保状态同步
            post {
                onContentChange?.invoke(toContentString())
            }
        }
    }

    fun toContentString(): String {
        val editable = editableText ?: return ""
        val text = editable.toString()

        android.util.Log.d(TAG, "=== CONTENT SERIALIZATION DEBUG ===")
        android.util.Log.d(TAG, "Raw text length: ${text.length}")
        val hasObjChar = text.contains(RichEditorConstants.OBJECT_REPLACEMENT_CHAR)
        android.util.Log.d(TAG, "Contains object replacement char: $hasObjChar")

        if (!hasObjChar) {
            android.util.Log.d(TAG, "No images to serialize, returning plain text")
            return text
        }

        // 查找所有的PathImageSpan
        val allSpans = editable.getSpans(0, editable.length, PathImageSpan::class.java)
        android.util.Log.d(TAG, "Found ${allSpans.size} PathImageSpan(s)")
        allSpans.forEachIndexed { index, span ->
            val start = editable.getSpanStart(span)
            val end = editable.getSpanEnd(span)
            android.util.Log.d(TAG, "Span $index: path='${span.path}', position=$start-$end")
        }

        val builder = StringBuilder()
        var imageCount = 0
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (ch == RichEditorConstants.OBJECT_REPLACEMENT_CHAR) {
                val spans = editable.getSpans(i, i + 1, PathImageSpan::class.java)
                val span = spans.firstOrNull()
                if (span != null) {
                    val marker = "${RichEditorConstants.IMAGE_MARKER_PREFIX}${span.path}${RichEditorConstants.IMAGE_MARKER_SUFFIX}"
                    builder.append(marker)
                    imageCount++
                    android.util.Log.d(TAG, "Serialized image $imageCount: $marker")
                } else {
                    android.util.Log.w(TAG, "Found object replacement char but no corresponding span at position $i")
                }
                i++
            } else {
                builder.append(ch)
                i++
            }
        }

        val result = builder.toString()
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()

        android.util.Log.d(TAG, "Final serialized content length: ${result.length}")
        android.util.Log.d(TAG, "Serialized $imageCount image(s)")
        android.util.Log.d(TAG, "Final content preview: '${result.take(200)}...'")
        android.util.Log.d(TAG, "=== CONTENT SERIALIZATION DEBUG END ===")

        return result
    }

    private fun insertImageAtCursorWithCallback(path: String, onComplete: (() -> Unit)? = null) {
        insertImageAtCursorInternal(path, onComplete)
    }

    fun insertImageAtCursor(path: String) {
        insertImageAtCursorInternal(path, null)
    }

    private fun insertImageAtCursorInternal(path: String, onComplete: (() -> Unit)? = null) {
        val file = File(path)
        if (!file.exists()) {
            android.util.Log.w(TAG, "Image file does not exist: $path")
            return
        }

        val editable = editableText
        if (editable == null) {
            android.util.Log.w(TAG, "EditableText is null, cannot insert image")
            return
        }

        // 设置标志防止TextWatcher竞争
        isInsertingImage = true
        android.util.Log.d(TAG, "Starting image insertion, TextWatcher paused")

        var insertPos = selectionStart.coerceAtLeast(0)

        // 调试日志：记录插入位置和上下文
        android.util.Log.d(TAG, "=== IMAGE INSERT DEBUG ===")
        android.util.Log.d(TAG, "Original cursor position: $insertPos")
        android.util.Log.d(TAG, "Text length: ${editable.length}")
        val contextStart = (insertPos - 10).coerceAtLeast(0)
        val contextEnd = (insertPos + 10).coerceAtMost(editable.length)
        val context = editable.substring(contextStart, contextEnd)
        android.util.Log.d(TAG, "Context around cursor: '${context.replace('\n', '↵')}'")
        android.util.Log.d(TAG, "Image path: $path")

        // 向左跳过当前行尾部的空格/制表，规避"看似新行但前面有空白"的情况
        val originalPos = insertPos
        while (insertPos > 0 && (editable[insertPos - 1] == ' ' || editable[insertPos - 1] == '\t')) {
            insertPos -= 1
        }
        if (insertPos != originalPos) {
            android.util.Log.d(TAG, "Adjusted position after skipping whitespace: $originalPos -> $insertPos")
        }

        // 若光标恰好在图片前面，先插入换行把图片"隔开"，再在新行插入
        if (insertPos < editable.length) {
            val nextSpans = editable.getSpans(insertPos, (insertPos + 1).coerceAtMost(editable.length), PathImageSpan::class.java)
            if (nextSpans.isNotEmpty()) {
                android.util.Log.d(TAG, "Found image span ahead, inserting newline")
                if (editable[insertPos] != '\n') editable.insert(insertPos, "\n")
                insertPos += 1
            }
        }

        // 确保图片从新行开始
        val needsNewline = insertPos != 0 && editable[insertPos - 1] != '\n'
        android.util.Log.d(TAG, "Position check - insertPos: $insertPos, needsNewline: $needsNewline")
        if (needsNewline) {
            android.util.Log.d(TAG, "Inserting newline before image")
            editable.insert(insertPos, "\n")
            insertPos += 1
        }
        android.util.Log.d(TAG, "Final insert position: $insertPos")

        // 先插入占位符
        editable.insert(insertPos, RichEditorConstants.OBJECT_REPLACEMENT_CHAR.toString())

        // 创建占位符 drawable
        val maxWidth = width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val targetWidth = (maxWidth * RichEditorConstants.IMAGE_WIDTH_RATIO).toInt()

        // 检查缓存，如果已经有图片就直接使用，避免不必要的异步操作
        val cachedBitmap = getCachedBitmap(path)
        if (cachedBitmap != null) {
            android.util.Log.d(TAG, "Using cached bitmap for immediate display")
            val ratio = cachedBitmap.height.toFloat() / cachedBitmap.width.toFloat()
            val targetHeight = (targetWidth * ratio).toInt()

            val drawable = cachedBitmap.toDrawable(resources)
            drawable.setBounds(0, 0, targetWidth, targetHeight)

            val span = PathImageSpan(path, drawable)
            editable.setSpan(span, insertPos, insertPos + 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)

            android.util.Log.d(TAG, "Created PathImageSpan with cached bitmap at position $insertPos-${insertPos + 1}")

            // 将光标放在图片之后
            val newCursorPos = (insertPos + 1).coerceAtMost(editable.length)
            setSelection(newCursorPos)

            // 直接调用回调，不需要异步加载
            completeImageInsertion(onComplete)
        } else {
            // 缓存中没有，使用占位符
            val placeholderHeight = targetWidth / 3 // 临时高度，实际图片加载后会更新

            val placeholderBitmap = createBitmap(
                targetWidth, placeholderHeight, Bitmap.Config.RGB_565
            ).apply { eraseColor(PLACEHOLDER_COLOR) }
            val placeholderDrawable = placeholderBitmap.toDrawable(resources)
            placeholderDrawable.setBounds(0, 0, targetWidth, placeholderHeight)

            val span = PathImageSpan(path, placeholderDrawable)
            editable.setSpan(span, insertPos, insertPos + 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)

            android.util.Log.d(TAG, "Created PathImageSpan with placeholder at position $insertPos-${insertPos + 1}")

            // 将光标放在图片之后
            val newCursorPos = (insertPos + 1).coerceAtMost(editable.length)
            setSelection(newCursorPos)
            android.util.Log.d(TAG, "Set cursor to position: $newCursorPos")

            // 异步加载实际图片（绑定 span 实例，不再依赖固定的插入位置）
            android.util.Log.d(TAG, "Starting async image load")
            loadImageAsync(path, span, onComplete)
        }
        android.util.Log.d(TAG, "Text after span insert: '${editable.toString().take(100)}...'")
        android.util.Log.d(TAG, "=== IMAGE INSERT DEBUG END ====")
    }

    /**
     * 统一处理图片插入完成逻辑，确保序列化在保存之前执行
     */
    private fun completeImageInsertion(onComplete: (() -> Unit)?) {
        // 重置标志
        isInsertingImage = false
        android.util.Log.d(TAG, "Image insertion completed, TextWatcher resumed")

        // 确保序列化在保存回调之前执行，使用post确保所有UI更新完成
        post {
            // 强制刷新布局，解决图片插入后文字重叠的问题
            forceLayoutRefresh()
            android.util.Log.d(TAG, "Layout refreshed after image insertion")

            val serializedContent = toContentString()
            android.util.Log.d(TAG, "=== SAVE FLOW DEBUG ====")
            android.util.Log.d(TAG, "Serialized content length: ${serializedContent.length}")
            android.util.Log.d(TAG, "Serialized content preview: '${serializedContent.take(200)}...'")
            android.util.Log.d(TAG, "Has image markers: ${serializedContent.contains("[[IMAGE:")}")

            // 手动触发序列化回调，因为刚才被跳过了
            onContentChange?.invoke(serializedContent)
            android.util.Log.d(TAG, "onContentChange callback invoked")

            // 序列化完成后再调用保存回调
            android.util.Log.d(TAG, "Calling completion callback for save operation")
            onComplete?.invoke()
            android.util.Log.d(TAG, "=== SAVE FLOW DEBUG END ====")
        }
    }

    private fun loadImageAsync(path: String, span: PathImageSpan, onComplete: (() -> Unit)? = null) {
        imageLoadingScope?.launch {
            try {
                // 检查是否在刚刚的同步检查中被缓存了（避免重复加载）
                var bitmap = getCachedBitmap(path)

                if (bitmap == null) {
                    // 缓存未命中，解码图片
                    android.util.Log.d(TAG, "Decoding image file: $path")
                    bitmap = BitmapDecoder.decodeFile(File(path),
                        (resources.displayMetrics.widthPixels * RichEditorConstants.IMAGE_WIDTH_RATIO).toInt())
                    if (bitmap != null) {
                        setCachedBitmap(path, bitmap)
                        android.util.Log.d(TAG, "Image decoded and cached: $path")
                    } else {
                        android.util.Log.w(TAG, "Failed to decode image: $path")
                    }
                } else {
                    android.util.Log.d(TAG, "Using cached image for async update: $path")
                }

                withContext(Dispatchers.Main) {
                    if (bitmap != null) {
                        val success = updateImageSpan(span, bitmap)
                        android.util.Log.d(TAG, "Image span update result: $success for $path")

                        // 完成图片插入
                        completeImageInsertion(onComplete)
                    } else {
                        // 图片加载失败，但仍然调用回调以保持UI状态一致
                        android.util.Log.w(TAG, "Image loading failed, but calling completion callback")
                        completeImageInsertion(onComplete)
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e(TAG, "Exception during async image loading: $path", e)
                // 异常情况也要调用回调以保持UI状态一致
                withContext(Dispatchers.Main) {
                    // 异常情况也要保持一致性
                    android.util.Log.e(TAG, "Image insertion exception, calling completion callback")
                    completeImageInsertion(onComplete)
                }
            }
        }
    }

    private fun updateImageSpan(span: PathImageSpan, bitmap: Bitmap): Boolean {
        try {
            val editable = editableText ?: return false

            // 验证 span 仍然有效
            val spanStart = editable.getSpanStart(span)
            val spanEnd = editable.getSpanEnd(span)
            // 只要 span 还在文中（start/end 有效），就更新它；不再强制要求位置与最初插入时相同，
            // 以适配用户在异步加载期间的编辑或我们自动插入换行导致的位置变化
            if (spanStart == -1 || spanEnd == -1) {
                android.util.Log.w(TAG, "Span is no longer valid, skipping update (removed). This usually indicates a race condition.")

                // 尝试恢复：检查是否还有object replacement character但没有对应的span
                val text = editable.toString()
                for (i in text.indices) {
                    if (text[i] == RichEditorConstants.OBJECT_REPLACEMENT_CHAR) {
                        val spansAtPos = editable.getSpans(i, i + 1, PathImageSpan::class.java)
                        if (spansAtPos.isEmpty()) {
                            // 找到了孤立的object replacement character，尝试重新绑定
                            android.util.Log.d(TAG, "Found orphaned object replacement char at $i, attempting recovery")
                            return recoverOrphanedImage(editable, i, span.path, bitmap)
                        }
                    }
                }
                return false
            }

            // 计算新的尺寸
            val maxWidth = width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
            val targetWidth = (maxWidth * RichEditorConstants.IMAGE_WIDTH_RATIO).toInt()
            val ratio = bitmap.height.toFloat() / bitmap.width.toFloat()
            val targetHeight = (targetWidth * ratio).toInt()

            // 创建新的 drawable
            val newDrawable = bitmap.toDrawable(resources)
            newDrawable.setBounds(0, 0, targetWidth, targetHeight)

            // 更新 span（在原位置替换 drawable）
            val newSpan = PathImageSpan(span.path, newDrawable)
            editable.removeSpan(span)
            editable.setSpan(newSpan, spanStart, spanEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)

            // 触发重绘
            invalidate()

            android.util.Log.d(TAG, "Image span updated successfully: ${span.path} at $spanStart-$spanEnd")
            return true
        } catch (e: Exception) {
            android.util.Log.e(TAG, "Failed to update image span: ${span.path}", e)
            return false
        }
    }

    /**
     * 尝试恢复孤立的图片：当发现object replacement character但没有对应span时
     */
    private fun recoverOrphanedImage(editable: Editable, position: Int, path: String, bitmap: Bitmap): Boolean {
        try {
            android.util.Log.d(TAG, "Attempting to recover orphaned image at position $position")

            val maxWidth = width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
            val targetWidth = (maxWidth * RichEditorConstants.IMAGE_WIDTH_RATIO).toInt()
            val ratio = bitmap.height.toFloat() / bitmap.width.toFloat()
            val targetHeight = (targetWidth * ratio).toInt()

            val newDrawable = bitmap.toDrawable(resources)
            newDrawable.setBounds(0, 0, targetWidth, targetHeight)

            val newSpan = PathImageSpan(path, newDrawable)
            editable.setSpan(newSpan, position, position + 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)

            invalidate()
            android.util.Log.d(TAG, "Successfully recovered orphaned image at position $position")
            return true
        } catch (e: Exception) {
            android.util.Log.e(TAG, "Failed to recover orphaned image at position $position", e)
            return false
        }
    }

    private fun recalcAllImageSpanBounds() {
        val editable = editableText ?: return
        val spans = editable.getSpans(0, editable.length, PathImageSpan::class.java)
        if (spans.isEmpty()) return

        val maxWidth = width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val targetWidth = (maxWidth * RichEditorConstants.IMAGE_WIDTH_RATIO).toInt()

        spans.forEach { span ->
            val d = span.drawable
            val cw = (d.intrinsicWidth.takeIf { it > 0 } ?: d.bounds.width()).coerceAtLeast(1)
            val ch = (d.intrinsicHeight.takeIf { it > 0 } ?: d.bounds.height()).coerceAtLeast(1)
            val ratio = ch.toFloat() / cw.toFloat()
            val targetHeight = (targetWidth * ratio).toInt().coerceAtLeast(1)
            d.setBounds(0, 0, targetWidth, targetHeight)
        }
        invalidate()
    }


    private fun decodeScaledBitmap(file: File): Bitmap? {
        if (!file.exists() || !file.canRead()) {
            android.util.Log.w(TAG, "File not accessible: ${file.absolutePath}")
            return null
        }

        return try {
            // 第一步：仅解码边界信息
            val opts = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeFile(file.absolutePath, opts)

            if (opts.outWidth <= 0 || opts.outHeight <= 0) {
                android.util.Log.w(TAG, "Invalid image dimensions: ${file.absolutePath}")
                return null
            }

            // 第二步：计算合适的采样率
            val maxW = (resources.displayMetrics.widthPixels * RichEditorConstants.IMAGE_WIDTH_RATIO).toInt()
            var inSample = 1
            while ((opts.outWidth / inSample) > maxW && (opts.outHeight / inSample) > maxW) {
                inSample *= 2
            }

            // 第三步：实际解码
            val realOpts = BitmapFactory.Options().apply {
                inSampleSize = inSample
                inPreferredConfig = Bitmap.Config.RGB_565
                inTempStorage = ByteArray(16 * 1024)
            }

            BitmapFactory.decodeFile(file.absolutePath, realOpts)
        } catch (e: OutOfMemoryError) {
            android.util.Log.e(TAG, "OutOfMemoryError decoding ${file.absolutePath}", e)
            handleMemoryPressure()
            retryWithProgressiveDownsampling(file)
        } catch (e: Exception) {
            android.util.Log.e(TAG, "Failed to decode image: ${file.absolutePath}", e)
            null
        }
    }

    /**
     * 处理内存压力：清理缓存、建议垃圾回收
     */
    private fun handleMemoryPressure() {
        android.util.Log.w(TAG, "Handling memory pressure - clearing cache and requesting GC")

        // 清理图片缓存释放内存（不强制 recycle，交由 GC）
        bitmapCache.evictAll()

        // 建议系统进行垃圾回收
        System.gc()
    }

    /**
     * 渐进式下采样重试：使用越来越大的采样率直到成功或全部失败
     */
    private fun retryWithProgressiveDownsampling(file: File): Bitmap? {
        val retrySampleSizes = intArrayOf(4, 8, 16, 32)

        for (sampleSize in retrySampleSizes) {
            try {
                android.util.Log.i(TAG, "Attempting recovery decode with sample size $sampleSize: ${file.absolutePath}")

                val recoveryOpts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.RGB_565
                    inTempStorage = ByteArray(16 * 1024)
                }

                val bitmap = BitmapFactory.decodeFile(file.absolutePath, recoveryOpts)

                if (bitmap != null && !bitmap.isRecycled) {
                    android.util.Log.i(TAG, "Recovery decode successful with sample size $sampleSize: ${file.absolutePath}")
                    return bitmap
                }
            } catch (_: OutOfMemoryError) {
                android.util.Log.w(TAG, "Recovery failed with sample size $sampleSize, trying next: ${file.absolutePath}")
                // 继续尝试下一个更大的采样率
                continue
            } catch (e: Exception) {
                android.util.Log.w(TAG, "Recovery decode failed with sample size $sampleSize: ${file.absolutePath}", e)
                // 对于非内存问题，不再重试
                break
            }
        }

        android.util.Log.e(TAG, "All recovery attempts failed for: ${file.absolutePath}")
        return null
    }


    override fun onTextContextMenuItem(id: Int): Boolean {
        if (id == android.R.id.paste) {
            if (handlePasteImageIfAny()) return true
        } else if (id == android.R.id.copy || id == android.R.id.cut) {
            // 处理复制和剪切，都需要将图片转换为标记格式
            if (handleCopyWithImageSupport()) {
                // 如果是剪切，还需要删除选中的内容
                if (id == android.R.id.cut) {
                    val start = selectionStart.coerceAtLeast(0)
                    val end = selectionEnd.coerceAtMost(editableText?.length ?: 0)
                    if (start < end) {
                        editableText?.delete(start, end)
                    }
                }
                return true
            }
        }
        return super.onTextContextMenuItem(id)
    }

    /**
     * 处理包含图片的复制操作，将图片转换为标记格式
     */
    private fun handleCopyWithImageSupport(): Boolean {
        val editable = editableText ?: return false
        val start = selectionStart.coerceAtLeast(0)
        val end = selectionEnd.coerceAtMost(editable.length)

        if (start >= end) return false

        val spans = editable.getSpans(start, end, PathImageSpan::class.java)

        android.util.Log.d(TAG, "=== COPY DEBUG ===")
        android.util.Log.d(TAG, "Selection: $start-$end")
        android.util.Log.d(TAG, "Found ${spans.size} image spans")

        // 如果选中区域没有图片，使用默认复制
        if (spans.isEmpty()) {
            android.util.Log.d(TAG, "No image spans found, using default copy")
            return false
        }

        // 构建包含图片标记的文本
        val builder = StringBuilder()
        var lastIndex = start

        // 按位置排序spans
        val sortedSpans = spans.sortedBy { editable.getSpanStart(it) }

        for (span in sortedSpans) {
            val spanStart = editable.getSpanStart(span).coerceAtLeast(start)
            val spanEnd = editable.getSpanEnd(span).coerceAtMost(end)

            if (spanStart > lastIndex) {
                // 添加图片前的文本
                builder.append(editable.subSequence(lastIndex, spanStart))
            }

            // 添加图片标记
            builder.append("[[IMAGE:${span.path}]]")
            lastIndex = spanEnd
        }

        // 添加剩余文本
        if (lastIndex < end) {
            builder.append(editable.subSequence(lastIndex, end))
        }

        val finalText = builder.toString()
        android.util.Log.d(TAG, "Built copy text: '$finalText'")

        // 复制到剪贴板
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        if (cm != null) {
            val clip = android.content.ClipData.newPlainText("RichText", finalText)
            cm.setPrimaryClip(clip)
            android.util.Log.d(TAG, "Successfully copied text with ${spans.size} image(s)")
            android.util.Log.d(TAG, "=== COPY DEBUG END ===")
            return true
        }

        android.util.Log.w(TAG, "ClipboardManager is null")
        return false
    }


    private fun handlePasteImageIfAny(): Boolean {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
        val clip = cm.primaryClip ?: return false

        android.util.Log.d(TAG, "=== PASTE DEBUG ===")
        android.util.Log.d(TAG, "Clip item count: ${clip.itemCount}")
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
            // 尝试从粘贴文本中解析本地文件路径或图片标记
            val text = item.coerceToText(context)?.toString()
            android.util.Log.d(TAG, "Paste text: '$text'")
            if (!text.isNullOrBlank()) {
                // 检查是否包含图片标记，支持便笺内图片的复制粘贴
                val imageMarkerRegex = Regex("\\[\\[IMAGE:([^]]+)]]")
                val imageMatch = imageMarkerRegex.find(text)
                if (imageMatch != null) {
                    val imagePath = imageMatch.groupValues[1]
                    val imageFile = File(imagePath)
                    if (imageFile.exists()) {
                        insertImageAtCursor(imagePath)
                        return true
                    }
                    // 图片文件不存在，但是包含图片标记，说明是无效的图片引用
                    android.util.Log.w(TAG, "Image file not found: $imagePath")
                    return true // 阻止粘贴无效的图片引用
                }

                // 检查是否只包含OBJECT_REPLACEMENT_CHAR，这种情况下也要阻止粘贴
                if (text.trim() == RichEditorConstants.OBJECT_REPLACEMENT_CHAR.toString()) {
                    android.util.Log.w(TAG, "Blocking paste of invalid image object character")
                    return true // 阻止粘贴无效的图片对象字符
                }

                // 尝试解析为本地文件路径
                val file = File(text)
                if (file.exists() && (text.endsWith(".png", true) || text.endsWith(".jpg", true) || text.endsWith(".jpeg", true) || text.endsWith(".webp", true))) {
                    insertImageAtCursor(file.absolutePath)
                    return true
                }
            }
        }
        android.util.Log.d(TAG, "No image content detected, allowing default paste")
        android.util.Log.d(TAG, "=== PASTE DEBUG END ===")
        return false
    }

    fun insertImageFromUri(uri: Uri, onComplete: (() -> Unit)? = null) {
        imageLoadingScope?.launch {
            try {
                // 后台线程执行文件操作
                val saved = saveUriToInternal(uri)
                if (saved != null) {
                    // 切换回主线程插入图片
                    withContext(Dispatchers.Main) {
                        // 移除错误的逻辑，让insertImageAtCursor自己处理换行
                        insertImageAtCursorWithCallback(saved, onComplete)
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        onComplete?.invoke()
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e(TAG, "Failed to insert image from URI: ${e.message}", e)
                // 即使失败也要调用回调，确保UI状态正确
                withContext(Dispatchers.Main) {
                    onComplete?.invoke()
                }
            }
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
                // 情况3：检查是否在图片后
                val spans = e.getSpans(cursor - 1, cursor, PathImageSpan::class.java)
                if (spans.isNotEmpty()) {
                    // 移动到图片前
                    val spanStart = e.getSpanStart(spans[0])
                    setSelection(spanStart.coerceAtLeast(0))
                    return true
                }


                // 情况4：检查上一个字符是否是换行且之前有图片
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
                val start = e.getSpanStart(span)
                val end = e.getSpanEnd(span)
                // 只移除图片后面的换行符（如果存在），保留前导换行符以维持文本结构
                if (end < e.length && e[end] == '\n') e.delete(end, end + 1)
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
                val start = e.getSpanStart(span)
                val end = e.getSpanEnd(span)
                // 只移除图片后面的换行符（如果存在），保留前导换行符以维持文本结构
                if (end < e.length && e[end] == '\n') e.delete(end, end + 1)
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
            val dir = File(context.filesDir, "images").apply {
                if (!exists()) {
                    val created = mkdirs()
                    if (!created) {
                        android.util.Log.e(TAG, "Failed to create images directory: $absolutePath")
                        return null
                    }
                }
            }
            val file = File(dir, "img_${UUID.randomUUID()}.jpg")
            context.contentResolver.openInputStream(uri).use { input ->
                if (input == null) {
                    android.util.Log.e(TAG, "Failed to open input stream for URI: $uri")
                    return null
                }
                copyToFile(input, file)
            }
            if (file.exists() && file.length() > 0) {
                android.util.Log.d(TAG, "Image saved successfully: ${file.absolutePath} (${file.length()} bytes)")
                file.absolutePath
            } else {
                android.util.Log.e(TAG, "Image file was not created or is empty: ${file.absolutePath}")
                null
            }
        } catch (e: SecurityException) {
            android.util.Log.e(TAG, "No permission to access URI or create file: $uri", e)
            null
        } catch (e: java.io.IOException) {
            android.util.Log.e(TAG, "IO error while saving image from URI: $uri", e)
            null
        } catch (e: Exception) {
            android.util.Log.e(TAG, "Unexpected error while saving image from URI: $uri", e)
            null
        }
    }

    private fun copyToFile(input: InputStream, outFile: File) {
        try {
            FileOutputStream(outFile).use { out ->
                val buf = ByteArray(8 * 1024)
                var totalBytes = 0
                while (true) {
                    val len = input.read(buf)
                    if (len == -1) break
                    out.write(buf, 0, len)
                    totalBytes += len
                }
                if (BuildConfig.DEBUG) {
                    android.util.Log.d(TAG, "Copied $totalBytes bytes to ${outFile.name}")
                }
            }
        } catch (e: java.io.IOException) {
            android.util.Log.e(TAG, "Failed to copy file to ${outFile.absolutePath}", e)
            // 删除可能不完整的文件
            if (outFile.exists()) {
                outFile.delete()
            }
            throw e // 重新抛出异常让调用方处理
        }
    }

    private var contentWatcher: TextWatcher? = null
    private var onContentChange: ((String) -> Unit)? = null

    fun addContentChangedListener(onChange: (String) -> Unit): TextWatcher {
        // 先移除旧的监听器
        contentWatcher?.let { removeTextChangedListener(it) }

        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                // 在插入图片或加载内容过程中跳过序列化，避免竞争条件
                if (isInsertingImage) {
                    android.util.Log.d(TAG, "Skipping serialization during image insertion")
                    return
                }
                if (isLoadingContent) {
                    android.util.Log.d(TAG, "Skipping serialization during content loading")
                    return
                }
                val content = toContentString()
                android.util.Log.d(TAG, "TextWatcher triggered: content length=${content.length}, has images=${content.contains("[[IMAGE:")}")
                onChange(content)
            }
        }
        contentWatcher = watcher
        onContentChange = onChange
        addTextChangedListener(watcher)
        return watcher
    }

    fun removeContentListener() {
        contentWatcher?.let {
            removeTextChangedListener(it)
            contentWatcher = null
            onContentChange = null
        }
    }

    override fun onDetachedFromWindow() {
        removeContentListener()

        // 清理协程作用域引用（由 Compose 层管理生命周期）
        imageLoadingScope = null

        // 清理图片缓存（交给 LruCache 管理，避免强制 recycle）
        bitmapCache.evictAll()

        // 清理所有图片span资源
        editableText?.let { editable ->
            editable.getSpans(0, editable.length, PathImageSpan::class.java).forEach { span ->
                editable.removeSpan(span)
            }
        }

        super.onDetachedFromWindow()
    }
}
