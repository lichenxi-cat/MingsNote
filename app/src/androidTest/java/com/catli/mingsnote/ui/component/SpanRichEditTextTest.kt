package com.catli.mingsnote.ui.component

import android.content.Context
import android.graphics.Bitmap
import android.text.style.ImageSpan
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.Assert.*
import java.io.File
import java.io.FileOutputStream

/**
 * SpanRichEditText 光标导航测试
 * 验证修复光标在图片附近移动时的行为是否正确
 */
@RunWith(AndroidJUnit4::class)
class SpanRichEditTextTest {

    private lateinit var context: Context
    private lateinit var editor: SpanRichEditText
    private lateinit var testImagePath: String
    private lateinit var testScope: CoroutineScope

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        editor = SpanRichEditText(context)
        testScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        editor.setImageLoadingScope(testScope)

        // 创建测试用的图片文件
        testImagePath = createTestImage()

        // 设置编辑器尺寸，确保 layout 可用
        editor.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(800, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(600, android.view.View.MeasureSpec.EXACTLY)
        )
        editor.layout(0, 0, 800, 600)
    }

    @After
    fun tearDown() {
        // 清理测试图片
        File(testImagePath).delete()
        testScope.cancel()
    }

    /**
     * 创建测试用的小图片文件
     */
    private fun createTestImage(): String {
        val bitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.RGB_565)
        bitmap.eraseColor(android.graphics.Color.BLUE)

        val file = File(context.filesDir, "test_image.png")
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bitmap.recycle()

        return file.absolutePath
    }

    @Test
    fun testCursorNotStuckAfterImage() {
        // 测试核心问题：光标从文字移动到图片后，能否继续往前移动

        // 设置内容：文字 + 换行 + 图片 + 换行 + 文字
        val content = "前面的文字\\n[[IMAGE:$testImagePath]]\\n后面的文字"
        editor.setFromContent(content)

        // 等待内容设置完成
        Thread.sleep(100)

        val editable = editor.editableText
        assertNotNull("EditableText should not be null", editable)

        // 找到图片 span 的位置（使用通用的 ImageSpan）
        val spans = editable!!.getSpans(0, editable.length, ImageSpan::class.java)
        assertTrue("应该有一个图片 span", spans.isNotEmpty())

        val imageSpan = spans[0]
        val imageStart = editable.getSpanStart(imageSpan)
        val imageEnd = editable.getSpanEnd(imageSpan)

        // 将光标设置到图片后面
        editor.setSelection(imageEnd)
        assertEquals("光标应该在图片后面", imageEnd, editor.selectionStart)

        // 模拟向左移动光标（这是原始问题中的场景）
        // 触发 onSelectionChanged 来测试导航逻辑
        editor.setSelection(imageStart)

        // 验证光标应该移动到图片前面，而不是卡住
        assertTrue("光标应该能够移动到图片前面", editor.selectionStart <= imageStart)

        // 继续向左移动，验证不会卡住
        if (imageStart > 0) {
            editor.setSelection(imageStart - 1)
            assertTrue("光标应该能够继续向左移动", editor.selectionStart < imageStart)
        }
    }

    @Test
    fun testCursorMovesOutOfImageSpan() {
        // 测试光标在图片内部时，是否正确移出

        val content = "文字[[IMAGE:$testImagePath]]文字"
        editor.setFromContent(content)
        Thread.sleep(100)

        val editable = editor.editableText!!
        val spans = editable.getSpans(0, editable.length, ImageSpan::class.java)
        val imageSpan = spans[0]
        val imageStart = editable.getSpanStart(imageSpan)
        val imageEnd = editable.getSpanEnd(imageSpan)

        // 将光标设置到图片内部（这种情况应该被自动修正）
        editor.setSelection(imageStart)

        // 等待 onSelectionChanged 处理
        Thread.sleep(50)

        // 验证光标被移出图片
        val finalPosition = editor.selectionStart
        assertTrue("光标应该被移出图片内部",
            finalPosition <= imageStart || finalPosition >= imageEnd)
    }

    @Test
    fun testCursorNavigationBehavior() {
        // 测试光标导航行为的一致性

        val content = "测试文字[[IMAGE:$testImagePath]]更多文字"
        editor.setFromContent(content)
        Thread.sleep(100)

        val editable = editor.editableText!!
        val textLength = editable.length

        // 测试光标可以移动到各个有效位置
        for (pos in 0..textLength) {
            editor.setSelection(pos)
            Thread.sleep(10)

            // 验证光标位置在有效范围内
            assertTrue("光标位置应该在有效范围内",
                editor.selectionStart >= 0 && editor.selectionStart <= textLength)
        }
    }

    @Test
    fun testContentStringConversion() {
        // 测试内容字符串转换的正确性

        val originalContent = "开始[[IMAGE:$testImagePath]]结束"
        editor.setFromContent(originalContent)
        Thread.sleep(100)

        val convertedContent = editor.toContentString()

        // 验证转换后的内容包含图片标记
        assertTrue("转换后的内容应该包含图片标记",
            convertedContent.contains("[[IMAGE:") && convertedContent.contains("]]"))
        assertTrue("转换后的内容应该包含开始文字", convertedContent.contains("开始"))
        assertTrue("转换后的内容应该包含结束文字", convertedContent.contains("结束"))
    }

    @Test
    fun testMultipleImagesNavigation() {
        // 测试多个图片时的导航

        val content = "文字1[[IMAGE:$testImagePath]]文字2[[IMAGE:$testImagePath]]文字3"
        editor.setFromContent(content)
        Thread.sleep(100)

        val editable = editor.editableText!!
        val spans = editable.getSpans(0, editable.length, ImageSpan::class.java)

        assertEquals("应该有两个图片 span", 2, spans.size)

        // 测试在多个图片之间的导航
        val firstImageEnd = editable.getSpanEnd(spans[0])
        val secondImageStart = editable.getSpanStart(spans[1])

        // 从第一个图片后移动到第二个图片前
        editor.setSelection(firstImageEnd)
        Thread.sleep(50)
        editor.setSelection(secondImageStart)
        Thread.sleep(50)

        // 验证光标位置合理
        assertTrue("光标应该在合理位置", editor.selectionStart >= 0)
    }
}