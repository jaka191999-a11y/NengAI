package id.neng.ai

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.os.BatteryManager
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) { NengAiScreen(this) }
            }
        }
    }
}

@Composable
private fun NengAiScreen(context: Context) {
    val prefs = remember { context.getSharedPreferences("neng_ai", Context.MODE_PRIVATE) }
    var note by remember { mutableStateOf(prefs.getString("note", "") ?: "") }
    var savedMessage by remember { mutableStateOf("Catatan tersimpan di perangkat ini.") }
    var command by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Siap menerima perintah.") }
    var appsExpanded by remember { mutableStateOf(false) }
    var appFilter by remember { mutableStateOf("Semua") }

    var chatInput by remember { mutableStateOf("") }
    var chatHistory by remember {
        mutableStateOf(prefs.getString("chat_history", "") ?: "")
    }
    val aiManager = remember(context) { OfflineAiManager(context) }
    var aiReady by remember { mutableStateOf(false) }
    var aiLoading by remember { mutableStateOf(false) }
    var aiProgress by remember { mutableStateOf(0f) }
    var modelAvailable by remember { mutableStateOf(aiManager.hasDownloadedModel()) }
    var aiStatus by remember {
        mutableStateOf(
            if (aiManager.hasDownloadedModel()) {
                "Model sudah tersimpan (${aiManager.storedModelSizeMb()} MB). Tekan muat model untuk mengaktifkan tanpa unduh ulang."
            } else {
                "Model AI offline belum ditemukan (sekitar 347 MB)."
            }
        )
    }

    DisposableEffect(aiManager) {
        onDispose { aiManager.close() }
    }

    val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
    val battery = batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
    val stat = StatFs(Environment.getDataDirectory().path)
    val freeGb = stat.availableBytes / (1024.0 * 1024.0 * 1024.0)
    val totalGb = stat.totalBytes / (1024.0 * 1024.0 * 1024.0)

    fun localReply(message: String, previousHistory: String): String {
        val q = message.trim().lowercase(Locale("id", "ID"))
        val normalizedHistory = previousHistory.replace("\\n", "\n")
        val previousUserMessage = normalizedHistory
            .lines()
            .lastOrNull { it.startsWith("Kamu: ") }
            ?.removePrefix("Kamu: ")
            ?.trim()
            .orEmpty()

        return when {
            q.isBlank() -> "Tulis pesan dulu, ya."
            q.contains("halo") || q.contains("hallo") || q.contains("helo") || q.contains("hai") || q == "hi" ->
                "Halo! Neng siap membantu. Mau membahas apa hari ini?"
            q.contains("nama kamu") || q.contains("siapa kamu") ->
                "Aku Neng AI, asisten pribadi yang berjalan di perangkat ini."
            q.contains("terima kasih") || q.contains("makasih") ->
                "Sama-sama. Ada hal lain yang ingin kamu kerjakan?"
            q.contains("baterai") ->
                "Baterai perangkat saat ini " + (if (battery >= 0) "$battery%" else "tidak terbaca") + "."
            q.contains("penyimpanan") || q.contains("storage") ->
                "Ruang kosong sekitar %.1f GB dari %.1f GB.".format(freeGb, totalGb)
            q.startsWith("buka ") ->
                "Untuk membuka aplikasi, gunakan tombol 'Buka aplikasi' di bagian perintah suara."
            q in listOf("apa tadi", "kita bahas apa", "ingat percakapan tadi", "topik sebelumnya") ->
                if (previousUserMessage.isNotBlank()) "Pesan terakhir yang kamu bahas adalah: $previousUserMessage" else "Belum ada pesan sebelumnya di riwayat."
            q in listOf("lanjut", "lanjutkan", "terus", "iya", "ya", "oke", "ok") ||
                q.contains("maksudnya") || q.contains("jelaskan lagi") || q.contains("yang tadi") ->
                if (previousUserMessage.isNotBlank()) "Kita sedang melanjutkan topik dari pesanmu: $previousUserMessage. Neng masih memakai pemahaman lokal sederhana, jadi beri sedikit detail kalau ingin jawaban lebih tepat." else "Boleh. Sampaikan dulu topik yang ingin dilanjutkan."
            q.contains("fitur") && (q.contains("apa") || q.contains("ada")) ->
                "Saat ini Neng AI punya chat lokal, riwayat percakapan, catatan, perintah suara, pembaca suara, pembuka aplikasi, serta info baterai dan penyimpanan."
            else ->
                if (previousUserMessage.isNotBlank()) "Neng menerima pesanmu. Pesan sebelumnya: $previousUserMessage. Chat ini berjalan lokal dan belum memakai model AI, jadi Neng hanya bisa memahami pola percakapan sederhana." else "Pesanmu sudah tersimpan. Chat ini berjalan lokal dan belum memakai model AI."
        }
    }
    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    DisposableEffect(context) {
        val engine = TextToSpeech(context) { result ->
            if (result == TextToSpeech.SUCCESS) {
                val languageResult = tts?.setLanguage(Locale("id", "ID")) ?: TextToSpeech.ERROR
                if (languageResult == TextToSpeech.LANG_MISSING_DATA ||
                    languageResult == TextToSpeech.LANG_NOT_SUPPORTED
                ) {
                    status = "Bahasa Indonesia belum tersedia pada mesin suara perangkat."
                }
            } else {
                status = "Mesin text-to-speech gagal dijalankan."
            }
        }
        tts = engine
        onDispose {
            engine.stop()
            engine.shutdown()
            tts = null
        }
    }

    fun speak(text: String) {
        val engine = tts
        if (engine != null) {
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "neng_ai_reply")
        } else {
            status = "Mesin suara sedang disiapkan."
        }
    }

    fun submitMessage(message: String) {
        val cleanMessage = message.trim()
        if (cleanMessage.isEmpty() || aiLoading) return
        if (aiReady) {
            aiLoading = true
            aiStatus = "Neng sedang memahami ucapanmu…"
            aiManager.sendMessage(cleanMessage) { result ->
                aiLoading = false
                val reply = result.getOrElse {
                    "Maaf, model AI mengalami kendala: ${it.message ?: "kesalahan tidak diketahui"}"
                }
                val separator = if (chatHistory.isBlank()) "" else "\n"
                val updated = (chatHistory + separator + "Kamu: $cleanMessage\nNeng: $reply").trim()
                chatHistory = updated
                prefs.edit().putString("chat_history", updated).apply()
                aiStatus = if (result.isSuccess) "AI offline siap digunakan." else "AI mengalami kendala. Coba aktifkan ulang."
                if (result.isSuccess) speak(reply)
            }
        } else {
            val reply = localReply(cleanMessage, chatHistory)
            val separator = if (chatHistory.isBlank()) "" else "\n"
            val updated = (chatHistory + separator + "Kamu: $cleanMessage\nNeng: $reply").trim()
            chatHistory = updated
            prefs.edit().putString("chat_history", updated).apply()
            status = "Balasan lokal sederhana. Aktifkan model untuk jawaban AI."
            speak(reply)
        }
    }

    fun sendChat() {
        val message = chatInput.trim()
        if (message.isEmpty() || aiLoading) return
        chatInput = ""
        submitMessage(message)
    }

    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val spoken = result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
        if (!spoken.isNullOrBlank()) {
            command = spoken
            status = "Ucapan diterima. Neng sedang memprosesnya…"
            submitMessage(spoken)
        } else {
            status = "Suara belum terbaca. Coba lagi."
        }
    }

    val launchableApps = remember(context) {
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        context.packageManager.queryIntentActivities(launcherIntent, 0)
            .filter { it.activityInfo.packageName != context.packageName }
            .distinctBy { it.activityInfo.packageName }
            .sortedBy { it.loadLabel(context.packageManager).toString().lowercase() }
    }

    fun openMatchingApp() {
        val query = command.trim().replaceFirst(Regex("^buka\\s+", RegexOption.IGNORE_CASE), "").trim()
        if (query.isEmpty()) {
            status = "Sebutkan nama aplikasi yang ingin dibuka."
            return
        }
        val match = launchableApps.firstOrNull {
            it.loadLabel(context.packageManager).toString().contains(query, ignoreCase = true)
        }
        if (match == null) {
            status = "Aplikasi '$query' tidak ditemukan."
        } else {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(match.activityInfo.packageName)
            if (launchIntent != null) {
                context.startActivity(launchIntent)
                status = "Membuka ${match.loadLabel(context.packageManager)}."
            } else {
                status = "Aplikasi ditemukan, tetapi tidak bisa dibuka."
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Neng AI", style = MaterialTheme.typography.headlineLarge)
        Text("Asisten pribadi • Versi 1.5")
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Status perangkat", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))
                Text("Baterai: ${if (battery >= 0) "$battery%" else "Tidak tersedia"}")
                Text("Penyimpanan kosong: %.1f GB dari %.1f GB".format(freeGb, totalGb))
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("AI offline • Qwen3 0.6B INT4", style = MaterialTheme.typography.titleMedium)
                Text("Model diunduh satu kali dan disimpan di penyimpanan internal aplikasi. Setelah siap, chat dapat berjalan tanpa internet.")
                Text(aiStatus, style = MaterialTheme.typography.bodySmall)
                if (aiLoading) {
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = { aiProgress },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Button(
                    onClick = {
                        if (!aiLoading && !aiReady) {
                            aiLoading = true
                            aiStatus = "Menyiapkan unduhan model…"
                            aiManager.activate(
                                onProgress = { message, percent ->
                                    aiStatus = message
                                    aiProgress = percent / 100f
                                },
                                onReady = { result ->
                                    aiLoading = false
                                    result.onSuccess {
                                        aiReady = true
                                        modelAvailable = true
                                        aiProgress = 1f
                                        aiStatus = "AI offline siap digunakan. Model tersimpan di perangkat."
                                    }.onFailure {
                                        modelAvailable = aiManager.hasDownloadedModel()
                                        val errorDetails = generateSequence(it as Throwable?) { current -> current.cause }
                                            .take(5)
                                            .joinToString(" <- ") { cause ->
                                                cause.javaClass.name + ": " + (cause.message ?: "(tanpa pesan)")
                                            }
                                        aiStatus = if (modelAvailable) {
                                            "Model tersimpan, tetapi gagal dimuat: $errorDetails"
                                        } else {
                                            "Gagal mengunduh model: $errorDetails"
                                        }
                                    }
                                }
                            )
                        }
                    },
                    enabled = !aiLoading && !aiReady
                ) {
                    Text(
                        when {
                            aiReady -> "AI offline siap"
                            aiLoading -> "Sedang menyiapkan…"
                            modelAvailable -> "Muat model tersimpan & aktifkan"
                            else -> "Unduh & aktifkan AI offline"
                        }
                    )
                }
                Text(
                    if (aiReady) "Model aktif di perangkat. Percakapan AI tidak membutuhkan API key."
                    else if (modelAvailable) "File model sudah ada. Aktivasi berikutnya akan memuat file ini, bukan mengunduh ulang."
                    else "Model belum aktif. Sebelum diaktifkan, chat tetap memakai balasan lokal sederhana.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Chat Neng AI", style = MaterialTheme.typography.titleMedium)
                Text(if (aiReady) "Balasan menggunakan model AI lokal." else "Mode sementara: balasan aturan sederhana sampai model AI diaktifkan.")
                OutlinedTextField(
                    value = chatInput,
                    onValueChange = { chatInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Tulis pesan untuk Neng...") },
                    minLines = 2
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { sendChat() }) { Text("Kirim") }
                    Button(onClick = {
                        chatHistory = ""
                        prefs.edit().remove("chat_history").apply()
                        status = "Riwayat chat dihapus."
                    }) { Text("Hapus riwayat") }
                }
                if (chatHistory.isNotBlank()) {
                    Text("Riwayat percakapan", style = MaterialTheme.typography.titleSmall)
                    Text(chatHistory, style = MaterialTheme.typography.bodyMedium)
                } else {
                    Text("Belum ada percakapan.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Catatan lokal", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Tulis catatan...") },
                    minLines = 3
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        prefs.edit().putString("note", note).apply()
                        savedMessage = "Catatan berhasil disimpan."
                    }) { Text("Simpan") }
                    Button(onClick = {
                        note = ""
                        prefs.edit().remove("note").apply()
                        savedMessage = "Catatan dihapus."
                    }) { Text("Hapus") }
                }
                Text(savedMessage, style = MaterialTheme.typography.bodySmall)
            }
        }
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Perintah suara", style = MaterialTheme.typography.titleMedium)
                Text("Ketuk mikrofon dan ajukan pertanyaan. NengAI akan memprosesnya, menampilkan jawaban, lalu membacakannya.")
                Button(onClick = {
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "id-ID")
                        putExtra(RecognizerIntent.EXTRA_PROMPT, "Ucapkan perintah untuk Neng AI")
                    }
                    try {
                        speechLauncher.launch(intent)
                    } catch (_: Exception) {
                        status = "Layanan pengenalan suara tidak tersedia di perangkat ini."
                    }
                }) { Text("🎙 Bicara") }
                OutlinedTextField(
                    value = command,
                    onValueChange = { command = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Perintah atau teks") },
                    minLines = 2
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { speak(if (command.isBlank()) "Halo, saya Neng AI." else command) }) {
                        Text("Bacakan")
                    }
                    Button(onClick = { openMatchingApp() }) { Text("Buka aplikasi") }
                }
                Text(status, style = MaterialTheme.typography.bodySmall)
            }
        }
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Aplikasi di perangkat", style = MaterialTheme.typography.titleMedium)
                Text("Aplikasi yang punya ikon peluncur. Aplikasi sistem ditandai agar tidak salah pilih.")
                Button(onClick = {
                    context.startActivity(Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS))
                }, modifier = Modifier.fillMaxWidth()) {
                    Text("Kelola semua aplikasi di Setelan")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Semua", "Bawaan", "Tambahan").forEach { filter ->
                        Button(onClick = { appFilter = filter }) { Text(filter) }
                    }
                }
                Button(onClick = { appsExpanded = !appsExpanded }) {
                    Text(if (appsExpanded) "Sembunyikan daftar" else "Tampilkan daftar aplikasi")
                }
                if (appsExpanded) {
                    val filteredApps = launchableApps.filter { app ->
                        val isSystem = (app.activityInfo.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
                        when (appFilter) {
                            "Bawaan" -> isSystem
                            "Tambahan" -> !isSystem
                            else -> true
                        }
                    }
                    filteredApps.take(40).forEach { app ->
                        val packageName = app.activityInfo.packageName
                        val isSystem = (app.activityInfo.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                app.loadLabel(context.packageManager).toString() +
                                    if (isSystem) " • Aplikasi bawaan" else " • Aplikasi tambahan",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = {
                                    val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName)
                                    if (launchIntent != null) context.startActivity(launchIntent)
                                }) { Text("Buka") }
                                Button(onClick = {
                                    val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                        data = Uri.parse("package:$packageName")
                                    }
                                    context.startActivity(details)
                                }) { Text("Info aplikasi") }
                            }
                        }
                    }
                    if (filteredApps.size > 40) {
                        Text("Menampilkan 40 dari ${filteredApps.size} aplikasi pada kategori ini.")
                    }
                    Text(
                        "Penghapusan atau penonaktifan dilakukan sendiri melalui Setelan Android. Jangan ubah aplikasi sistem, layanan Google, jaringan, lokasi, atau komponen Bluebird Driver.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
        Text(
            if (aiReady) "AI berjalan offline di perangkat. Suara memakai layanan pengenalan suara Android dan mesin text-to-speech perangkat."
            else "AI offline belum aktif. Chat masih memakai aturan sederhana; unduh model pada bagian AI offline. Suara memakai layanan Android dan mesin text-to-speech perangkat.",
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

