package com.catli.mingsnote

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4

import org.junit.Test
import org.junit.runner.RunWith

import org.junit.Assert.*

/**
 * 集成测试示例
 * TODO: 添加真正的集成测试，如数据库操作、UI 交互等的测试
 */
@RunWith(AndroidJUnit4::class)
class ExampleInstrumentedTest {
    @Test
    fun useAppContext() {
        // 测试应用的上下文
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals("com.catli.mingsnote", appContext.packageName)
    }
}