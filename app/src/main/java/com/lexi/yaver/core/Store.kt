package com.lexi.yaver.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Calendar

/** Ayarlar: Haiku bağlantısının adresi ve parolası yalnız telefonda durur. */
class Prefs(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("yaver", Context.MODE_PRIVATE)

    var endpoint: String
        get() = sp.getString("endpoint", "") ?: ""
        set(v) = sp.edit().putString("endpoint", v.trim()).apply()

    var key: String
        get() = sp.getString("key", "") ?: ""
        set(v) = sp.edit().putString("key", v.trim()).apply()

    /** Uygulama söylenmezse mesajın gideceği yol. */
    var channel: Channel
        get() = if (sp.getString("channel", "whatsapp") == "sms") Channel.SMS else Channel.WHATSAPP
        set(v) = sp.edit().putString("channel", if (v == Channel.SMS) "sms" else "whatsapp").apply()

    /** Yaver'in sesi: telefonun sesli okumasındaki Türkçe sesin adı (boşsa varsayılan). */
    var ttsVoice: String
        get() = sp.getString("tts_voice", "") ?: ""
        set(v) = sp.edit().putString("tts_voice", v).apply()

    /** Öğrenilen lakaplar: sadeleştirilmiş söz ("kardesim") → rehberdeki kişi. Yalnız telefonda durur. */
    var aliases: Map<String, Contact>
        get() = runCatching {
            val o = JSONObject(sp.getString("aliases", "{}") ?: "{}")
            o.keys().asSequence().associateWith { k -> o.getJSONObject(k).let { Contact(it.getString("name"), it.getString("number"), it.optString("kind", "Telefon")) } }
        }.getOrDefault(emptyMap())
        set(v) {
            val o = JSONObject()
            v.forEach { (k, c) -> o.put(k, JSONObject().put("name", c.name).put("number", c.number).put("kind", c.kind)) }
            sp.edit().putString("aliases", o.toString()).apply()
        }

    val ready get() = endpoint.isNotBlank() && key.isNotBlank()
}

/** Geçmişteki bir soru ve cevabı. */
data class Entry(val time: Long, val question: String, val answer: String)

/** Konuşma geçmişi: uygulamanın kendi klasöründe tek JSON dosyası, en yeni en üstte, en çok 300 kayıt. */
object History {
    private const val MAX = 300
    private fun file(ctx: Context) = File(ctx.applicationContext.filesDir, "gecmis.json")

    fun parse(json: String): List<Entry> = try {
        val a = JSONArray(json)
        (0 until a.length()).map { a.getJSONObject(it) }.map { Entry(it.getLong("t"), it.getString("q"), it.getString("a")) }
    } catch (e: Exception) {
        emptyList()
    }

    fun encode(list: List<Entry>): String {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("t", it.time).put("q", it.question).put("a", it.answer)) }
        return a.toString()
    }

    @Synchronized
    fun load(ctx: Context): List<Entry> = file(ctx).takeIf { it.exists() }?.let { parse(it.readText()) } ?: emptyList()

    @Synchronized
    fun add(ctx: Context, e: Entry) {
        file(ctx).writeText(encode((listOf(e) + load(ctx)).take(MAX)))
    }

    @Synchronized
    fun clear(ctx: Context) {
        file(ctx).delete()
    }

    /** Gün başlığı: BUGÜN, DÜN ya da "17 ARALIK". */
    fun dayLabel(time: Long, now: Long): String {
        val d = Calendar.getInstance().apply { timeInMillis = time }
        val n = Calendar.getInstance().apply { timeInMillis = now }
        fun same(a: Calendar, b: Calendar) = a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
        if (same(d, n)) return "BUGÜN"
        n.add(Calendar.DAY_OF_YEAR, -1)
        if (same(d, n)) return "DÜN"
        val months = listOf("OCAK", "ŞUBAT", "MART", "NİSAN", "MAYIS", "HAZİRAN", "TEMMUZ", "AĞUSTOS", "EYLÜL", "EKİM", "KASIM", "ARALIK")
        return "${d.get(Calendar.DAY_OF_MONTH)} ${months[d.get(Calendar.MONTH)]}"
    }
}
