package com.catli.mingsnote.service

import android.app.Service
import com.catli.mingsnote.base.BaseService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import com.catli.mingsnote.BuildConfig
import com.catli.mingsnote.data.model.Note
import com.catli.mingsnote.data.repository.NoteRepository
import com.catli.mingsnote.data.repository.SettingsRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.*
import kotlinx.datetime.Clock
import java.io.ByteArrayOutputStream
import java.io.InputStream
import javax.inject.Inject

@AndroidEntryPoint
class ClipboardMonitorService : BaseService() {

    @Inject
    lateinit var noteRepository: NoteRepository

    @Inject
    lateinit var settingsRepository: SettingsRepository

    @Inject
    lateinit var contentCaptureHandler: ContentCaptureHandler

    private var clipboardManager: ClipboardManager? = null
    private var lastClipData: ClipData? = null
    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    private val clipboardListener = ClipboardManager.OnPrimaryClipChangedListener {
        handleClipboardChange()
    }

    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "ClipboardMonitorService created")

        clipboardManager = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboardManager?.addPrimaryClipChangedListener(clipboardListener)
    }

    override fun onDestroy() {
        super.onDestroy()
        Log.d(TAG, "ClipboardMonitorService destroyed")

        clipboardManager?.removePrimaryClipChangedListener(clipboardListener)
        serviceScope.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun handleClipboardChange() {
        serviceScope.launch {
            try {
                val settings = settingsRepository.settings.value
                if (!settings.isClipboardTriggerEnabled) {
                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "Clipboard trigger is disabled")
                    }
                    return@launch
                }

                val clipData = clipboardManager?.primaryClip
                if (clipData == null || clipData == lastClipData) {
                    return@launch
                }

                lastClipData = clipData
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "Clipboard changed, processing content...")
                }

                processClipboardContent(clipData, settings.isConfirmationEnabled)
            } catch (e: Exception) {
                Log.e(TAG, "Error handling clipboard change", e)
            }
        }
    }

    private suspend fun processClipboardContent(clipData: ClipData, needsConfirmation: Boolean) {
        try {
            val content = StringBuilder()
            var hasImage = false

            for (i in 0 until clipData.itemCount) {
                val item = clipData.getItemAt(i)

                when {
                    item.text != null -> {
                        val text = item.text.toString().trim()
                        if (text.isNotEmpty()) {
                            if (content.isNotEmpty()) content.append("\n")
                            content.append(text)
                        }
                    }
                    item.uri != null -> {
                        try {
                            val uri = item.uri
                            val mimeType = contentResolver.getType(uri)

                            if (mimeType?.startsWith("image/") == true) {
                                hasImage = true
                                if (BuildConfig.DEBUG) {
                                    Log.d(TAG, "Found image in clipboard: $uri")
                                }
                                // 这里可以处理图片，比如保存到文件或提取文本
                            } else {
                                // 尝试读取URI内容作为文本
                                val textContent = readUriAsText(uri)
                                if (textContent.isNotEmpty()) {
                                    if (content.isNotEmpty()) content.append("\n")
                                    content.append(textContent)
                                }
                            }
                        } catch (e: Exception) {
                            Log.w(TAG, "Failed to process URI: ${item.uri}", e)
                        }
                    }
                }
            }

            val finalContent = content.toString().trim()
            if (finalContent.isNotEmpty()) {
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "Captured clipboard content: $finalContent")
                }

                val triggerInfo = TriggerInfo(
                    content = finalContent,
                    hasImage = hasImage,
                    source = "clipboard",
                    needsConfirmation = needsConfirmation
                )

                contentCaptureHandler.handleCapturedContent(triggerInfo)
            } else if (hasImage) {
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "Captured clipboard image without text")
                }

                val triggerInfo = TriggerInfo(
                    content = "[Image from clipboard]",
                    hasImage = true,
                    source = "clipboard",
                    needsConfirmation = needsConfirmation
                )

                contentCaptureHandler.handleCapturedContent(triggerInfo)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error processing clipboard content", e)
        }
    }

    private fun readUriAsText(uri: Uri): String {
        return try {
            contentResolver.openInputStream(uri)?.use { inputStream ->
                inputStream.bufferedReader().readText()
            } ?: ""
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read URI as text: $uri", e)
            ""
        }
    }

    companion object {
        private const val TAG = "ClipboardMonitor"

        fun start(context: Context) {
            val intent = Intent(context, ClipboardMonitorService::class.java)
            context.startService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, ClipboardMonitorService::class.java)
            context.stopService(intent)
        }
    }
}