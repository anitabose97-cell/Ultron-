package com.ultron.assistant.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import com.ultron.assistant.assist.ScreenContextSnapshot
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

enum class NetworkTier { OFFLINE, CELLULAR_METERED, WIFI_UNMETERED }

data class UltronConfig(
    val nvidiaApiKey: String = "",
    val openRouterApiKey: String = "",
    val openJarvisServerUrl: String = "",
    val textModel: String = "nvidia/nemotron-3-super-120b-a12b:free",
    val fallbackTextModel: String = "openrouter/free",
    val onlineVisionModel: String = "google/gemma-3-27b-it:free"
)

class UltronHybridRouter(private val context: Context) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    fun networkTier(): NetworkTier {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork ?: return NetworkTier.OFFLINE
        val caps = cm.getNetworkCapabilities(net) ?: return NetworkTier.OFFLINE
        val ok = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        if (!ok) return NetworkTier.OFFLINE
        return if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) {
            NetworkTier.WIFI_UNMETERED
        } else {
            NetworkTier.CELLULAR_METERED
        }
    }

    fun batteryPercent(): Int {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        return bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)
    }

    fun streamQuery(
        prompt: String,
        screen: ScreenContextSnapshot,
        config: UltronConfig
    ): Flow<String> {
        val tier = networkTier()
        val isVisionQuery = screen.screenshotJpegBase64 != null ||
            listOf("screen", "what is this", "read this", "explain this")
                .any { it in prompt.lowercase() }

        if (tier == NetworkTier.OFFLINE) {
            return flow {
                val q = prompt.lowercase()
                emit(
                    when {
                        "battery" in q -> "Offline status: Battery is ${batteryPercent()}%."
                        screen.extractedText.isNotBlank() ->
                            "Offline screen text captured:\n${screen.extractedText.take(500)}"
                        else ->
                            "Offline mode on Oppo A16e. Online vision & OpenUltron cloud models require network."
                    }
                )
            }
        }

        val (url, key, model) = when {
            isVisionQuery && config.openRouterApiKey.isNotBlank() ->
                Triple(
                    "https://openrouter.ai/api/v1/chat/completions",
                    config.openRouterApiKey,
                    config.onlineVisionModel
                )
            config.openJarvisServerUrl.isNotBlank() ->
                Triple(
                    config.openJarvisServerUrl.trim(),
                    config.openRouterApiKey.ifBlank { "local" },
                    config.textModel
                )
            config.nvidiaApiKey.isNotBlank() && !isVisionQuery ->
                Triple(
                    "https://integrate.api.nvidia.com/v1/chat/completions",
                    config.nvidiaApiKey,
                    "nvidia/llama-3.3-nemotron-super-49b-v1"
                )
            config.openRouterApiKey.isNotBlank() ->
                Triple(
                    "https://openrouter.ai/api/v1/chat/completions",
                    config.openRouterApiKey,
                    if (isVisionQuery) config.onlineVisionModel else config.textModel
                )
            else -> return flow {
                emit("Add an OpenRouter or NVIDIA API key in KEYS to activate OpenUltron cloud & online screen vision.")
            }
        }

        return callbackFlow {
            val userContent = JSONArray().apply {
                val fullText = buildString {
                    append(prompt)
                    if (screen.extractedText.isNotBlank()) {
                        append("\n\n[Screen Context]\n").append(screen.extractedText)
                    }
                }
                put(JSONObject().put("type", "text").put("text", fullText))
                if (isVisionQuery && screen.screenshotJpegBase64 != null) {
                    put(
                        JSONObject().put("type", "image_url").put(
                            "image_url",
                            JSONObject().put(
                                "url",
                                "data:image/jpeg;base64,${screen.screenshotJpegBase64}"
                            )
                        )
                    )
                }
            }

            val payload = JSONObject().apply {
                put("model", model)
                put("stream", true)
                put("max_tokens", if (tier == NetworkTier.CELLULAR_METERED) 320 else 850)
                put(
                    "messages",
                    JSONArray().apply {
                        put(
                            JSONObject().put("role", "system").put(
                                "content",
                                "You are Ultron (powered by OpenJarvis), a fast, sharp Android screen & voice assistant. Keep answers crisp and direct."
                            )
                        )
                        put(JSONObject().put("role", "user").put("content", userContent))
                    }
                )
            }

            val req = Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer ${key.trim()}")
                .addHeader("Content-Type", "application/json")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()

            val listener = object : EventSourceListener() {
                override fun onEvent(es: EventSource, id: String?, type: String?, data: String) {
                    if (data == "[DONE]") {
                        close()
                        return
                    }
                    runCatching {
                        val delta = JSONObject(data)
                            .getJSONArray("choices")
                            .getJSONObject(0)
                            .getJSONObject("delta")
                            .optString("content", "")
                        if (delta.isNotEmpty()) trySend(delta)
                    }
                }

                override fun onFailure(es: EventSource, t: Throwable?, resp: Response?) {
                    trySend("\n[Route error ${resp?.code ?: ""}: ${t?.message ?: "check API key/model"}]")
                    close()
                }

                override fun onClosed(es: EventSource) {
                    close()
                }
            }
            val source = EventSources.createFactory(http).newEventSource(req, listener)
            awaitClose { source.cancel() }
        }
    }
}
