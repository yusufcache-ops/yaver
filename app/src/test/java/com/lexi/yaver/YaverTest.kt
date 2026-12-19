package com.lexi.yaver

import com.lexi.yaver.core.Action
import com.lexi.yaver.core.Brain
import com.lexi.yaver.core.Channel
import com.lexi.yaver.core.Contact
import com.lexi.yaver.core.Phone
import com.lexi.yaver.core.DoublePress
import com.lexi.yaver.core.Entry
import com.lexi.yaver.core.History
import com.lexi.yaver.core.ListenFail
import com.lexi.yaver.core.Turn
import com.lexi.yaver.core.Voice
import com.lexi.yaver.update.Updater
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar

class YaverTest {
    @Test fun `istek gövdesi user ile başlar ve son 12 satırı taşır`() {
        val turns = (1..15).map { Turn(if (it % 2 == 0) "user" else "assistant", "s$it") }
        val body = JSONObject(Brain.buildBody(turns, "sistem"))
        val m = body.getJSONArray("messages")
        assertEquals("sistem", body.getString("system"))
        assertEquals("user", m.getJSONObject(0).getString("role"))
        assertEquals("s4", m.getJSONObject(0).getString("content"))
        assertEquals(12, m.length())
        assertEquals("s15", m.getJSONObject(11).getString("content"))
        assertTrue(body.getJSONArray("tools").length() > 0)
    }

    @Test fun `yanıttaki metin parçaları birleşir, metin olmayanlar atlanır`() {
        val json = """{"content":[{"type":"text","text":"Merhaba, "},{"type":"tool_use","id":"x"},{"type":"text","text":"buyur. "}]}"""
        assertEquals("Merhaba, buyur.", Brain.parseReply(json))
        assertEquals("", Brain.parseReply("""{"error":{"message":"x"}}"""))
    }

    @Test fun `geçmiş yazılıp geri okunur, bozuk dosya boş döner`() {
        val list = listOf(Entry(2L, "Saat kaç?", "Üç."), Entry(1L, "Merhaba \"Yaver\"", "Merhaba."))
        assertEquals(list, History.parse(History.encode(list)))
        assertEquals(emptyList<Entry>(), History.parse("bozuk"))
    }

    @Test fun `gün başlıkları`() {
        val now = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 19, 10, 0, 0) }
        fun at(day: Int, hour: Int) = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, day, hour, 0, 0) }.timeInMillis
        assertEquals("BUGÜN", History.dayLabel(at(19, 1), now.timeInMillis))
        assertEquals("DÜN", History.dayLabel(at(18, 23), now.timeInMillis))
        assertEquals("17 ARALIK", History.dayLabel(at(17, 12), now.timeInMillis))
    }

    @Test fun `ses seviyesi 0 ile 1 arasına sıkışır`() {
        assertEquals(0f, Voice.level(-5f), 0.001f)
        assertEquals(0.5f, Voice.level(4f), 0.001f)
        assertEquals(1f, Voice.level(30f), 0.001f)
    }

    @Test fun `dinleme hataları doğru sınıflanır`() {
        assertEquals(ListenFail.NOTHING_HEARD, Voice.failOf(7))
        assertEquals(ListenFail.NOTHING_HEARD, Voice.failOf(6))
        assertEquals(ListenFail.INTERNET, Voice.failOf(2))
        assertEquals(ListenFail.PERMISSION, Voice.failOf(9))
    }

    @Test fun `güncelleme yalnız daha yeni sürümde çıkar`() {
        val json = """{"tag_name":"build-7","name":"Yaver 0.1.7","body":"notlar","assets":[{"name":"yaver-7.apk","browser_download_url":"https://x/y.apk","size":10}]}"""
        assertEquals("0.1.7", Updater.parseRelease(json, 6)?.name)
        assertNull(Updater.parseRelease(json, 7))
    }

    @Test fun `çift basış yalnız 450 ms içindeki ikinci basışta tetiklenir`() {
        val d = DoublePress()
        assertFalse(d.press(1000)); assertTrue(d.press(1300))
        assertFalse(d.press(1500)) // üçüncü basış yeni sayım
        assertFalse(d.press(2100)) // 600 ms sonra: geç
        assertTrue(d.press(2400))
        d.reset(); assertFalse(d.press(2500))
    }

    private val book = listOf(
        Contact("Ahmet Yılmaz", "0532 111 22 33", "Cep telefonu"), Contact("Ahmet Yılmaz", "0342 111 22 33", "Ev"),
        Contact("Ahmet Kaya", "0533 000 00 00", "İş"), Contact("Ayşe Öztürk", "+90 505 123 45 67", "Cep telefonu"), Contact("Annem", "05051112233", "Cep telefonu"),
    )

    @Test fun `rehberde ad eşleşmesi`() {
        assertEquals(listOf("Ahmet Kaya", "Ahmet Yılmaz"), Phone.match(book, "Ahmet").map { it.name })
        assertEquals("0532 111 22 33", Phone.match(book, "ahmet yilmaz").single().number) // aynı kişide cep numarası seçilir
        assertEquals("Ayşe Öztürk", Phone.match(book, "AYSE").single().name)
        assertEquals("Ahmet Kaya", Phone.match(book, "Ahmet'i Kaya").single().name)
        assertEquals("Annem", Phone.match(book, "Anne").single().name)
        assertEquals(emptyList<Contact>(), Phone.match(book, "Mehmet"))
    }

    @Test fun `isimlere doğru ek gelir`() {
        assertEquals(listOf("Ahmet'e", "Murat'a", "Ayşe'ye", "Fatma'ya", "Gül'e"), listOf("Ahmet", "Murat", "Ayşe", "Fatma", "Gül").map(Phone::dative))
        assertEquals(listOf("Ahmet'i", "Murat'ı", "Ayşe'yi", "Uğur'u", "Gül'ü", "Fatma'yı"), listOf("Ahmet", "Murat", "Ayşe", "Uğur", "Gül", "Fatma").map(Phone::accusative))
    }

    @Test fun `WhatsApp numarası ülke koduyla tamamlanır`() {
        assertEquals("905321112233", Phone.whatsappNumber("0532 111 22 33"))
        assertEquals("905321112233", Phone.whatsappNumber("532 111 22 33"))
        assertEquals("905051234567", Phone.whatsappNumber("+90 505 123 45 67"))
        assertEquals("491701234567", Phone.whatsappNumber("0049 170 1234567"))
        assertNull(Phone.whatsappNumber("0342 111 22 33".take(8)))
    }

    @Test fun `sesli onay ve sıra`() {
        assertEquals(true, Phone.yesNo("Evet gönder")); assertEquals(true, Phone.yesNo("ara"))
        assertEquals(false, Phone.yesNo("Hayır, gönderme")); assertEquals(false, Phone.yesNo("arama")); assertEquals(false, Phone.yesNo("Vazgeç"))
        assertNull(Phone.yesNo("Mehmet'e de yaz"))
        assertEquals(0, Phone.ordinal("Birinci")); assertEquals(1, Phone.ordinal("ikincisi olsun, ikinci")); assertEquals(2, Phone.ordinal("üçüncü")); assertNull(Phone.ordinal("Kaya olan"))
        assertTrue(Phone.isNumber("0532 111 22 33")); assertFalse(Phone.isNumber("Ahmet"))
    }

    @Test fun `uygulama adı eşleşmesi`() {
        val apps = listOf("WhatsApp" to "com.whatsapp", "WhatsApp Business" to "com.whatsapp.w4b", "Hesap Makinesi" to "calc", "YouTube" to "yt")
        assertEquals("com.whatsapp", Phone.matchApp(apps, "whatsapp")?.second)
        assertEquals("calc", Phone.matchApp(apps, "hesap makinesi")?.second)
        assertEquals("yt", Phone.matchApp(apps, "Youtube'u")?.second)
        assertNull(Phone.matchApp(apps, "Telegram"))
    }

    @Test fun `araç çağrısı telefon işine çevrilir`() {
        val call = Brain.parse("""{"content":[{"type":"tool_use","id":"t","name":"ara","input":{"kisi":"Ahmet"}}]}""")
        assertEquals(Action.Call("Ahmet"), call.action); assertEquals("", call.text)
        val msg = Brain.parse("""{"content":[{"type":"text","text":"Tamam."},{"type":"tool_use","id":"t","name":"mesaj_gonder","input":{"kisi":"Ayşe","metin":"Geliyorum.","uygulama":"sms"}}]}""")
        assertEquals(Action.Message("Ayşe", "Geliyorum.", Channel.SMS), msg.action)
        assertEquals(Action.Message("Ayşe", "Geliyorum.", null), Brain.parse("""{"content":[{"type":"tool_use","id":"t","name":"mesaj_gonder","input":{"kisi":"Ayşe","metin":"Geliyorum."}}]}""").action)
        assertEquals(Action.OpenApp("YouTube"), Brain.parse("""{"content":[{"type":"tool_use","id":"t","name":"uygulama_ac","input":{"ad":"YouTube"}}]}""").action)
        assertNull(Brain.parse("""{"content":[{"type":"tool_use","id":"t","name":"mesaj_gonder","input":{"kisi":"Ayşe"}}]}""").action)
    }

    @Test fun `art arda aynı rolden satırlar birleşir ve araçlar gövdede`() {
        val body = JSONObject(Brain.buildBody(listOf(Turn("user", "Ahmet'i ara"), Turn("assistant", "Onaylıyor musun?"), Turn("assistant", "Arıyorum."), Turn("user", "Sağ ol")), "s"))
        val m = body.getJSONArray("messages")
        assertEquals(3, m.length())
        assertEquals("Onaylıyor musun?\nArıyorum.", m.getJSONObject(1).getString("content"))
        assertEquals(listOf("ara", "mesaj_gonder", "uygulama_ac"), (0 until 3).map { body.getJSONArray("tools").getJSONObject(it).getString("name") })
    }

    @Test fun `seçili ses kayıtlı addır, yoksa on birinci ses, o da yoksa ilki`() {
        val twelve = (1..12).map { "tr-ses-%02d".format(it) }
        assertEquals(4, Voice.chosenIndex(twelve, "tr-ses-05"))
        assertEquals(10, Voice.chosenIndex(twelve, ""))
        assertEquals(10, Voice.chosenIndex(twelve, "silinmiş-ses"))
        assertEquals(0, Voice.chosenIndex(twelve.take(3), ""))
        assertEquals(-1, Voice.chosenIndex(emptyList(), ""))
    }

    @Test fun `öğrenilen lakap yakın yazımlarla da bulunur`() {
        val known = mapOf("kardesim" to book[2], "patron" to book[3])
        assertEquals("Ahmet Kaya", Phone.alias(known, "Kardeşim")?.name)
        assertEquals("Ahmet Kaya", Phone.alias(known, "kardeş")?.name)
        assertEquals("Ayşe Öztürk", Phone.alias(known, "Patronum")?.name)
        assertNull(Phone.alias(known, "kar"))
        assertNull(Phone.alias(known, "Annem"))
    }
}
