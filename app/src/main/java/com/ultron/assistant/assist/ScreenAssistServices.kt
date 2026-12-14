package com.ultron.assistant.assist

import android.app.assist.AssistContent
import android.app.assist.AssistStructure
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionService
import android.util.Base64
import com.ultron.assistant.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.ByteArrayOutputStream

data class ScreenContextSnapshot(
    val extractedText: String = "",
    val screenshotJpegBase64: String? = null,
    val timestampMs: Long = 0L
)

object ScreenAssistBus {
    private val _latestScreen = MutableStateFlow(ScreenContextSnapshot())
    val latestScreen = _latestScreen.asStateFlow()

    fun updateScreen(text: String, jpegB64: String?) {
        _latestScreen.value = ScreenContextSnapshot(
            extractedText = text,
            screenshotJpegBase64 = jpegB64,
            timestampMs = System.currentTimeMillis()
        )
    }

    fun clearScreenshot() {
        _latestScreen.value = _latestScreen.value.copy(screenshotJpegBase64 = null)
    }
}

class UltronVoiceInteractionService : VoiceInteractionService()

class UltronSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession = UltronSession(this)
}

class UltronRecognitionService : RecognitionService() {
    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {}
    override fun onCancel(listener: Callback?) {}
    override fun onStopListening(listener: Callback?) {}
}

class UltronSession(context: Context) : VoiceInteractionSession(context) {
    private var capturedText = ""
    private var capturedJpeg: String? = null

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        val launch = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra("FROM_HOME_ASSIST", true)
        }
        context.startActivity(launch)
        hide()
    }

    override fun onHandleAssist(
        data: Bundle?,
        structure: AssistStructure?,
        content: AssistContent?
    ) {
        super.onHandleAssist(data, structure, content)
        val sb = StringBuilder()
        content?.webUri?.let { sb.append("URL: $it\n") }
        structure?.let { walkStructure(it, sb) }
        capturedText = sb.toString().take(2800)
        ScreenAssistBus.updateScreen(capturedText, capturedJpeg)
    }

    override fun onHandleScreenshot(screenshot: Bitmap?) {
        super.onHandleScreenshot(screenshot)
        if (screenshot == null) return
        val scaled = Bitmap.createScaledBitmap(
            screenshot,
            (screenshot.width * 0.65f).toInt().coerceAtLeast(360),
            (screenshot.height * 0.65f).toInt().coerceAtLeast(640),
            true
        )
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 65, out)
        if (scaled != screenshot) scaled.recycle()
        capturedJpeg = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        ScreenAssistBus.updateScreen(capturedText, capturedJpeg)
    }

    private fun walkStructure(structure: AssistStructure, out: StringBuilder) {
        for (i in 0 until structure.windowNodeCount) {
            walkNode(structure.getWindowNodeAt(i).rootViewNode, out)
        }
    }

    private fun walkNode(node: AssistStructure.ViewNode?, out: StringBuilder) {
        if (node == null || out.length > 2600) return
        node.text?.toString()?.takeIf { it.isNotBlank() }?.let { out.append(it).append(" | ") }
        for (i in 0 until node.childCount) {
            walkNode(node.getChildAt(i), out)
        }
    }
}
