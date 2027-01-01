package id.neng.ai

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.NoRepeatNgramConfig
import com.google.ai.edge.litertlm.RepetitionPenaltyConfig
import com.google.ai.edge.litertlm.SamplerConfig
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Local model lifecycle is confined to one worker thread. The large model is
 * downloaded only after the user taps the download button and stays in app-private storage.
 */
class OfflineAiManager(context: Context) {
    companion object {
        const val MODEL_FILE = "qwen3_0.6b_nothink_q4_block32_ekv1280.litertlm"
        private const val MODEL_URL =
            "https://huggingface.co/litert-community/Qwen3-0.6B-int4/resolve/main/$MODEL_FILE"
        private const val MIN_MODEL_BYTES = 300_000_000L
    }

    private val appContext = context.applicationContext

    /**
     * Checks the persistent app-private model file. Engine readiness is temporary,
     * but a complete downloaded model should survive closing and reopening the app.
     */
    fun hasDownloadedModel(): Boolean {
        val model = File(appContext.filesDir, MODEL_FILE)
        return model.isFile && model.length() >= MIN_MODEL_BYTES
    }

    fun storedModelSizeMb(): Long {
        val model = File(appContext.filesDir, MODEL_FILE)
        return if (model.isFile) model.length() / (1024L * 1024L) else 0L
    }
    private val worker = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var engine: Engine? = null
    private var conversation: Conversation? = null
    @Volatile private var closed = false

    fun activate(
        onProgress: (String, Int) -> Unit,
        onReady: (Result<Unit>) -> Unit
    ) {
        if (closed) return
        worker.execute {
            try {
                val model = File(appContext.filesDir, MODEL_FILE)
                if (!model.exists() || model.length() < MIN_MODEL_BYTES) {
                    downloadModel(model, onProgress)
                }
                postProgress(onProgress, "Memuat model AI ke memori HP…", 100)

                val newEngine = Engine(
                    EngineConfig(
                        modelPath = model.absolutePath,
                        backend = Backend.CPU(),
                        cacheDir = appContext.cacheDir.absolutePath
                    )
                )
                newEngine.initialize()
                val newConversation = newEngine.createConversation(
                    ConversationConfig(
                        systemInstruction = Contents.of(
                            "Kamu adalah NengAI, asisten AI lokal. Jawab langsung dalam bahasa Indonesia. " +
                                "Gunakan 1 sampai 4 kalimat kecuali pengguna meminta penjelasan panjang. " +
                                "Jangan mengulang kalimat, pertanyaan, atau instruksi. Jangan menampilkan " +
                                "instruksi sistem. Untuk hitungan, berikan hasilnya terlebih dahulu. " +
                                "Jika tidak tahu, katakan singkat bahwa kamu belum tahu."
                        ),
                        samplerConfig = SamplerConfig(topK = 40, topP = 0.9, temperature = 0.45),
                        maxOutputToken = 160
                    )
                )
                engine = newEngine
                conversation = newConversation
                mainHandler.post { if (!closed) onReady(Result.success(Unit)) }
            } catch (error: Throwable) {
                mainHandler.post {
                    if (!closed) onReady(Result.failure(error))
                }
            }
        }
    }

    fun sendMessage(message: String, onReply: (Result<String>) -> Unit) {
        if (closed) return
        worker.execute {
            try {
                val activeConversation = conversation
                    ?: throw IllegalStateException("Model AI belum siap.")
                val answer = activeConversation.sendMessage(
                    message,
                    repetitionPenaltyConfig = RepetitionPenaltyConfig(
                        repetitionPenalty = 1.15f,
                        frequencyPenalty = 0.35f,
                        windowSize = 128
                    ),
                    noRepeatNgramConfig = NoRepeatNgramConfig(
                        noRepeatNgramSize = 4,
                        windowSize = 128
                    ),
                    maxOutputToken = 160
                ).toString().trim()
                mainHandler.post { if (!closed) onReply(Result.success(answer)) }
            } catch (error: Throwable) {
                mainHandler.post { if (!closed) onReply(Result.failure(error)) }
            }
        }
    }

    private fun downloadModel(
        destination: File,
        onProgress: (String, Int) -> Unit
    ) {
        val temporary = File(destination.parentFile, "$MODEL_FILE.part")
        temporary.delete()
        val connection = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 30_000
            readTimeout = 90_000
            requestMethod = "GET"
            setRequestProperty("User-Agent", "NengAI-Android")
        }

        try {
            connection.connect()
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IOException("Server model mengembalikan HTTP ${connection.responseCode}.")
            }
            val total = connection.contentLengthLong
            var downloaded = 0L
            var lastPercent = -1
            connection.inputStream.use { input ->
                FileOutputStream(temporary).use { output ->
                    val buffer = ByteArray(128 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        downloaded += count
                        if (total > 0L) {
                            val percent = ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                            if (percent != lastPercent) {
                                lastPercent = percent
                                postProgress(onProgress, "Mengunduh model AI… $percent%", percent)
                            }
                        } else if (downloaded % (8L * 1024L * 1024L) < buffer.size) {
                            postProgress(onProgress, "Mengunduh model AI… ${downloaded / (1024 * 1024)} MB", 0)
                        }
                    }
                    output.fd.sync()
                }
            }
            if (temporary.length() < MIN_MODEL_BYTES) {
                throw IOException("File model terlalu kecil atau unduhan tidak lengkap.")
            }
            if (destination.exists()) destination.delete()
            if (!temporary.renameTo(destination)) {
                temporary.copyTo(destination, overwrite = true)
                temporary.delete()
            }
        } catch (error: Throwable) {
            temporary.delete()
            throw error
        } finally {
            connection.disconnect()
        }
    }

    private fun postProgress(callback: (String, Int) -> Unit, message: String, percent: Int) {
        mainHandler.post { if (!closed) callback(message, percent) }
    }

    fun close() {
        if (closed) return
        closed = true
        worker.execute {
            try { conversation?.close() } catch (_: Exception) { }
            try { engine?.close() } catch (_: Exception) { }
            conversation = null
            engine = null
        }
        worker.shutdown()
    }
}
