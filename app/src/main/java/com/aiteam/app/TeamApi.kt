package com.aiteam.app

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class TeamApi {
    private val http = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS).readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS).build()
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    suspend fun ask(provider: Provider, config: ProviderConfig, prompt: String): String = withContext(Dispatchers.IO) {
        require(config.apiKey.isNotBlank()) { "أضف مفتاح ${provider.title} من الإعدادات أولاً." }
        val (url, body, headers) = when (provider) {
            Provider.OPENAI -> Triple("https://api.openai.com/v1/responses", openAiBody(config.model, prompt), mapOf("Authorization" to "Bearer ${config.apiKey}"))
            Provider.CLAUDE -> Triple("https://api.anthropic.com/v1/messages", claudeBody(config.model, prompt), mapOf("x-api-key" to config.apiKey, "anthropic-version" to "2023-06-01"))
            Provider.GEMINI -> Triple("https://generativelanguage.googleapis.com/v1beta/models/${config.model}:generateContent?key=${config.apiKey}", geminiBody(prompt), emptyMap())
        }
        val builder = Request.Builder().url(url).post(body.toString().toRequestBody(jsonType))
            .header("Content-Type", "application/json")
        headers.forEach { (k, v) -> builder.header(k, v) }
        http.newCall(builder.build()).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val detail = try { JsonParser.parseString(raw).asJsonObject.getAsJsonObject("error")?.get("message")?.asString } catch (_: Exception) { null }
                throw IllegalStateException("${provider.title}: ${detail ?: "HTTP ${response.code}"}")
            }
            extract(provider, JsonParser.parseString(raw).asJsonObject)
        }
    }

    private fun openAiBody(model: String, prompt: String) = JsonObject().apply {
        addProperty("model", model); addProperty("input", prompt)
    }
    private fun claudeBody(model: String, prompt: String) = JsonObject().apply {
        addProperty("model", model); addProperty("max_tokens", 1800)
        add("messages", JsonArray().apply { add(JsonObject().apply { addProperty("role", "user"); addProperty("content", prompt) }) })
    }
    private fun geminiBody(prompt: String) = JsonObject().apply {
        add("contents", JsonArray().apply { add(JsonObject().apply { add("parts", JsonArray().apply { add(JsonObject().apply { addProperty("text", prompt) }) }) }) })
    }
    private fun extract(provider: Provider, root: JsonObject): String = when (provider) {
        Provider.OPENAI -> {
            val output = root.getAsJsonArray("output") ?: throw IllegalStateException("رد OpenAI غير متوقع")
            output.flatMap { item ->
                val obj = item.asJsonObject
                (obj.getAsJsonArray("content") ?: JsonArray()).mapNotNull { part ->
                    val p = part.asJsonObject
                    if (p.has("text")) p.get("text").asString else null
                }
            }.joinToString("\n").ifBlank { "لم يرجع النموذج نصاً." }
        }
        Provider.CLAUDE -> (root.getAsJsonArray("content") ?: JsonArray()).mapNotNull { part ->
            part.asJsonObject.get("text")?.asString
        }.joinToString("\n").ifBlank { "لم يرجع النموذج نصاً." }
        Provider.GEMINI -> root.getAsJsonArray("candidates")?.firstOrNull()?.asJsonObject
            ?.getAsJsonObject("content")?.getAsJsonArray("parts")?.mapNotNull { it.asJsonObject.get("text")?.asString }
            ?.joinToString("\n")?.ifBlank { "لم يرجع النموذج نصاً." } ?: "لم يرجع Gemini نصاً."
    }
}
