package com.sideby.mobile.ui

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.sideby.mobile.util.HistoryTransfer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Kartu di Setelan: ekspor riwayat ke berkas, dan impor dari berkas. */
@Composable
fun HistoryTransferCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var exporting by remember { mutableStateOf(false) }
    var importFile by remember { mutableStateOf<File?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val f = withContext(Dispatchers.IO) {
                    try {
                        context.contentResolver.openInputStream(uri)?.let { HistoryTransfer.copyToCache(context, it) }
                    } catch (e: Exception) {
                        null
                    }
                }
                if (f == null) Toast.makeText(context, "Berkas tidak bisa dibuka", Toast.LENGTH_SHORT).show() else importFile = f
            }
        }
    }

    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(30.dp),
        color = SidebyColors.CardSurface
    ) {
        Column(modifier = Modifier.padding(22.dp)) {
            Text("Cadangan riwayat", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = SidebyColors.TextDeep)
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                "Simpan chat, foto, voice note, reaksi, catatan aniversary, dan riwayat ketemuan ke satu berkas, lalu pulihkan di HP baru atau setelah pasang ulang.",
                fontSize = 12.sp, lineHeight = 17.sp, color = SidebyColors.TextMuted
            )
            Spacer(modifier = Modifier.height(14.dp))
            GlassButton(
                onClick = {
                    if (exporting) return@GlassButton
                    exporting = true
                    scope.launch {
                        val result = withContext(Dispatchers.IO) { runCatching { HistoryTransfer.export(context) } }
                        exporting = false
                        result.onSuccess { (file, m) ->
                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "application/zip"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                putExtra(Intent.EXTRA_SUBJECT, "Riwayat Sideby")
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            Toast.makeText(context, "${m.chats} pesan, ${m.photos} foto, ${m.voices} voice note", Toast.LENGTH_LONG).show()
                            context.startActivity(Intent.createChooser(send, "Kirim berkas riwayat").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }.onFailure {
                            Toast.makeText(context, "Gagal membuat berkas: ${it.message ?: "kesalahan tidak dikenal"}", Toast.LENGTH_LONG).show()
                        }
                    }
                },
                enabled = !exporting,
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(25.dp)
            ) {
                if (exporting) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("Menyiapkan berkas...", fontWeight = FontWeight.Bold)
                } else {
                    Text("Ekspor riwayat", fontWeight = FontWeight.Bold)
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            GlassOutlinedButton(
                onClick = { picker.launch(arrayOf("*/*")) },
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(25.dp)
            ) { Text("Impor riwayat dari berkas", fontWeight = FontWeight.Bold, color = SidebyColors.RosePrimary) }
        }
    }

    importFile?.let { HistoryImportDialog(it, onDismiss = { importFile = null }) }
}

/** Konfirmasi lalu jalankan impor. Dipakai dari Setelan dan saat berkas zip dibuka langsung dengan Sideby. */
@Composable
fun HistoryImportDialog(file: File, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val manifest = remember(file) { HistoryTransfer.peek(file) }
    var fromPartner by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<HistoryTransfer.ImportResult?>(null) }

    Dialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = !busy)
    ) {
        GlassSurface(
            modifier = Modifier.fillMaxWidth(0.92f),
            shape = RoundedCornerShape(32.dp),
            color = Color.White.copy(alpha = 0.85f),
            shadowElevation = 20.dp
        ) {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(22.dp)) {
                Text("Impor riwayat", fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, color = SidebyColors.TextDeep)
                Spacer(modifier = Modifier.height(10.dp))
                val r = result
                when {
                    manifest == null -> {
                        Text("Berkas ini bukan cadangan riwayat Sideby yang valid.", color = SidebyColors.TextMuted, fontSize = 14.sp)
                        Spacer(modifier = Modifier.height(16.dp))
                        GlassButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(24.dp)) { Text("Tutup", fontWeight = FontWeight.Bold) }
                    }
                    r != null -> {
                        Text(
                            if (r.ok) "${r.message}\n\n${r.chats} pesan baru, ${r.photos} foto baru, ${r.voices} voice note." else r.message,
                            color = if (r.ok) SidebyColors.TextDeep else SidebyColors.BatteryLow,
                            fontSize = 14.sp, lineHeight = 20.sp
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        GlassButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(24.dp)) { Text("Selesai", fontWeight = FontWeight.Bold) }
                    }
                    else -> {
                        val date = SimpleDateFormat("d MMMM yyyy, HH:mm", Locale("id", "ID")).format(Date(manifest.createdAt))
                        Text(
                            "Dari ${manifest.exporterName.ifBlank { "HP lain" }}, dibuat $date.\n${manifest.chats} pesan, ${manifest.photos} foto, ${manifest.voices} voice note.",
                            color = SidebyColors.TextMuted, fontSize = 13.sp, lineHeight = 19.sp
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Text("Berkas ini dari mana?", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = SidebyColors.TextDeep)
                        SourceOption(
                            selected = fromPartner,
                            title = "Dari HP pasanganku",
                            hint = "Aku memasang ulang / HP baru dan memulihkan riwayatku dari berkas pasangan.",
                            enabled = !busy
                        ) { fromPartner = true }
                        SourceOption(
                            selected = !fromPartner,
                            title = "Dari HP-ku sendiri yang lama",
                            hint = "Berkas ini kubuat sendiri dari HP-ku sebelumnya.",
                            enabled = !busy
                        ) { fromPartner = false }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            "Chat dan foto yang sudah ada tidak dihapus; yang belum ada ditambahkan.",
                            fontSize = 12.sp, lineHeight = 17.sp, color = SidebyColors.TextSubtle
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            GlassOutlinedButton(
                                onClick = onDismiss,
                                enabled = !busy,
                                modifier = Modifier.weight(1f).height(50.dp),
                                shape = RoundedCornerShape(25.dp)
                            ) { Text("Batal", fontWeight = FontWeight.Bold) }
                            GlassButton(
                                onClick = {
                                    busy = true
                                    scope.launch {
                                        val res = withContext(Dispatchers.IO) {
                                            try {
                                                HistoryTransfer.importFrom(context, file, fromPartner)
                                            } catch (e: Exception) {
                                                HistoryTransfer.ImportResult(false, "Impor gagal: ${e.message ?: "kesalahan tidak dikenal"}")
                                            }
                                        }
                                        busy = false
                                        result = res
                                        if (res.ok) com.sideby.mobile.widget.SidebyWidgetHelper.updateAllWidgets(context)
                                    }
                                },
                                enabled = !busy,
                                modifier = Modifier.weight(1.4f).height(50.dp),
                                shape = RoundedCornerShape(25.dp)
                            ) {
                                if (busy) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Memulihkan...", fontWeight = FontWeight.Bold)
                                } else {
                                    Text("Impor", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceOption(selected: Boolean, title: String, hint: String, enabled: Boolean, onSelect: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, onClick = onSelect)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.Top
    ) {
        RadioButton(
            selected = selected,
            onClick = onSelect,
            enabled = enabled,
            colors = RadioButtonDefaults.colors(selectedColor = SidebyColors.RosePrimary)
        )
        Column(modifier = Modifier.padding(top = 10.dp)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = SidebyColors.TextDeep)
            Text(hint, fontSize = 12.sp, lineHeight = 16.sp, color = SidebyColors.TextMuted)
        }
    }
}
