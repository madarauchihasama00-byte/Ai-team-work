package com.aiteam.app

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.UUID

enum class Provider(val title: String, val defaultModel: String) {
    OPENAI("ChatGPT", "gpt-4.1-mini"),
    CLAUDE("Claude · نائب المدير", "claude-3-5-haiku-latest"),
    GEMINI("Gemini", "gemini-2.0-flash")
}

data class ChatMessage(val id: String = UUID.randomUUID().toString(), val speaker: String,
                      val text: String, val timestamp: Long = System.currentTimeMillis())
data class TeamChat(val id: String = UUID.randomUUID().toString(), var title: String,
                   val messages: MutableList<ChatMessage> = mutableListOf(),
                   val updatedAt: Long = System.currentTimeMillis())
data class ProviderConfig(val apiKey: String = "", val model: String)

class ChatRepository(private val context: android.content.Context) {
    private val prefs = context.getSharedPreferences("ai_team_data", 0)
    private val gson = Gson()
    private val secure = SecureStore(context)
    private val listType = object : TypeToken<MutableList<TeamChat>>() {}.type

    fun chats(): MutableList<TeamChat> = try {
        gson.fromJson<MutableList<TeamChat>>(prefs.getString("chats", "[]"), listType) ?: mutableListOf()
    } catch (_: Exception) { mutableListOf() }

    fun saveChats(chats: List<TeamChat>) { prefs.edit().putString("chats", gson.toJson(chats)).apply() }
    fun config(provider: Provider) = ProviderConfig(secure.get("key_${provider.name}"),
        prefs.getString("model_${provider.name}", provider.defaultModel) ?: provider.defaultModel)
    fun saveConfig(provider: Provider, key: String, model: String) {
        secure.put("key_${provider.name}", key.trim())
        prefs.edit().putString("model_${provider.name}", model.trim().ifBlank { provider.defaultModel }).apply()
    }
}
