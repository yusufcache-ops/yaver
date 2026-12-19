package com.lexi.yaver.core

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Kürenin dört hali. */
enum class OrbState { IDLE, LISTENING, THINKING, SPEAKING }

/** Panelde kart ya da uyarı olarak gösterilen durumlar. */
enum class Notice { NOT_UNDERSTOOD, NO_INTERNET, MIC_PERMISSION, NO_RECOGNIZER, SETUP, BAD_KEY, SERVER }

/** Panelde açık duran iş kartı. */
sealed class Card {
    /** Onay: "Ahmet'i arıyorum" ya da "Ahmet'e şunu gönderiyorum". [text] null ise arama. */
    data class Confirm(val contact: Contact, val text: String?, val channel: Channel?) : Card()
    /** Aynı isimde birden çok kişi: hangisi? */
    data class Choose(val query: String, val options: List<Contact>) : Card()
    /** Eksik izin: verilince iş kaldığı yerden sürer. */
    data class Permission(val permission: String, val title: String, val body: String) : Card()
}

/** Bir panel oturumu: dinle → Haiku'ya sor → sesli cevapla ya da telefon işini yap. Durumu Compose izler. */
class Assistant(ctx: Context) {
    private val app = ctx.applicationContext
    private val prefs = Prefs(app)
    private val main = Handler(Looper.getMainLooper())
    private var closed = false
    private var lastQuestion: String? = null
    private var afterSpeech: (() -> Unit)? = null
    private var afterChoice: ((Contact) -> Unit)? = null
    private var afterPermission: (() -> Unit)? = null

    var state by mutableStateOf(OrbState.IDLE); private set
    var level by mutableFloatStateOf(0f); private set
    /** Yaver konuşurken sesin yüksekliği (0..1); bilinmiyorsa -1 (telefonun sesi). */
    var voiceLevel by mutableFloatStateOf(-1f); private set
    var partial by mutableStateOf(""); private set
    var notice by mutableStateOf<Notice?>(null); private set
    var detail by mutableStateOf(""); private set
    var card by mutableStateOf<Card?>(null); private set
    val turns = mutableStateListOf<Turn>()

    private val voice = Voice(
        app,
        onLevel = { level = it },
        onPartial = { partial = it },
        onHeard = { partial = ""; level = 0f; heard(it) },
        onListenFail = { fail ->
            partial = ""; level = 0f; state = OrbState.IDLE
            // Kart açıkken sessizlik hata değildir: kart düğmeleriyle devam edilir
            if (card == null || fail != ListenFail.NOTHING_HEARD) notice = when (fail) {
                ListenFail.NOTHING_HEARD -> Notice.NOT_UNDERSTOOD
                ListenFail.INTERNET -> Notice.NO_INTERNET
                ListenFail.PERMISSION -> Notice.MIC_PERMISSION
                ListenFail.UNAVAILABLE -> Notice.NO_RECOGNIZER
                ListenFail.OTHER -> Notice.NOT_UNDERSTOOD
            }
        },
        onSpeakLevel = { voiceLevel = it },
        onSpeakDone = {
            voiceLevel = -1f
            if (state == OrbState.SPEAKING) state = OrbState.IDLE
            val next = afterSpeech; afterSpeech = null
            next?.invoke()
        },
    )

    init { Thread { voice.warmUp() }.start() }

    private fun granted(permission: String) = app.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    val micGranted get() = granted(Manifest.permission.RECORD_AUDIO)

    /** Mikrofonu açar. İzin yoksa ya da bağlantı kurulmamışsa ilgili kartı gösterir. */
    fun listen() {
        if (closed) return
        afterSpeech = null
        notice = null
        if (!prefs.ready) { notice = Notice.SETUP; return }
        if (!micGranted) { notice = Notice.MIC_PERMISSION; return }
        partial = ""
        state = OrbState.LISTENING
        voice.listen()
    }

    /** Dinlemeyi ve konuşmayı keser, bekleme haline döner. */
    fun stop() {
        afterSpeech = null
        voice.stopListening(); voice.stopSpeaking()
        partial = ""; level = 0f
        if (state != OrbState.THINKING) state = OrbState.IDLE
    }

    /** Yaver bir şey söyler; bitince [then] çalışır. */
    private fun say(text: String, then: (() -> Unit)? = null) {
        turns.add(Turn("assistant", text))
        state = OrbState.SPEAKING
        afterSpeech = then
        voice.speak(text)
    }

    /** Duyulan söz: açık bir kart varsa önce ona cevap sayılır ("evet", "vazgeç", "ikinci"). */
    private fun heard(text: String) {
        when (val c = card) {
            is Card.Confirm -> when (Phone.yesNo(text)) {
                true -> { turns.add(Turn("user", text)); confirm() }
                false -> { turns.add(Turn("user", text)); cancel() }
                null -> { card = null; send(text) }
            }
            is Card.Choose -> {
                val i = Phone.ordinal(text) ?: Phone.match(c.options, text).singleOrNull()?.let { c.options.indexOf(it) }
                when {
                    i != null && i in c.options.indices -> { turns.add(Turn("user", text)); choose(c.options[i]) }
                    Phone.yesNo(text) == false -> { turns.add(Turn("user", text)); cancel() }
                    else -> { card = null; send(text) }
                }
            }
            else -> send(text)
        }
    }

    /** Söylenen ya da yazılan soruyu Haiku'ya gönderir. */
    fun send(text: String) {
        val q = text.trim()
        if (closed || q.isEmpty() || state == OrbState.THINKING) return
        afterSpeech = null
        voice.stopListening(); voice.stopSpeaking()
        notice = null; card = null
        if (!prefs.ready) { notice = Notice.SETUP; return }
        if (turns.lastOrNull()?.let { it.role == "user" && it.text == q } != true) turns.add(Turn("user", q))
        lastQuestion = q
        state = OrbState.THINKING
        val snapshot = turns.toList()
        val endpoint = prefs.endpoint
        val key = prefs.key
        Thread {
            val result = runCatching { Brain.ask(endpoint, key, snapshot) }
            main.post {
                if (closed) return@post
                result.onSuccess { reply ->
                    val action = reply.action
                    if (action != null) run(action)
                    else {
                        History.add(app, Entry(System.currentTimeMillis(), q, reply.text))
                        say(reply.text)
                    }
                }.onFailure { e ->
                    state = OrbState.IDLE
                    val fail = (e as? BrainException)?.fail ?: BrainException.Fail.SERVER
                    detail = e.message.orEmpty()
                    notice = when (fail) {
                        BrainException.Fail.INTERNET -> Notice.NO_INTERNET
                        BrainException.Fail.SETUP -> Notice.SETUP
                        BrainException.Fail.KEY -> Notice.BAD_KEY
                        BrainException.Fail.SERVER -> Notice.SERVER
                    }
                }
            }
        }.start()
    }

    // --- Telefon işleri ---

    private fun log(result: String) {
        History.add(app, Entry(System.currentTimeMillis(), lastQuestion.orEmpty(), result))
    }

    /** İzin varsa [then] hemen çalışır; yoksa izin kartı açılır, verilince sürer. */
    private fun need(permission: String, title: String, body: String, then: () -> Unit) {
        if (granted(permission)) { then(); return }
        state = OrbState.IDLE
        afterPermission = then
        card = Card.Permission(permission, title, body)
    }

    /** Haiku'nun istediği işi başlatır. */
    private fun run(action: Action) {
        when (action) {
            is Action.OpenApp -> {
                val hit = Phone.matchApp(Phone.apps(app), action.name)
                if (hit == null) say("${action.name} adında bir uygulama bulamadım.")
                else { log("Uygulama · ${hit.first}"); say("${hit.first} açılıyor.") { Phone.openApp(app, hit.second) } }
            }
            is Action.Call -> person(action.who) { c -> ask(Card.Confirm(c, null, null)) }
            is Action.Message -> person(action.who) { c -> ask(Card.Confirm(c, action.text, action.channel ?: prefs.channel)) }
        }
    }

    /** Adı rehberde bulur: tek kişiyse [then], birden çoksa seçme kartı, yoksa söyler. */
    private fun person(who: String, then: (Contact) -> Unit) {
        if (Phone.isNumber(who)) { then(Contact(who, who, "Numara")); return }
        need(Manifest.permission.READ_CONTACTS, "Rehber izni kapalı", "${Phone.accusative(who)} bulabilmem için rehbere erişmem gerekiyor.") {
            val hits = Phone.match(Phone.contacts(app), who)
            when (hits.size) {
                0 -> say("Rehberde $who adında birini bulamadım.")
                1 -> then(hits[0])
                else -> {
                    afterChoice = then
                    card = Card.Choose(who, hits.take(5))
                    say("Birden fazla $who var. Hangisi?") { if (card is Card.Choose) listen() }
                }
            }
        }
    }

    /** Onay kartını açar ve onayı sesle de sorar. */
    private fun ask(c: Card.Confirm) {
        card = c
        val first = c.contact.name.substringBefore(' ')
        val line = if (c.text == null) "${Phone.accusative(first)} arıyorum, onaylıyor musun?" else "${Phone.dative(first)} şunu gönderiyorum: ${c.text} Onaylıyor musun?"
        say(line) { if (card is Card.Confirm) listen() }
    }

    /** Kişi seçme kartında bir kişi seçildi. */
    fun choose(contact: Contact) {
        val next = afterChoice ?: return
        afterChoice = null; card = null
        stop()
        next(contact)
    }

    /** Onay verildi (düğme ya da "evet"): işi yapar. */
    fun confirm() {
        val c = card as? Card.Confirm ?: return
        stop()
        card = null
        val name = c.contact.name
        when {
            c.text == null -> need(Manifest.permission.CALL_PHONE, "Arama izni kapalı", "Senin yerine arayabilmem için arama iznine ihtiyacım var.") {
                log("Arama · $name")
                say("Arıyorum.") { if (!Phone.call(app, c.contact.number)) say("Aramayı başlatamadım.") }
            }
            c.channel == Channel.SMS -> need(Manifest.permission.SEND_SMS, "SMS izni kapalı", "Mesaj gönderebilmem için SMS iznine ihtiyacım var.") {
                if (Phone.sms(app, c.contact.number, c.text)) { log("SMS · ${Phone.dative(name)} gönderildi"); say("Mesajı gönderdim.") }
                else say("Mesajı gönderemedim.")
            }
            !Phone.hasWhatsapp(app) -> say("Telefonda WhatsApp yüklü değil.")
            Phone.whatsappNumber(c.contact.number) == null -> say("$name için numarayı WhatsApp'a uygun bulamadım.")
            else -> {
                log("WhatsApp · ${Phone.dative(name)} mesaj")
                say(if (KeyService.enabled(app)) "WhatsApp'tan gönderiyorum." else "WhatsApp'ı açıyorum, Gönder'e sen bas.") {
                    if (!Phone.whatsapp(app, c.contact.number, c.text)) say("WhatsApp'ı açamadım.")
                }
            }
        }
    }

    /** Açık kart kapatılır, iş yapılmaz. */
    fun cancel() {
        val had = card
        stop()
        card = null; afterChoice = null; afterPermission = null
        if (had is Card.Confirm || had is Card.Choose) say("Vazgeçtim.")
    }

    /** İzin penceresinin sonucu: verildiyse iş kaldığı yerden sürer. */
    fun permissionResult(granted: Boolean) {
        val next = afterPermission
        afterPermission = null; card = null
        if (granted) next?.invoke() else say("İzin olmadan bunu yapamam.")
    }

    /** Son soruyu yeniden dener (internet kartındaki "Tekrar dene"). */
    fun retry() {
        val q = lastQuestion
        if (q == null) listen() else send(q)
    }

    fun dismissNotice() { notice = null }

    fun close() {
        closed = true
        afterSpeech = null
        voice.release()
    }
}
