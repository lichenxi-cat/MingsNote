package com.catli.mingsnote.utils

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import com.catli.mingsnote.ui.component.RichEditorConstants
import java.io.File

/**
 * 统一的 Bitmap 解码工具类
 * 提供内存安全的图片解码策略，在所有图片处理组件中保持一致性
 */
object BitmapDecoder {
    private const val TAG = "BitmapDecoder"
    private const val DEFAULT_MAX_WIDTH = 1920
    private const val TEMP_STORAGE_SIZE = 16 * 1024

    /**
     * 安全解码图片文件，带有内存保护和渐进式重试
     * @param file 图片文件
     * @param maxWidth 最大宽度，默认1920px
     * @return 解码的 Bitmap 或 null
     */
    fun decodeFile(file: File, maxWidth: Int = DEFAULT_MAX_WIDTH): Bitmap? {
        if (!file.exists() || !file.canRead()) {
            Log.w(TAG, "File not accessible: ${file.absolutePath}")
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
                Log.w(TAG, "Invalid image dimensions: ${file.absolutePath}")
                return null
            }

            // 第二步：计算合适的采样率
            var inSample = 1
            while ((opts.outWidth / inSample) > maxWidth && (opts.outHeight / inSample) > maxWidth) {
                inSample *= 2
            }

            // 第三步：实际解码，添加内存保护
            val realOpts = BitmapFactory.Options().apply {
                inSampleSize = inSample
                inPreferredConfig = Bitmap.Config.RGB_565
                inTempStorage = ByteArray(TEMP_STORAGE_SIZE)
            }

            val bitmap = BitmapFactory.decodeFile(file.absolutePath, realOpts)

            if (bitmap == null) {
                Log.w(TAG, "Failed to decode bitmap: ${file.absolutePath}")
                return null
            }

            if (bitmap.isRecycled) {
                Log.w(TAG, "Decoded bitmap is already recycled: ${file.absolutePath}")
                return null
            }

            bitmap
        } catch (e: OutOfMemoryError) {
            Log.e(TAG, "OutOfMemoryError decoding ${file.absolutePath}, attempting recovery", e)
            handleMemoryPressure()
            retryWithProgressiveDownsampling(file, maxWidth)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to decode image: ${file.absolutePath}", e)
            null
        }
    }

    /**
     * 处理内存压力：建议垃圾回收并等待
     */
    private fun handleMemoryPressure() {
        Log.w(TAG, "Handling memory pressure - requesting GC")
        System.gc()

        // 给垃圾回收一些时间
        try {
            Thread.sleep(100L)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    /**
     * 渐进式下采样重试：使用越来越大的采样率直到成功或全部失败
     */
    private fun retryWithProgressiveDownsampling(file: File, maxWidth: Int): Bitmap? {
        val retrySampleSizes = intArrayOf(4, 8, 16, 32)

        for (sampleSize in retrySampleSizes) {
            try {
                Log.i(TAG, "Attempting recovery decode with sample size $sampleSize: ${file.absolutePath}")

                val recoveryOpts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.RGB_565
                    inTempStorage = ByteArray(TEMP_STORAGE_SIZE)
                }

                val bitmap = BitmapFactory.decodeFile(file.absolutePath, recoveryOpts)

                if (bitmap != null && !bitmap.isRecycled) {
                    Log.i(TAG, "Recovery decode successful with sample size $sampleSize: ${file.absolutePath}")
                    return bitmap
                }
            } catch (e: OutOfMemoryError) {
                Log.w(TAG, "Recovery failed with sample size $sampleSize, trying next: ${file.absolutePath}")
                continue
            } catch (e: Exception) {
                Log.w(TAG, "Recovery decode failed with sample size $sampleSize: ${file.absolutePath}", e)
                break
            }
        }

        Log.e(TAG, "All recovery attempts failed for: ${file.absolutePath}")
        return null
    }
}