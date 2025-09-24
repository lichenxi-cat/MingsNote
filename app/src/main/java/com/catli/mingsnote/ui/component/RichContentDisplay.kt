package com.catli.mingsnote.ui.component

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import android.util.Log
import com.catli.mingsnote.service.ImageManager
import com.catli.mingsnote.service.RichContentManager
import com.catli.mingsnote.R
import java.io.File

/**
 * 富文本内容显示组件 - 支持文字图片混排
 */
@Composable
fun RichContentDisplay(
    content: String,
    modifier: Modifier = Modifier,
    richContentManager: RichContentManager? = null,
    imageManager: ImageManager? = null
) {
    Column(modifier = modifier) {
        if (richContentManager?.hasImages(content) == true) {
            // 处理富文本内容（包含图片）
            RichTextWithImages(
                content = content,
                richContentManager = richContentManager,
                imageManager = imageManager
            )
        } else {
            // 纯文本内容
            Text(
                text = content,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@Composable
private fun RichTextWithImages(
    content: String,
    richContentManager: RichContentManager,
    imageManager: ImageManager?
) {
    val imagePlaceholderRegex = remember {
        Regex("\\[\\[IMAGE:(.*?)\\]\\]")
    }

    // 分割内容为文本和图片部分
    val parts = remember(content) {
        val parts = mutableListOf<ContentPart>()
        var lastIndex = 0

        imagePlaceholderRegex.findAll(content).forEach { matchResult ->
            // 添加图片前的文本
            if (matchResult.range.first > lastIndex) {
                val textContent = content.substring(lastIndex, matchResult.range.first).trim()
                if (textContent.isNotEmpty()) {
                    parts.add(ContentPart.Text(textContent))
                }
            }

            // 添加图片
            val imagePath = matchResult.groupValues[1]
            parts.add(ContentPart.Image(imagePath))

            lastIndex = matchResult.range.last + 1
        }

        // 添加剩余的文本
        if (lastIndex < content.length) {
            val textContent = content.substring(lastIndex).trim()
            if (textContent.isNotEmpty()) {
                parts.add(ContentPart.Text(textContent))
            }
        }

        parts
    }

    // 渲染各个部分
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        parts.forEach { part ->
            when (part) {
                is ContentPart.Text -> {
                    Text(
                        text = part.content,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                is ContentPart.Image -> {
                    ImageComponent(
                        imagePath = part.path,
                        imageManager = imageManager
                    )
                }
            }
        }
    }
}

@Composable
private fun ImageComponent(
    imagePath: String,
    imageManager: ImageManager?
) {
    val context = LocalContext.current
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    // 加载图片
    LaunchedEffect(imagePath) {
        isLoading = true
        error = null
        try {
            bitmap = imageManager?.loadImage(imagePath)
            if (bitmap == null) {
                error = context.getString(R.string.rich_content_image_load_failed)
            }
        } catch (e: Exception) {
            error = context.getString(R.string.rich_content_image_load_error, e.message ?: "Unknown error")
        } finally {
            isLoading = false
        }
    }

    // 生命周期管理：确保 bitmap 资源被正确清理
    DisposableEffect(imagePath) {
        onDispose {
            bitmap?.let { bmp ->
                if (!bmp.isRecycled) {
                    try {
                        bmp.recycle()
                        Log.d("RichContentDisplay", "Bitmap recycled for path: $imagePath")
                    } catch (e: Exception) {
                        Log.w("RichContentDisplay", "Failed to recycle bitmap for path: $imagePath", e)
                    }
                }
            }
            bitmap = null
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 120.dp, max = 300.dp),
            contentAlignment = Alignment.Center
        ) {
            when {
                isLoading -> {
                    CircularProgressIndicator(
                        modifier = Modifier.size(32.dp)
                    )
                }

                error != null -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Text(
                            text = "📷",
                            style = MaterialTheme.typography.headlineMedium
                        )
                        Text(
                            text = error ?: "Unknown error",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = File(imagePath).name,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                bitmap != null -> {
                    val currentBitmap = bitmap
                    if (currentBitmap != null) {
                        Image(
                            bitmap = currentBitmap.asImageBitmap(),
                            contentDescription = stringResource(R.string.rich_content_inserted_image),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp)),
                            contentScale = ContentScale.Fit
                        )
                    }
                }
            }
        }
    }
}

/**
 * 内容部分密封类
 */
private sealed class ContentPart {
    data class Text(val content: String) : ContentPart()
    data class Image(val path: String) : ContentPart()
}