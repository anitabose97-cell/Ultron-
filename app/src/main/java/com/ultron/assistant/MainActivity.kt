package com.ultron.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import com.ultron.assistant.assist.ScreenAssistBus
import com.ultron.assistant.audio.WakeTelemetryBus
import com.ultron.assistant.audio.WakeWordForegroundService
import com.ultron.assistant.network.UltronConfig
import com.ultron.assistant.network.UltronHybridRouter
import com.ultron.assistant.ui.*
import kotlinx.coroutines.launch
import java.util.Locale

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = null
    private var recognizer: SpeechRecognizer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        tts = TextToSpeech(this, this)
        val prefs = getSharedPreferences("ultron_prefs", Context.MODE_PRIVATE)
        val router = UltronHybridRouter(this)

        setContent {
            val scope = rememberCoroutineScope()
            val amp by WakeTelemetryBus.liveAmplitude.collectAsState()
            val screenSnap by ScreenAssistBus.latestScreen.collectAsState()

            var state by remember { mutableStateOf(CoreState.IDLE) }
            var wakeOn by remember { mutableStateOf(false) }
            var showKeys by remember { mutableStateOf(false) }
            var tier by remember { mutableStateOf(router.networkTier()) }
            var bat by remember { mutableStateOf(router.batteryPercent()) }

            var cfg by remember {
                mutableStateOf(
                    UltronConfig(
                        nvidiaApiKey = prefs.getString("nv", "") ?: "",
                        openRouterApiKey = prefs.getString("or", "") ?: "",
                        openJarvisServerUrl = prefs.getString("oj", "") ?: "",
                        onlineVisionModel = prefs.getString(
                            "vis",
                            "google/gemma-3-27b-it:free"
                        ) ?: "google/gemma-3-27b-it:free"
                    )
                )
            }

            val messages = remember {
                mutableStateListOf(
                    HudMessage(
                        "ULTRON",
                        "OpenUltron + OpenJarvis Neural HUD ready on Oppo A16e. Set as Default Digital Assistant to trigger via Home button.",
                        "INIT"
                    )
                )
            }

            fun sendPrompt(text: String) {
                tier = router.networkTier()
                bat = router.batteryPercent()
                messages.add(
                    HudMessage(
                        "YOU",
                        text,
                        if (screenSnap.screenshotJpegBase64 != null) "VISION+CLOUD" else tier.name
                    )
                )
                state = CoreState.THINKING
                val idx = messages.size
                messages.add(HudMessage("ULTRON", "", "STREAM"))
                val sb = StringBuilder()

                scope.launch {
                    router.streamQuery(text, screenSnap, cfg).collect { tok ->
                        sb.append(tok)
                        messages[idx] = HudMessage("ULTRON", sb.toString(), tier.name)
                    }
                    ScreenAssistBus.clearScreenshot()
                    if (sb.isNotEmpty()) {
                        state = CoreState.SPEAKING
                        tts?.speak(sb.toString(), TextToSpeech.QUEUE_FLUSH, null, "ultron_tts")
                    }
                    state = CoreState.IDLE
                }
            }

            fun listenOnce() {
                WakeTelemetryBus.isPaused = true
                state = CoreState.LISTENING
                recognizer?.destroy()
                recognizer = SpeechRecognizer.createSpeechRecognizer(this@MainActivity).apply {
                    setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(p: Bundle?) {}
                        override fun onBeginningOfSpeech() {}
                        override fun onRmsChanged(db: Float) {
                            WakeTelemetryBus.updateAmplitude(((db + 2f) / 12f).coerceIn(0f, 1f))
                        }
                        override fun onBufferReceived(b: ByteArray?) {}
                        override fun onEndOfSpeech() {
                            WakeTelemetryBus.isPaused = false
                        }
                        override fun onError(e: Int) {
                            WakeTelemetryBus.isPaused = false
                            state = CoreState.IDLE
                        }
                        override fun onResults(r: Bundle?) {
                            WakeTelemetryBus.isPaused = false
                            val heard = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                ?.firstOrNull()
                            if (!heard.isNullOrBlank()) sendPrompt(heard) else state = CoreState.IDLE
                        }
                        override fun onPartialResults(p: Bundle?) {}
                        override fun onEvent(t: Int, p: Bundle?) {}
                    })
                }
                recognizer?.startListening(
                    Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(
                            RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                            RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                        )
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                    }
                )
            }

            val permLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { ok ->
                if (ok) listenOnce()
            }

            fun withMic(block: () -> Unit) {
                if (ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                ) {
                    block()
                } else {
                    permLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }

            LaunchedEffect(Unit) {
                WakeTelemetryBus.wakeEvents.collect {
                    if (state == CoreState.IDLE) listenOnce()
                }
            }

            UltronNeuralOrbHud(
                state = state,
                amplitude = amp,
                tier = tier,
                battery = bat,
                hasScreenContext = screenSnap.extractedText.isNotBlank() ||
                    screenSnap.screenshotJpegBase64 != null,
                wakeOn = wakeOn,
                messages = messages,
                onMic = {
                    if (state == CoreState.LISTENING) {
                        recognizer?.stopListening()
                        state = CoreState.IDLE
                    } else {
                        withMic { listenOnce() }
                    }
                },
                onWake = {
                    withMic {
                        wakeOn = !wakeOn
                        val i = Intent(this@MainActivity, WakeWordForegroundService::class.java)
                        if (wakeOn) {
                            ContextCompat.startForegroundService(this@MainActivity, i)
                        } else {
                            stopService(i)
                        }
                    }
                },
                onSend = { sendPrompt(it) },
                onConfig = { showKeys = true }
            )

            if (showKeys) {
                UltronConfigDialog(cfg, onDismiss = { showKeys = false }) { updated ->
                    cfg = updated
                    prefs.edit()
                        .putString("nv", updated.nvidiaApiKey)
                        .putString("or", updated.openRouterApiKey)
                        .putString("oj", updated.openJarvisServerUrl)
                        .putString("vis", updated.onlineVisionModel)
                        .apply()
                    showKeys = false
                }
            }
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) tts?.language = Locale.US
    }

    override fun onDestroy() {
        recognizer?.destroy()
        tts?.shutdown()
        super.onDestroy()
    }
}
