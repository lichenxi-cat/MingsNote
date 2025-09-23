package com.catli.mingsnote.service

import android.content.ClipData
import android.content.Context
import android.util.Log
import com.catli.mingsnote.BuildConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 富文本内容管理器 - 处理文字图片混排
 */
@Singleton
class RichContentManager @Inject constructor(
    private val imageManager: ImageManager,
    @ApplicationContext private val context: Context
) {
    companion object {
        private const val TAG = "RichContentManager"
        private const val IMAGE_PLACEHOLDER_PREFIX = "[[IMAGE:"
        private const val IMAGE_PLACEHOLDER_SUFFIX = "]]"
    }

    /**
     * 附件信息
     */
    @Serializable
    data class Attachment(
        val type: String, // "image", "file", etc.
        val path: String, // 本地文件路径
        val originalName: String? = null, // 原始文件名
        val size: Long = 0, // 文件大小
        val mimeType: String? = null // MIME类型
    )

    /**
     * 处理剪贴板内容，支持文字和图片混排
     */
    fun processClipboardContent(clipData: ClipData): Pair<String, List<Attachment>> {
        val contentBuilder = StringBuilder()
        val attachments = mutableListOf<Attachment>()

        try {
            for (i in 0 until clipData.itemCount) {
                val item = clipData.getItemAt(i)

                when {
                    // 处理文本内容
                    item.text != null -> {
                        val text = item.text.toString().trim()
                        if (text.isNotEmpty()) {
                            if (contentBuilder.isNotEmpty()) {
                                contentBuilder.append("\n")
                            }
                            contentBuilder.append(text)
                        }
                    }

                    // 处理图片内容
                    item.uri != null -> {
                        val uri = item.uri
                        val mimeType = context.contentResolver.getType(uri)

                        if (mimeType?.startsWith("image/") == true) {
                            val imagePath = imageManager.saveImageFromUri(uri, "clipboard")
                            if (imagePath != null) {
                                // 创建图片附件
                                val attachment = Attachment(
                                    type = "image",
                                    path = imagePath,
                                    mimeType = mimeType
                                )
                                attachments.add(attachment)

                                // 在内容中插入图片占位符
                                if (contentBuilder.isNotEmpty()) {
                                    contentBuilder.append("\n")
                                }
                                contentBuilder.append(createImagePlaceholder(imagePath))
                                if (BuildConfig.DEBUG) {
                                    Log.d(TAG, "Added image to content: $imagePath")
                                }
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to process clipboard content", e)
        }

        val finalContent = contentBuilder.toString().trim()
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "Processed content: ${finalContent.take(100)}..., attachments: ${attachments.size}")
        }

        return Pair(finalContent, attachments)
    }

    /**
     * 创建图片占位符
     */
    fun createImagePlaceholder(imagePath: String): String {
        return "$IMAGE_PLACEHOLDER_PREFIX$imagePath$IMAGE_PLACEHOLDER_SUFFIX"
    }

    /**
     * 从内容中提取图片路径
     */
    fun extractImagePaths(content: String): List<String> {
        val imagePaths = mutableListOf<String>()
        val regex = Regex("$IMAGE_PLACEHOLDER_PREFIX(.*?)$IMAGE_PLACEHOLDER_SUFFIX")

        regex.findAll(content).forEach { matchResult ->
            val imagePath = matchResult.groupValues[1]
            imagePaths.add(imagePath)
        }

        return imagePaths
    }

    /**
     * 将附件列表转换为JSON字符串
     */
    fun attachmentsToJson(attachments: List<Attachment>): String? {
        return if (attachments.isEmpty()) {
            null
        } else {
            try {
                Json.encodeToString(attachments)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to serialize attachments", e)
                null
            }
        }
    }

    /**
     * 从JSON字符串解析附件列表
     */
    fun attachmentsFromJson(json: String?): List<Attachment> {
        return if (json.isNullOrEmpty()) {
            emptyList()
        } else {
            try {
                Json.decodeFromString<List<Attachment>>(json)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to deserialize attachments: $json", e)
                emptyList()
            }
        }
    }

    /**
     * 检查内容是否包含图片
     */
    fun hasImages(content: String): Boolean {
        return content.contains(IMAGE_PLACEHOLDER_PREFIX)
    }

    /**
     * 获取内容的纯文本版本（移除图片占位符）
     */
    fun getPlainText(content: String): String {
        val regex = Regex("$IMAGE_PLACEHOLDER_PREFIX.*?$IMAGE_PLACEHOLDER_SUFFIX")
        return content.replace(regex, "[图片]").trim()
    }
}