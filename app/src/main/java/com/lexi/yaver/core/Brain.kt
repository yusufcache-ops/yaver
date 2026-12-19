package com.lexi.yaver.core

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Konuşmanın bir satırı: "user" (sen) ya da "assistant" (Yaver). */
data class Turn(val role: String, val text: String)

/** Haiku'ya ulaşılamadığında nedenini taşır. */
class BrainException(val fail: Fail, message: String? = null) : Exception(message) {
    enum class Fail { INTERNET, SETUP, KEY, SERVER }
}

/**
 * Yaver'in beyni: Claude Haiku. İstek doğrudan Anthropic'e değil, Supabase Edge Function'a gider
 * (supabase/functions/yaver); Anthropic anahtarı orada durur, telefonda yalnız bağlantı parolası vardır.
 */
object Brain {
    private const val MAX_TURNS = 12

    fun system(now: Date = Date()): String {
        val date = SimpleDateFormat("d MMMM yyyy EEEE, HH:mm", Locale("tr", "TR")).format(now)
        return "Senin adın Yaver. Kullanıcının telefonundaki kişisel sesli asistansın. Türkçe konuş. " +
            "Cevapların sesli okunacak: kısa ve doğal konuş, bir iki cümleyi geçme; liste, başlık, yıldız, emoji kullanma. " +
            "Şu an yalnızca sohbet edebilir ve soru cevaplayabilirsin. Arama, mesaj, alarm, fotoğraf gibi telefon işleri " +
            "henüz bağlı değil: istenirse bunu kısaca söyle, yapmış gibi davranma. Bilmediğin şeyi uydurma. " +
            "Şu an: $date."
    }

    /** İstek gövdesi. Konuşma en çok son 12 satırla ve "user" satırıyla başlayacak şekilde gönderilir. */
    fun buildBody(turns: List<Turn>, system: String): String {
        var recent = turns.takeLast(MAX_TURNS)
        while (recent.isNotEmpty() && recent.first().role != "user") recent = recent.drop(1)
        val messages = JSONArray()
        recent.forEach { messages.put(JSONObject().put("role", it.role).put("content", it.text)) }
        return JSONObject().put("system", system).put("max_tokens", 400).put("messages", messages).toString()
    }

    /** Anthropic yanıtındaki metin parçalarını birleştirir. */
    fun parseReply(json: String): String {
        val content = JSONObject(json).optJSONArray("content") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until content.length()) {
            val part = content.getJSONObject(i)
            if (part.optString("type") == "text") sb.append(part.optString("text"))
        }
        return sb.toString().trim()
    }

    /** Ağ çağrısı: arka plan iş parçacığından çağrılır. */
    fun ask(endpoint: String, key: String, turns: List<Turn>): String {
        if (endpoint.isBlank() || key.isBlank()) throw BrainException(BrainException.Fail.SETUP)
        val c = try {
            (URL(endpoint.trim()).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 10_000
                readTimeout = 30_000
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("x-yaver-key", key.trim())
            }
        } catch (e: Exception) {
            throw BrainException(BrainException.Fail.SETUP, e.message) // adres bozuk
        }
        try {
            c.outputStream.use { it.write(buildBody(turns, system()).toByteArray()) }
            val code = c.responseCode
            if (code == 401 || code == 403) throw BrainException(BrainException.Fail.KEY)
            if (code == 404) throw BrainException(BrainException.Fail.SETUP, "HTTP 404")
            if (code != 200) {
                val err = c.errorStream?.bufferedReader()?.readText().orEmpty().take(200)
                throw BrainException(BrainException.Fail.SERVER, "HTTP $code $err")
            }
            val text = parseReply(c.inputStream.bufferedReader().readText())
            if (text.isEmpty()) throw BrainException(BrainException.Fail.SERVER, "boş yanıt")
            return text
        } catch (e: IOException) {
            throw BrainException(BrainException.Fail.INTERNET, e.message)
        } finally {
            c.disconnect()
        }
    }
}
