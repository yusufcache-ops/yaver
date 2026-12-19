package com.lexi.yaver.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.telephony.SmsManager

/** Rehberden bir kişi ve aranacak numarası. */
data class Contact(val name: String, val number: String, val kind: String)

/** Mesajın gideceği yol. */
enum class Channel(val title: String) { SMS("SMS"), WHATSAPP("WhatsApp") }

/** Haiku'nun istediği telefon işi. */
sealed class Action {
    data class Call(val who: String) : Action()
    data class Message(val who: String, val text: String, val channel: Channel?) : Action()
    data class OpenApp(val name: String) : Action()
}

/** Telefon işleri: rehberde arama, arama başlatma, SMS, WhatsApp, uygulama açma. Saf yardımcılar testlidir. */
object Phone {
    const val WHATSAPP = "com.whatsapp"
    private val back = "aıou"
    private val vowels = "aeıioöuü"

    /** Karşılaştırma için sadeleştirir: küçük harf, Türkçe harfler düz, kesme işaretinden sonrası atılır ("Ahmet'i" → "ahmet"). */
    fun fold(s: String): String = s.trim().lowercase(java.util.Locale("tr", "TR"))
        .split(' ').joinToString(" ") { it.substringBefore('\'').substringBefore('’') }
        .map { when (it) { 'ı' -> 'i'; 'ş' -> 's'; 'ğ' -> 'g'; 'ü' -> 'u'; 'ö' -> 'o'; 'ç' -> 'c'; 'â' -> 'a'; 'î' -> 'i'; 'û' -> 'u'; else -> it } }
        .joinToString("").filter { it.isLetterOrDigit() || it == ' ' }.split(' ').filter { it.isNotEmpty() }.joinToString(" ")

    /** Söylenen şey doğrudan bir telefon numarası mı. */
    fun isNumber(s: String) = s.count { it.isDigit() } >= 7 && s.all { it.isDigit() || it in "+ ()-" }

    /**
     * Rehberde [query] ile eşleşenler: sorgudaki her kelime, kişinin adındaki bir kelimenin başı olmalı.
     * Adı sorguyla tam aynı olan varsa yalnız onlar döner. Aynı kişinin birden çok numarası varsa cep numarası seçilir.
     */
    fun match(contacts: List<Contact>, query: String): List<Contact> {
        val q = fold(query).split(' ').filter { it.isNotEmpty() }
        if (q.isEmpty()) return emptyList()
        val hits = contacts.filter { c -> val n = fold(c.name).split(' '); q.all { t -> n.any { it.startsWith(t) } } }
        val exact = hits.filter { fold(it.name) == q.joinToString(" ") }
        return (exact.ifEmpty { hits }).groupBy { fold(it.name) }.values
            .map { same -> same.firstOrNull { it.kind == "Cep telefonu" } ?: same.first() }
            .sortedBy { it.name }
    }

    /**
     * Öğrenilmiş lakaplarda ("kardeşim", "patron") [who] için kayıtlı olanı bulur.
     * "kardeş" ile "kardeşim" aynı sayılır: biri diğerinin başıysa ve aradaki fark en çok iki harfse.
     */
    fun alias(known: Map<String, Contact>, who: String): Contact? {
        val q = fold(who)
        if (q.isEmpty()) return null
        known[q]?.let { return it }
        return known.entries.firstOrNull { (k, _) -> (k.startsWith(q) || q.startsWith(k)) && kotlin.math.abs(k.length - q.length) <= 2 }?.value
    }

    /** Baş harfler: "Ahmet Yılmaz" → "AY". */
    fun initials(name: String) = name.split(' ').filter { it.isNotEmpty() }.take(2).joinToString("") { it.first().uppercase() }

    private fun lastVowel(word: String) = word.lowercase(java.util.Locale("tr", "TR")).lastOrNull { it in vowels }

    /** Yönelme eki: Ahmet'e, Murat'a, Ayşe'ye, Fatma'ya. */
    fun dative(name: String): String {
        val v = lastVowel(name) ?: return "$name'e"
        val e = if (v in back) "a" else "e"
        return "$name'" + (if (name.last().lowercaseChar() in vowels) "y" else "") + e
    }

    /** Belirtme eki: Ahmet'i, Murat'ı, Ayşe'yi, Uğur'u, Gül'ü. */
    fun accusative(name: String): String {
        val v = lastVowel(name) ?: return "$name'i"
        val e = when (v) { 'a', 'ı' -> "ı"; 'o', 'u' -> "u"; 'ö', 'ü' -> "ü"; else -> "i" }
        return "$name'" + (if (name.last().lowercaseChar() in vowels) "y" else "") + e
    }

    /** WhatsApp bağlantısı için numara: yalnız rakam, ülke koduyla. Türkiye numaraları 90 ile tamamlanır. */
    fun whatsappNumber(number: String): String? {
        val plus = number.trim().startsWith("+")
        var d = number.filter { it.isDigit() }
        if (d.startsWith("00")) return d.drop(2).takeIf { it.length >= 10 }
        if (plus) return d.takeIf { it.length >= 10 }
        if (d.startsWith("0")) d = d.drop(1)
        return when {
            d.length == 10 && d.startsWith("5") -> "90$d"
            d.length == 12 && d.startsWith("90") -> d
            else -> null
        }
    }

    /** Onay sorusuna verilen sesli cevap: evet → true, hayır → false, başka bir şey → null. */
    fun yesNo(text: String): Boolean? {
        val t = fold(text).split(' ')
        if (t.any { it in setOf("hayir", "vazgec", "vazgectim", "iptal", "gonderme", "arama", "bosver", "dur", "yok") }) return false
        if (t.any { it in setOf("evet", "gonder", "onayla", "onayliyorum", "tamam", "ara", "olur", "yap", "aynen", "he") }) return true
        return null
    }

    /** "Birinci", "ikinci", "3" → sıra (0'dan). */
    fun ordinal(text: String): Int? {
        val words = listOf(listOf("birinci", "ilk", "bir", "1"), listOf("ikinci", "iki", "2"), listOf("ucuncu", "uc", "3"), listOf("dorduncu", "dort", "4"), listOf("besinci", "bes", "5"))
        val t = fold(text).split(' ')
        return words.indexOfFirst { w -> t.any { it in w } }.takeIf { it >= 0 }
    }

    /** Uygulama adları içinde [query] ile en iyi eşleşenin paket adı. */
    fun matchApp(apps: List<Pair<String, String>>, query: String): Pair<String, String>? {
        val q = fold(query)
        if (q.isEmpty()) return null
        return apps.firstOrNull { fold(it.first) == q }
            ?: apps.filter { fold(it.first).startsWith(q) }.minByOrNull { it.first.length }
            ?: apps.filter { fold(it.first).contains(q) }.minByOrNull { it.first.length }
    }

    // --- Telefona dokunan kısım ---

    /** Rehberdeki numarası olan kişiler (rehber izni gerekir). */
    fun contacts(ctx: Context): List<Contact> {
        val out = ArrayList<Contact>()
        val cols = arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.TYPE)
        ctx.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, cols, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val name = c.getString(0) ?: continue
                val number = c.getString(1) ?: continue
                val kind = when (c.getInt(2)) {
                    ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE, ContactsContract.CommonDataKinds.Phone.TYPE_WORK_MOBILE -> "Cep telefonu"
                    ContactsContract.CommonDataKinds.Phone.TYPE_WORK -> "İş"
                    ContactsContract.CommonDataKinds.Phone.TYPE_HOME -> "Ev"
                    else -> "Telefon"
                }
                out.add(Contact(name, number, kind))
            }
        }
        return out
    }

    /** Ana ekranda görünen uygulamalar: ad → paket. */
    fun apps(ctx: Context): List<Pair<String, String>> {
        val pm = ctx.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(launcher, 0).map { it.loadLabel(pm).toString() to it.activityInfo.packageName }
            .filter { it.second != ctx.packageName }.distinctBy { it.second }
    }

    fun openApp(ctx: Context, pkg: String): Boolean {
        val i = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        return runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }

    /** Aramayı doğrudan başlatır (arama izni gerekir). */
    fun call(ctx: Context, number: String): Boolean =
        runCatching { ctx.startActivity(Intent(Intent.ACTION_CALL, Uri.fromParts("tel", number, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess

    /** SMS'i doğrudan gönderir (SMS izni gerekir). */
    fun sms(ctx: Context, number: String, text: String): Boolean = runCatching {
        val sm = ctx.getSystemService(SmsManager::class.java)
        sm.sendMultipartTextMessage(number, null, sm.divideMessage(text), null, null)
    }.isSuccess

    fun hasWhatsapp(ctx: Context) = runCatching { ctx.packageManager.getPackageInfo(WHATSAPP, 0) }.isSuccess

    /**
     * WhatsApp'ta kişinin sohbetini mesaj yazılı olarak açar. Erişilebilirlik servisi açıksa Gönder'e o basar,
     * değilse Gönder'e kullanıcı basar.
     */
    fun whatsapp(ctx: Context, number: String, text: String): Boolean {
        val n = whatsappNumber(number) ?: return false
        val uri = Uri.parse("https://wa.me/$n").buildUpon().appendQueryParameter("text", text).build()
        KeyService.armSend()
        return runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage(WHATSAPP).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }
}
