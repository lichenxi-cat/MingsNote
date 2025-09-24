package com.catli.mingsnote.service

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Process
import android.util.Log
import com.catli.mingsnote.BuildConfig
import com.catli.mingsnote.utils.BitmapDecoder
import kotlinx.datetime.Clock
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.*
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 图片管理器 - 处理图片保存、加载和管理
 */
@Singleton
class ImageManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val imagesDir: File by lazy {
        File(context.filesDir, "images").apply {
            if (!exists()) mkdirs()
        }
    }

    companion object {
        private const val TAG = "ImageManager"
        private const val MAX_IMAGE_SIZE = 1920 // 最大图片尺寸
        private const val JPEG_QUALITY = 85 // JPEG压缩质量
        private const val MAX_FILE_SIZE = 50 * 1024 * 1024 // 50MB文件大小限制
    }

    /**
     * 从剪贴板保存图片
     */
    fun saveClipboardImage(clipData: ClipData): String? {
        try {
            for (i in 0 until clipData.itemCount) {
                val item = clipData.getItemAt(i)
                item.uri?.let { uri ->
                    val mimeType = context.contentResolver.getType(uri)
                    if (mimeType?.startsWith("image/") == true) {
                        return saveImageFromUri(uri, "clipboard")
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save clipboard image", e)
        }
        return null
    }

    /**
     * 从URI保存图片 - 增强安全检查
     */
    fun saveImageFromUri(uri: Uri, prefix: String = "image"): String? {
        return try {
            // 检查URI权限
            val permissions = context.checkUriPermission(
                uri,
                Process.myPid(),
                Process.myUid(),
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            if (permissions != PackageManager.PERMISSION_GRANTED) {
                Log.w(TAG, "No permission to read URI: $uri")
                return null
            }

            // 验证MIME类型
            val mimeType = context.contentResolver.getType(uri)
            if (mimeType?.startsWith("image/") != true) {
                Log.w(TAG, "URI is not an image: $uri (mimeType: $mimeType)")
                return null
            }

            context.contentResolver.openInputStream(uri)?.use { inputStream ->
                // 检查文件大小
                val availableBytes = try {
                    inputStream.available()
                } catch (e: Exception) {
                    Log.w(TAG, "Cannot determine file size for URI: $uri")
                    0
                }

                if (availableBytes > MAX_FILE_SIZE) {
                    Log.w(TAG, "File too large: $availableBytes bytes (max: $MAX_FILE_SIZE)")
                    return null
                }

                val bitmap = BitmapFactory.decodeStream(inputStream)
                if (bitmap != null) {
                    // 验证图片尺寸合理性
                    if (bitmap.width > 0 && bitmap.height > 0 &&
                        bitmap.width <= 10000 && bitmap.height <= 10000) {
                        saveImageBitmap(bitmap, prefix)
                    } else {
                        Log.w(TAG, "Invalid bitmap dimensions: ${bitmap.width}x${bitmap.height}")
                        bitmap.recycle()
                        null
                    }
                } else {
                    Log.w(TAG, "Failed to decode image from URI: $uri")
                    null
                }
            }
        } catch (e: SecurityException) {
            Log.e(TAG, "Security exception reading URI: $uri", e)
            null
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save image from URI: $uri", e)
            null
        }
    }

    /**
     * 保存Bitmap到本地文件
     */
    fun saveImageBitmap(bitmap: Bitmap, prefix: String = "image"): String? {
        return try {
            // 生成唯一文件名
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            val fileName = "${prefix}_${timestamp}_${System.currentTimeMillis()}.jpg"
            val imageFile = File(imagesDir, fileName)

            // 缩放图片（如果太大）
            val scaledBitmap = scaleImageIfNeeded(bitmap)

            // 保存为JPEG
            FileOutputStream(imageFile).use { outputStream ->
                scaledBitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, outputStream)
            }

            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Image saved: ${imageFile.absolutePath}")
            }
            imageFile.absolutePath

        } catch (e: IOException) {
            Log.e(TAG, "Failed to save bitmap", e)
            null
        }
    }

    /**
     * 如果图片太大则缩放
     */
    private fun scaleImageIfNeeded(bitmap: Bitmap): Bitmap {
        val width = bitmap.width
        val height = bitmap.height

        if (width <= MAX_IMAGE_SIZE && height <= MAX_IMAGE_SIZE) {
            return bitmap
        }

        val scale = if (width > height) {
            MAX_IMAGE_SIZE.toFloat() / width
        } else {
            MAX_IMAGE_SIZE.toFloat() / height
        }

        val newWidth = (width * scale).toInt()
        val newHeight = (height * scale).toInt()

        return Bitmap.createScaledBitmap(bitmap, newWidth, newHeight, true)
    }

    /**
     * 加载图片文件 - 使用统一的内存安全解码策略
     */
    fun loadImage(imagePath: String): Bitmap? {
        if (imagePath.isEmpty()) {
            Log.w(TAG, "Empty image path provided")
            return null
        }

        val file = File(imagePath)
        if (!file.exists()) {
            Log.w(TAG, "Image file not found: $imagePath")
            return null
        }

        // 使用统一的内存安全解码器
        return BitmapDecoder.decodeFile(file, MAX_IMAGE_SIZE)
    }

    /**
     * 删除图片文件
     */
    fun deleteImage(imagePath: String): Boolean {
        return try {
            val file = File(imagePath)
            if (file.exists() && file.delete()) {
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "Image deleted: $imagePath")
                }
                true
            } else {
                Log.w(TAG, "Failed to delete image: $imagePath")
                false
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error deleting image: $imagePath", e)
            false
        }
    }

    /**
     * 清理孤立的图片文件（没有被任何笔记引用的图片）
     */
    fun cleanupOrphanedImages(referencedPaths: Set<String>) {
        try {
            imagesDir.listFiles()?.forEach { file ->
                if (file.isFile && !referencedPaths.contains(file.absolutePath)) {
                    if (file.delete()) {
                        if (BuildConfig.DEBUG) {
                            Log.d(TAG, "Cleaned up orphaned image: ${file.name}")
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to cleanup orphaned images", e)
        }
    }

    /**
     * 获取图片目录大小（用于存储管理）
     */
    fun getImagesDirSize(): Long {
        return try {
            imagesDir.walkTopDown()
                .filter { it.isFile }
                .map { it.length() }
                .sum()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to calculate images directory size", e)
            0L
        }
    }
}