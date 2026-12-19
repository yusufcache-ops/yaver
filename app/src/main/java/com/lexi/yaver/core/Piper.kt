package com.lexi.yaver.core

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.Log
import androidx.compose.runtime.mutableStateMapOf
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.LinkedBlockingQueue
import kotlin.math.min
import kotlin.math.sqrt

/** Bir Piper Türkçe sesi. [gain]: sesler farklı yükseklikte kaydedilmiş, hepsi benzer duyulsun diye çarpan. */
data class PiperVoice(val id: String, val title: String, val gain: Float)

/** Bir sesin telefondaki durumu. */
sealed class Install {
    data object Missing : Install()
    data class Downloading(val percent: Int) : Install()
    data object Unpacking : Install()
    data object Ready : Install()
    data class Failed(val reason: String) : Install()
}

/**
 * Piper Türkçe sesi (telefonda, internetsiz çalışır). Model APK'nın içinde değildir:
 * uygulama ilk açıldığında bir kez indirilir (yaklaşık 67 MB) ve uygulamanın klasöründe durur; güncellemeler küçük kalır.
 * Motor: sherpa-onnx.
 */
object Piper {
    private const val TAG = "Yaver"

    /** Yaver'in sesi. Model inene kadar telefonun kendi sesi konuşur. */
    val voice = PiperVoice("fahrettin", "Fahrettin", 1f)

    /** Seslerin durumu; arayüz izler. Yalnız ana iş parçacığında değişir. */
    val states = mutableStateMapOf<String, Install>()
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private var engine: Pair<String, OfflineTts>? = null

    private fun url(id: String) = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-tr_TR-$id-medium.tar.bz2"
    private fun dir(ctx: Context, id: String) = File(ctx.applicationContext.filesDir, "sesler/$id")
    fun installed(ctx: Context, id: String) = File(dir(ctx, id), "tamam").exists()

    /** Sesin durumu (arayüz için). */
    val state get() = states[voice.id] ?: Install.Missing

    /** Ses yüklü değilse indirmeyi başlatır; önceki sürümlerde indirilmiş, artık kullanılmayan sesleri kaldırır. */
    fun ensure(ctx: Context) {
        val app = ctx.applicationContext
        File(app.filesDir, "sesler").listFiles()?.filter { it.name != voice.id && it.name != "${voice.id}.yeni" }?.forEach { it.deleteRecursively() }
        val s = states[voice.id]
        if (s is Install.Downloading || s is Install.Unpacking) return
        if (installed(app, voice.id)) states[voice.id] = Install.Ready
        else if (s !is Install.Failed) install(app, voice.id) {}
    }

    /** Sesi indirir ve açar; bitince [onReady] ana iş parçacığında çağrılır. */
    fun install(ctx: Context, id: String, onReady: () -> Unit) {
        val s = states[id]
        if (s is Install.Downloading || s is Install.Unpacking) return
        val app = ctx.applicationContext
        states[id] = Install.Downloading(0)
        Thread {
            val archive = File(app.cacheDir, "$id.tar.bz2")
            val temp = File(app.filesDir, "sesler/$id.yeni")
            try {
                val c = (URL(url(id)).openConnection() as HttpURLConnection).apply { connectTimeout = 15_000; readTimeout = 30_000; instanceFollowRedirects = true }
                check(c.responseCode == 200) { "HTTP ${c.responseCode}" }
                val total = c.contentLengthLong
                var done = 0L; var last = -1
                c.inputStream.use { input ->
                    archive.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf); if (n < 0) break
                            out.write(buf, 0, n); done += n
                            if (total > 0) { val p = (done * 100 / total).toInt().coerceIn(0, 100); if (p != last) { last = p; main.post { states[id] = Install.Downloading(p) } } }
                        }
                    }
                }
                main.post { states[id] = Install.Unpacking }
                temp.deleteRecursively()
                archive.inputStream().use { unpack(it, temp) }
                check(File(temp, "tr_TR-$id-medium.onnx").exists() && File(temp, "tokens.txt").exists() && File(temp, "espeak-ng-data").isDirectory) { "arşiv eksik" }
                val target = dir(app, id)
                target.deleteRecursively()
                check(temp.renameTo(target)) { "klasör taşınamadı" }
                File(target, "tamam").writeText("1")
                main.post { states[id] = Install.Ready; onReady() }
            } catch (e: Exception) {
                Log.e(TAG, "Ses indirilemedi", e)
                temp.deleteRecursively()
                main.post { states[id] = Install.Failed(e.message ?: e.javaClass.simpleName) }
            } finally {
                archive.delete()
            }
        }.start()
    }

    /** Arşivdeki dosyanın hedef klasördeki yeri: en üst klasör adı atılır; klasörün dışına çıkan yol reddedilir. */
    fun childOf(target: File, entryName: String): File? {
        val rel = entryName.trim('/').substringAfter('/', "")
        if (rel.isEmpty()) return null
        val f = File(target, rel)
        return if (f.canonicalPath.startsWith(target.canonicalPath + File.separator)) f else null
    }

    /** .tar.bz2 arşivini [target] klasörüne açar. */
    fun unpack(input: InputStream, target: File) {
        target.mkdirs()
        TarArchiveInputStream(BZip2CompressorInputStream(input.buffered())).use { tar ->
            while (true) {
                val e = tar.nextEntry ?: break
                val f = childOf(target, e.name) ?: continue
                if (e.isDirectory) f.mkdirs()
                else if (e.isFile) { f.parentFile?.mkdirs(); f.outputStream().use { tar.copyTo(it) } }
            }
        }
    }

    /** Sesin motorunu yükler (ilk seferde bir iki saniye sürer) ve bellekte tutar. Yüklü değilse null. */
    @Synchronized
    fun engine(ctx: Context, id: String): OfflineTts? {
        engine?.let { if (it.first == id) return it.second else { it.second.release(); engine = null } }
        if (!installed(ctx, id)) return null
        val d = dir(ctx, id)
        return try {
            val vits = OfflineTtsVitsModelConfig(model = File(d, "tr_TR-$id-medium.onnx").path, tokens = File(d, "tokens.txt").path, dataDir = File(d, "espeak-ng-data").path)
            OfflineTts(null, OfflineTtsConfig(model = OfflineTtsModelConfig(vits = vits, numThreads = 4, debug = false, provider = "cpu")))
                .also { engine = id to it }
        } catch (e: Throwable) {
            Log.e(TAG, "Piper motoru açılamadı", e)
            null
        }
    }

    /** Metni cümlelere böler (nokta, soru, ünlem, üç noktadan sonra). Boş parça döndürmez. */
    fun sentences(text: String): List<String> =
        text.split(Regex("(?<=[.!?…])\\s+")).map { it.trim() }.filter { it.isNotEmpty() }

    /** Ses parçasının 0..1 arası yüksekliği (küre bununla atar). */
    fun level(samples: FloatArray, from: Int, count: Int): Float {
        if (count <= 0) return 0f
        var sum = 0.0
        for (i in from until from + count) sum += samples[i] * samples[i]
        return (sqrt(sum / count).toFloat() * 4f).coerceIn(0f, 1f)
    }
}

/**
 * Piper ile konuşur: cümle cümle üretir, her cümleyi üretir üretmez çalar. [onLevel] çalınan sesin yüksekliğini,
 * [onDone] konuşmanın bittiğini ya da kesildiğini ana iş parçacığında bildirir.
 */
class PiperPlayer(private val ctx: Context, private val onLevel: (Float) -> Unit, private val onDone: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var turn = 0
    private var thread: Thread? = null

    /** Seslendirir. Motor açılamazsa false döner (çağıran telefonun sesine düşer). */
    fun speak(voice: PiperVoice, text: String): Boolean {
        if (!Piper.installed(ctx, voice.id)) return false
        val mine = ++turn
        val before = thread
        thread = Thread {
            before?.join()
            try {
                val tts = Piper.engine(ctx, voice.id)
                if (tts != null && mine == turn) play(tts, voice, text, mine)
            } catch (e: Throwable) {
                Log.e("Yaver", "Piper konuşamadı", e)
            }
            main.post { if (mine == turn) { onLevel(-1f); onDone() } }
        }.also { it.start() }
        return true
    }

    fun stop() { turn++ }

    private fun play(tts: OfflineTts, voice: PiperVoice, text: String, mine: Int) {
        val rate = tts.sampleRate()
        val frame = rate / 20 // 50 ms
        val minBuf = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(maxOf(minBuf, frame * 4 * 6)) // 300 ms: kısa gecikmelerde ses kesilmesin
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        var written = 0L
        // Cümleler ayrı bir iş parçacığında önden üretilir; çalma sırasında sıradaki cümle hazır bekler
        val ready = LinkedBlockingQueue<FloatArray>()
        val end = FloatArray(0)
        val maker = Thread {
            try {
                for (sentence in Piper.sentences(text)) {
                    if (mine != turn) break
                    ready.put(tts.generate(sentence, 0, 1f).samples)
                }
            } catch (e: Throwable) {
                Log.e("Yaver", "Piper üretemedi", e)
            } finally {
                ready.put(end)
            }
        }.also { it.start() }
        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            track.play()
            while (mine == turn) {
                val samples = ready.take()
                if (samples === end) break
                var i = 0
                while (i < samples.size && mine == turn) {
                    val n = min(frame, samples.size - i)
                    if (voice.gain != 1f) for (k in i until i + n) samples[k] = (samples[k] * voice.gain).coerceIn(-1f, 1f)
                    val level = Piper.level(samples, i, n)
                    track.write(samples, i, n, AudioTrack.WRITE_BLOCKING)
                    written += n
                    main.post { if (mine == turn) onLevel(level) }
                    i += n
                }
            }
            if (mine == turn) {
                track.stop() // kalan sesi çalar
                val until = System.currentTimeMillis() + 1500
                while (mine == turn && track.playbackHeadPosition < written && System.currentTimeMillis() < until) Thread.sleep(20)
            } else {
                track.pause(); track.flush()
            }
        } finally {
            track.release()
            maker.join() // motor aynı anda iki işte kullanılmasın
        }
    }
}
