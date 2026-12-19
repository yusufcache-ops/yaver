package com.lexi.yaver

import com.lexi.yaver.core.Brain
import com.lexi.yaver.core.Entry
import com.lexi.yaver.core.History
import com.lexi.yaver.core.ListenFail
import com.lexi.yaver.core.Turn
import com.lexi.yaver.core.Voice
import com.lexi.yaver.update.Updater
import org.json.JSONObject
import org.junit.Assert.assertEquals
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
}
