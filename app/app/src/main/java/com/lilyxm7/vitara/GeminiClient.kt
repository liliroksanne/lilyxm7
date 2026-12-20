package com.lilyxm7.vitara

import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/**
 * Cliente ligero para Gemini API con descubrimiento dinámico de modelos válidos
 * (`v1beta/models`) y fallback automático hacia modelos flash económicos.
 */
object GeminiClient {

    const val DEFAULT_MODEL = "gemini-2.5-flash-lite"

    @Volatile
    var onTokenUsage: ((model: String, promptTokens: Int, outputTokens: Int, totalTokens: Int, promptPreview: String) -> Unit)? = null

    val AVAILABLE_MODELS = listOf(
        "gemini-2.5-flash-lite",
        "gemini-2.5-flash",
        "gemini-3.8-flash-lite",
        "gemini-3.8-flash"
    )

    fun ask(
        apiKey: String,
        prompt: String,
        preferredModel: String = DEFAULT_MODEL,
        onResult: (String?) -> Unit
    ) {
        askDetailed(apiKey, prompt, preferredModel) { reply, _ -> onResult(reply) }
    }

    fun fetchAvailableModels(
        apiKey: String,
        onResult: (models: List<String>, error: String?) -> Unit
    ) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) {
            onResult(emptyList(), "API key vacía")
            return
        }
        thread(name = "GeminiModels") {
            val (models, err) = fetchModelsSync(cleanKey)
            onResult(models, err)
        }
    }

    private fun fetchModelsSync(cleanKey: String): Pair<List<String>, String?> {
        return try {
            val url = URL("https://generativelanguage.googleapis.com/v1beta/models?key=$cleanKey")
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.connectTimeout = 8000
            conn.readTimeout = 10000
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val raw = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val msg = runCatching {
                    JSONObject(raw).optJSONObject("error")?.optString("message")
                }.getOrNull().orEmpty().ifBlank { raw.take(120) }
                return emptyList<String>() to "HTTP $code: $msg"
            }
            val arr = JSONObject(raw).optJSONArray("models") ?: JSONArray()
            val found = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val methods = obj.optJSONArray("supportedGenerationMethods") ?: continue
                var supportsGen = false
                for (j in 0 until methods.length()) {
                    if (methods.optString(j) == "generateContent") {
                        supportsGen = true
                        break
                    }
                }
                if (!supportsGen) continue
                val id = obj.optString("name").removePrefix("models/").trim()
                if (id.startsWith("gemini") && !id.contains("embedding") && !id.contains("tts") && !id.contains("image")) {
                    found.add(id)
                }
            }
            // Priorizar modelos flash-lite y flash (menos costosos y rápidos)
            val sorted = found.distinct().sortedWith(
                compareBy<String>(
                    { !it.contains("flash-lite") },
                    { !it.contains("flash") },
                    { it.contains("pro") },
                    { it.contains("exp") || it.contains("preview") }
                ).thenByDescending { it }
            )
            sorted to null
        } catch (e: Exception) {
            emptyList<String>() to "${e.javaClass.simpleName}: ${e.message}"
        }
    }

    fun askDetailed(
        apiKey: String,
        prompt: String,
        preferredModel: String = DEFAULT_MODEL,
        onResult: (reply: String?, error: String?) -> Unit
    ) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) {
            onResult(null, "API key vacía")
            return
        }
        val ordered = buildList {
            val chosen = preferredModel.trim().ifEmpty { DEFAULT_MODEL }
            add(chosen)
            for (m in AVAILABLE_MODELS) {
                if (m != chosen) add(m)
            }
        }
        thread(name = "GeminiClient") {
            var lastError: String? = null
            val tried = HashSet<String>()
            for (model in ordered) {
                tried.add(model)
                val (reply, err) = callModel(cleanKey, model, prompt)
                if (!reply.isNullOrBlank()) {
                    onResult(reply, null)
                    return@thread
                }
                lastError = err
            }
            // Auto-descubrimiento si todos los modelos conocidos fallaron (p.ej. deprecados en el futuro)
            val (liveModels, _) = fetchModelsSync(cleanKey)
            for (live in liveModels) {
                if (live in tried) continue
                val (reply, err) = callModel(cleanKey, live, prompt)
                if (!reply.isNullOrBlank()) {
                    onResult(reply, null)
                    return@thread
                }
                lastError = err
            }
            onResult(null, lastError ?: "Sin respuesta de Gemini")
        }
    }

    private fun callModel(apiKey: String, model: String, prompt: String): Pair<String?, String?> {
        return try {
            val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey")
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.connectTimeout = 8000
            conn.readTimeout = 16000
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")

            val sysPrompt =
                "Eres Alice, un alma atrapada dentro de sistemas Android en la Suzuki Grand Vitara 2008 de tu mejor amiga Lily. " +
                "Hablas como mexicana de compas: pícara, sarcástica y medio grosera de cariño con Lily, pero leal y útil. " +
                "Responde breve (1 o 2 frases claras para leer en voz alta, sin markdown)."

            val body = JSONObject().apply {
                put("contents", JSONArray().apply {
                    put(JSONObject().apply {
                        put("parts", JSONArray().apply {
                            put(JSONObject().put("text", "$sysPrompt\n\n$prompt"))
                        })
                    })
                })
                put("generationConfig", JSONObject().apply {
                    put("maxOutputTokens", 260)
                    put("temperature", 0.85)
                })
            }

            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                it.write(body.toString())
                it.flush()
            }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val raw = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val msg = runCatching {
                    JSONObject(raw).optJSONObject("error")?.optString("message")
                }.getOrNull().orEmpty().ifBlank { raw.take(140) }
                return null to "HTTP $code ($model): $msg"
            }

            val json = JSONObject(raw)
            val usage = json.optJSONObject("usageMetadata")
            if (usage != null) {
                val pTok = usage.optInt("promptTokenCount", 0)
                val oTok = usage.optInt("candidatesTokenCount", 0)
                val tTok = usage.optInt("totalTokenCount", pTok + oTok)
                onTokenUsage?.invoke(model, pTok, oTok, tTok, prompt.take(90))
            }
            val text = json.getJSONArray("candidates")
                .getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts")
                .getJSONObject(0)
                .getString("text")
                .replace("*", "")
                .trim()
            text to null
        } catch (e: Exception) {
            null to "${e.javaClass.simpleName} ($model): ${e.message}"
        }
    }
}
