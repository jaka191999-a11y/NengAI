package id.neng.ai

import android.content.Context
import android.os.BatteryManager
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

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
    val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
    val battery = batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
    val stat = StatFs(Environment.getDataDirectory().path)
    val freeGb = stat.availableBytes / (1024.0 * 1024.0 * 1024.0)
    val totalGb = stat.totalBytes / (1024.0 * 1024.0 * 1024.0)

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Neng AI", style = MaterialTheme.typography.headlineLarge)
        Text("Asisten pribadi sederhana • Versi awal")
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Status perangkat", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))
                Text("Baterai: ${if (battery >= 0) "$battery%" else "Tidak tersedia"}")
                Text("Penyimpanan kosong: %.1f GB dari %.1f GB".format(freeGb, totalGb))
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
        Text(
            "Mode saat ini: lokal. Fitur percakapan AI online, suara, pengingat, dan membuka aplikasi lain belum diaktifkan.",
            style = MaterialTheme.typography.bodyMedium
        )
    }
}
