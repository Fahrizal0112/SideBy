package com.sideby.mobile.util

import android.content.Context
import com.sideby.mobile.data.AnniversaryNote
import com.sideby.mobile.data.ChatMessage
import com.sideby.mobile.data.MobileDataManager
import com.sideby.mobile.data.PhotoReaction
import com.sideby.shared.model.DailySnapshot
import com.sideby.shared.model.TogetherSession
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Ekspor / impor riwayat bersama (chat, foto, voice note, reaksi, catatan aniversary, riwayat ketemuan) ke satu berkas zip.
 * Dipakai untuk memindahkan riwayat ke HP baru / pemasangan ulang, tanpa komputer.
 */
object HistoryTransfer {
    private const val FORMAT_VERSION = 1
    private const val MAX_ENTRY_BYTES = 40L * 1024 * 1024
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val idPattern = Regex("^[A-Za-z0-9_-]{1,80}$")

    @Serializable
    data class Manifest(
        val version: Int = FORMAT_VERSION,
        val roomCode: String,
        val exporterId: String,
        val exporterName: String = "",
        /** Id perangkat pasangan si pengekspor, dikenali dari pesan-pesan lama; null bila belum pernah ada. */
        val partnerId: String? = null,
        val partnerName: String = "",
        val chatLastRead: Long = 0L,
        val createdAt: Long = System.currentTimeMillis(),
        val chats: Int = 0,
        val photos: Int = 0,
        val voices: Int = 0
    )

    data class ImportResult(
        val ok: Boolean,
        val message: String,
        val chats: Int = 0,
        val photos: Int = 0,
        val voices: Int = 0
    )

    private fun sameRoom(a: String, b: String) = a.trim().lowercase() == b.trim().lowercase()

    private fun exportDir(context: Context) = File(context.cacheDir, "export").apply { mkdirs() }

    /** Buat berkas zip riwayat di folder cache. Panggil dari thread latar belakang. */
    fun export(context: Context): Pair<File, Manifest> {
        val me = MobileDataManager.getMyDeviceId(context)
        val chat = MobileDataManager.getChatMessages(context)
        val reactions = MobileDataManager.getPhotoReactions(context)
        val anniv = MobileDataManager.getAnnivNotes(context)
        val sessions = MobileDataManager.getTogetherSessions(context)
        val gallery = MobileDataManager.getSnapshotGallery(context)
        // Foto yang baru ada sebagai teks (belum jadi berkas) disimpan dulu supaya ikut terekspor.
        gallery.forEach { PhotoStore.saveBase64IfMissing(context, it.id, it.imageBase64) }
        val photoMeta = gallery.filter { PhotoStore.has(context, it.id) }.map { it.copy(imageBase64 = null) }
        val voiceIds = chat.filter { it.audioMillis > 0L && VoiceNotes.file(context, it.id).let { f -> f.exists() && f.length() > 0L } }.map { it.id }

        val partnerId = (chat.map { it.senderId } + reactions.map { it.senderId } + anniv.map { it.authorId })
            .filter { it.isNotBlank() && it != me }
            .groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
        val manifest = Manifest(
            roomCode = MobileDataManager.getRoomCode(context),
            exporterId = me,
            exporterName = MobileDataManager.getMyStatus(context).name,
            partnerId = partnerId,
            partnerName = MobileDataManager.getPartnerStatus(context).name,
            chatLastRead = MobileDataManager.getChatLastRead(context),
            chats = chat.size,
            photos = photoMeta.size,
            voices = voiceIds.size
        )

        val dir = exportDir(context)
        dir.listFiles()?.forEach { it.delete() }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
        val out = File(dir, "sideby-riwayat-$stamp.zip")
        ZipOutputStream(BufferedOutputStream(FileOutputStream(out))).use { zip ->
            // JPEG dan m4a sudah terkompresi; tidak perlu dikompres lagi.
            zip.setLevel(Deflater.BEST_SPEED)
            fun put(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            // manifest harus pertama supaya bisa diperiksa tanpa membaca seluruh berkas.
            put("manifest.json", json.encodeToString(Manifest.serializer(), manifest).toByteArray())
            put("chat.json", json.encodeToString(ListSerializer(ChatMessage.serializer()), chat).toByteArray())
            put("reactions.json", json.encodeToString(ListSerializer(PhotoReaction.serializer()), reactions).toByteArray())
            put("anniv.json", json.encodeToString(ListSerializer(AnniversaryNote.serializer()), anniv).toByteArray())
            put("sessions.json", json.encodeToString(ListSerializer(TogetherSession.serializer()), sessions).toByteArray())
            put("gallery.json", json.encodeToString(ListSerializer(DailySnapshot.serializer()), photoMeta).toByteArray())
            photoMeta.forEach { p -> PhotoStore.readBytes(context, p.id)?.let { put("photos/${p.id}.jpg", it) } }
            voiceIds.forEach { id -> put("voice/$id.m4a", VoiceNotes.file(context, id).readBytes()) }
        }
        return out to manifest
    }

    private fun readCapped(zin: ZipInputStream): ByteArray? {
        val buf = ByteArrayOutputStream()
        val chunk = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val n = zin.read(chunk)
            if (n < 0) break
            total += n
            if (total > MAX_ENTRY_BYTES) return null
            buf.write(chunk, 0, n)
        }
        return buf.toByteArray()
    }

    /** Baca hanya ringkasan (entri pertama) tanpa mengimpor apa pun. */
    fun peek(file: File): Manifest? = try {
        ZipInputStream(BufferedInputStream(file.inputStream())).use { zin ->
            val e = zin.nextEntry ?: return null
            if (e.name != "manifest.json") return null
            readCapped(zin)?.let { json.decodeFromString(Manifest.serializer(), String(it)) }
        }
    } catch (e: Exception) {
        null
    }

    /**
     * Impor riwayat dari [file].
     * @param fromPartner true = berkas ini dari HP pasangan (aku memulihkan HP-ku), false = dari HP-ku sendiri yang lama.
     */
    fun importFrom(context: Context, file: File, fromPartner: Boolean): ImportResult {
        val manifest = peek(file) ?: return ImportResult(false, "Berkas ini bukan cadangan riwayat Sideby yang valid.")
        if (manifest.version > FORMAT_VERSION) {
            return ImportResult(false, "Berkas ini dibuat oleh versi Sideby yang lebih baru. Perbarui aplikasi dulu.")
        }
        if (!sameRoom(manifest.roomCode, MobileDataManager.getRoomCode(context))) {
            return ImportResult(false, "Berkas ini dari room lain (${manifest.roomCode}). Gabung ke room yang sama dulu.")
        }

        var chat = emptyList<ChatMessage>()
        var reactions = emptyList<PhotoReaction>()
        var anniv = emptyList<AnniversaryNote>()
        var sessions = emptyList<TogetherSession>()
        var gallery = emptyList<DailySnapshot>()
        var photosSaved = 0
        var voicesSaved = 0

        try {
            ZipInputStream(BufferedInputStream(file.inputStream())).use { zin ->
                while (true) {
                    val entry = zin.nextEntry ?: break
                    val name = entry.name
                    when {
                        name == "chat.json" -> readCapped(zin)?.let { chat = json.decodeFromString(ListSerializer(ChatMessage.serializer()), String(it)) }
                        name == "reactions.json" -> readCapped(zin)?.let { reactions = json.decodeFromString(ListSerializer(PhotoReaction.serializer()), String(it)) }
                        name == "anniv.json" -> readCapped(zin)?.let { anniv = json.decodeFromString(ListSerializer(AnniversaryNote.serializer()), String(it)) }
                        name == "sessions.json" -> readCapped(zin)?.let { sessions = json.decodeFromString(ListSerializer(TogetherSession.serializer()), String(it)) }
                        name == "gallery.json" -> readCapped(zin)?.let { gallery = json.decodeFromString(ListSerializer(DailySnapshot.serializer()), String(it)) }
                        name.startsWith("photos/") && name.endsWith(".jpg") -> {
                            val id = name.removePrefix("photos/").removeSuffix(".jpg")
                            // Nama berkas dari luar tidak dipercaya: hanya id biasa yang diterima (cegah path traversal).
                            if (idPattern.matches(id)) {
                                if (PhotoStore.has(context, id)) photosSaved++
                                else readCapped(zin)?.let { if (PhotoStore.saveBytes(context, id, it)) photosSaved++ }
                            }
                        }
                        name.startsWith("voice/") && name.endsWith(".m4a") -> {
                            val id = name.removePrefix("voice/").removeSuffix(".m4a")
                            if (idPattern.matches(id)) {
                                val f = VoiceNotes.file(context, id)
                                if (f.exists() && f.length() > 0L) voicesSaved++
                                else readCapped(zin)?.let { f.writeBytes(it); voicesSaved++ }
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            return ImportResult(false, "Berkas rusak atau terpotong, impor dibatalkan sebagian: ${e.message ?: "tidak bisa dibaca"}")
        }

        // Identitas chat: pakai id lama yang tepat supaya pesan lama tampil di sisi yang benar.
        val adopt = if (fromPartner) manifest.partnerId else manifest.exporterId
        val myId = MobileDataManager.getMyDeviceId(context)
        // Berkas yang dibuat oleh HP ini sendiri tidak boleh mengubah identitas (id-nya sudah cocok).
        if (manifest.exporterId != myId && !adopt.isNullOrBlank() && adopt != myId) {
            MobileDataManager.adoptDeviceId(context, adopt)
        }

        val addedChats = MobileDataManager.mergeChatMessages(context, chat)
        reactions.forEach { MobileDataManager.setPhotoReaction(context, it.copy(pending = false)) }
        MobileDataManager.mergeImportedAnniv(context, anniv)
        MobileDataManager.mergeTogetherSessions(context, sessions)
        val addedPhotos = MobileDataManager.mergeImportedGallery(context, gallery)

        if (fromPartner && manifest.chatLastRead > 0L) MobileDataManager.setPartnerReadUpTo(context, manifest.chatLastRead)
        MobileDataManager.markChatRead(context)

        return ImportResult(
            ok = true,
            message = "Riwayat dipulihkan.",
            chats = addedChats,
            photos = addedPhotos,
            voices = voicesSaved
        )
    }

    /** Salin berkas yang dipilih (content://) ke cache supaya bisa dibaca berulang kali. */
    fun copyToCache(context: Context, input: InputStream): File {
        val dir = File(context.cacheDir, "import").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val out = File(dir, "riwayat.zip")
        input.use { src -> FileOutputStream(out).use { dst -> src.copyTo(dst) } }
        return out
    }
}
