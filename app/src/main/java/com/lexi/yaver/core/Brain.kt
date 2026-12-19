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

/** Haiku'nun cevabı: söylenecek [text] ve varsa yapılacak telefon işi. */
data class Reply(val text: String, val action: Action?)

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
            "Cevapların sesli okunacak: kısa ve doğal konuş, bir iki cümleyi geçme. Günlük, akıcı Türkçe kullan; " +
            "liste, başlık, yıldız, emoji, parantez ve kısaltma kullanma; sayıları, saatleri ve tarihleri yazıyla yaz " +
            "(örneğin 07:30 yerine yedi buçuk); yabancı kelime yerine Türkçesini seç. " +
            "Telefonda şunları yapabilirsin: birini aramak, SMS ya da WhatsApp mesajı göndermek, uygulama açmak. " +
            "Bunlar istenince hiçbir şey yazmadan ilgili aracı çağır; onayı ve sonucu telefon kendisi söyler. " +
            "Kişi adını ek almamış haliyle ver (Ahmet'i ara → Ahmet). Kullanıcı ad yerine kardeşim, annem, patronum, eşim gibi bir yakınlık ya da lakap söylerse adını sorma: söylediği sözü kişi alanına aynen yaz (kardeşim), telefon kimi kastettiğini bilir ya da kendisi sorar. Mesaj metnini kullanıcının ağzından, düzgün yazımla yaz. " +
            "Kullanıcı mesajın hangi uygulamadan gideceğini söylemediyse uygulama alanını boş bırak. " +
            "Alarm, fotoğraf, ayarlar gibi diğer telefon işleri henüz bağlı değil: istenirse bunu kısaca söyle, yapmış gibi davranma. " +
            "Bilmediğin şeyi uydurma. Şu an: $date."
    }

    private fun tool(name: String, description: String, required: List<String>, vararg props: Pair<String, JSONObject>): JSONObject {
        val p = JSONObject()
        props.forEach { p.put(it.first, it.second) }
        return JSONObject().put("name", name).put("description", description)
            .put("input_schema", JSONObject().put("type", "object").put("properties", p).put("required", JSONArray(required)))
    }

    private fun text(description: String) = JSONObject().put("type", "string").put("description", description)

    /** Haiku'nun çağırabileceği telefon işleri. */
    fun tools(): JSONArray = JSONArray()
        .put(tool("ara", "Rehberdeki bir kişiyi ya da bir numarayı telefonla arar.", listOf("kisi"), "kisi" to text("Kişinin adı (ek almamış) ya da telefon numarası")))
        .put(tool("mesaj_gonder", "Bir kişiye SMS ya da WhatsApp mesajı gönderir.", listOf("kisi", "metin"),
            "kisi" to text("Kişinin adı (ek almamış) ya da telefon numarası"),
            "metin" to text("Gönderilecek mesajın tam metni"),
            "uygulama" to JSONObject().put("type", "string").put("enum", JSONArray(listOf("sms", "whatsapp"))).put("description", "Yalnız kullanıcı söylediyse")))
        .put(tool("uygulama_ac", "Telefonda yüklü bir uygulamayı açar.", listOf("ad"), "ad" to text("Uygulamanın adı")))

    /** İstek gövdesi. Konuşma en çok son 12 satırla, "user" satırıyla başlayacak ve roller sırayla gidecek şekilde gönderilir. */
    fun buildBody(turns: List<Turn>, system: String): String {
        var recent = turns.takeLast(MAX_TURNS)
        while (recent.isNotEmpty() && recent.first().role != "user") recent = recent.drop(1)
        // Art arda aynı rolden iki satır kabul edilmez: birleştirilir
        val merged = ArrayList<Turn>()
        for (t in recent) {
            val last = merged.lastOrNull()
            if (last != null && last.role == t.role) merged[merged.size - 1] = Turn(t.role, last.text + "\n" + t.text) else merged.add(t)
        }
        val messages = JSONArray()
        merged.forEach { messages.put(JSONObject().put("role", it.role).put("content", it.text)) }
        return JSONObject().put("system", system).put("max_tokens", 400).put("messages", messages).put("tools", tools()).toString()
    }

    /** Anthropic yanıtındaki metin parçalarını birleştirir. */
    fun parseReply(json: String): String = parse(json).text

    /** Yanıt: söylenecek metin ve varsa istenen telefon işi. */
    fun parse(json: String): Reply {
        val content = JSONObject(json).optJSONArray("content") ?: return Reply("", null)
        val sb = StringBuilder()
        var action: Action? = null
        for (i in 0 until content.length()) {
            val part = content.getJSONObject(i)
            when (part.optString("type")) {
                "text" -> sb.append(part.optString("text"))
                "tool_use" -> if (action == null) {
                    val input = part.optJSONObject("input") ?: JSONObject()
                    action = when (part.optString("name")) {
                        "ara" -> input.optString("kisi").takeIf { it.isNotBlank() }?.let { Action.Call(it) }
                        "mesaj_gonder" -> if (input.optString("kisi").isBlank() || input.optString("metin").isBlank()) null else Action.Message(
                            input.optString("kisi"), input.optString("metin").trim(),
                            when (input.optString("uygulama")) { "sms" -> Channel.SMS; "whatsapp" -> Channel.WHATSAPP; else -> null },
                        )
                        "uygulama_ac" -> input.optString("ad").takeIf { it.isNotBlank() }?.let { Action.OpenApp(it) }
                        else -> null
                    }
                }
            }
        }
        return Reply(sb.toString().trim(), action)
    }

    /** Ağ çağrısı: arka plan iş parçacığından çağrılır. */
    fun ask(endpoint: String, key: String, turns: List<Turn>): Reply {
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
            val reply = parse(c.inputStream.bufferedReader().readText())
            if (reply.text.isEmpty() && reply.action == null) throw BrainException(BrainException.Fail.SERVER, "boş yanıt")
            return reply
        } catch (e: IOException) {
            throw BrainException(BrainException.Fail.INTERNET, e.message)
        } finally {
            c.disconnect()
        }
    }
}
