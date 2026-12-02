package com.example.livestickermaker.whatsapp

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class StickerInfo(val fileName: String, val emojis: List<String>)

data class StickerPack(
    val id: String,
    val name: String,
    val publisher: String,
    val trayFileName: String?,
    val stickers: List<StickerInfo>,
    val imageDataVersion: Int,
    val createdAt: Long,
) {
    val canSendToWhatsApp: Boolean get() = stickers.size >= MIN_STICKERS && trayFileName != null
    val isFull: Boolean get() = stickers.size >= MAX_STICKERS

    companion object {
        /** WhatsApp's limits for a sticker pack. */
        const val MIN_STICKERS = 3
        const val MAX_STICKERS = 30
    }
}

/**
 * Keeps sticker packs on the phone, in the app's private storage:
 * packs/<pack id>/pack.json, tray.png and one .webp file per sticker.
 */
object PackStore {
    private const val TRAY_FILE = "tray.png"
    private lateinit var root: File

    fun init(context: Context) {
        if (!::root.isInitialized) {
            root = File(context.applicationContext.filesDir, "packs").apply { mkdirs() }
        }
    }

    @Synchronized
    fun packs(): List<StickerPack> =
        (root.listFiles() ?: emptyArray())
            .filter { it.isDirectory }
            .mapNotNull { read(it.name) }
            .sortedBy { it.createdAt }

    @Synchronized
    fun pack(id: String): StickerPack? = read(id)

    fun file(packId: String, fileName: String): File? {
        // Only allow plain file names inside the pack's own folder.
        if (!isSafeName(packId) || !isSafeName(fileName)) return null
        return File(File(root, packId), fileName).takeIf { it.isFile }
    }

    @Synchronized
    fun createPack(name: String): StickerPack {
        val pack = StickerPack(
            id = UUID.randomUUID().toString(),
            name = name.take(128),
            publisher = "Live Sticker Maker",
            trayFileName = null,
            stickers = emptyList(),
            imageDataVersion = 1,
            createdAt = System.currentTimeMillis(),
        )
        File(root, pack.id).mkdirs()
        write(pack)
        return pack
    }

    @Synchronized
    fun addSticker(packId: String, webp: ByteArray, trayIconPng: ByteArray, emoji: String): StickerPack {
        val pack = read(packId) ?: error("Pack not found")
        check(!pack.isFull) { "This pack already has ${StickerPack.MAX_STICKERS} stickers" }
        val dir = File(root, packId)
        val name = "${UUID.randomUUID()}.webp"
        File(dir, name).writeBytes(webp)
        var tray = pack.trayFileName
        if (tray == null) {
            File(dir, TRAY_FILE).writeBytes(trayIconPng)
            tray = TRAY_FILE
        }
        val updated = pack.copy(
            trayFileName = tray,
            stickers = pack.stickers + StickerInfo(name, listOf(emoji)),
            imageDataVersion = pack.imageDataVersion + 1,
        )
        write(updated)
        return updated
    }

    @Synchronized
    fun deleteSticker(packId: String, fileName: String) {
        val pack = read(packId) ?: return
        file(packId, fileName)?.delete()
        write(pack.copy(
            stickers = pack.stickers.filterNot { it.fileName == fileName },
            imageDataVersion = pack.imageDataVersion + 1,
        ))
    }

    @Synchronized
    fun rename(packId: String, name: String) {
        val pack = read(packId) ?: return
        write(pack.copy(name = name.trim().take(128).ifEmpty { pack.name }, imageDataVersion = pack.imageDataVersion + 1))
    }

    @Synchronized
    fun deletePack(packId: String) {
        if (isSafeName(packId)) File(root, packId).deleteRecursively()
    }

    private fun isSafeName(name: String) =
        name.isNotEmpty() && name.all { it.isLetterOrDigit() || it == '-' || it == '_' || it == '.' } &&
            name != "." && name != ".."

    private fun read(id: String): StickerPack? {
        if (!isSafeName(id)) return null
        val file = File(File(root, id), "pack.json")
        if (!file.isFile) return null
        return try {
            val json = JSONObject(file.readText())
            val stickers = json.getJSONArray("stickers").let { array ->
                (0 until array.length()).map { i ->
                    val s = array.getJSONObject(i)
                    val emojis = s.getJSONArray("emojis")
                    StickerInfo(s.getString("file"), (0 until emojis.length()).map { emojis.getString(it) })
                }
            }
            StickerPack(
                id = id,
                name = json.getString("name"),
                publisher = json.getString("publisher"),
                trayFileName = json.optString("tray").ifEmpty { null },
                stickers = stickers,
                imageDataVersion = json.getInt("imageDataVersion"),
                createdAt = json.getLong("createdAt"),
            )
        } catch (e: Exception) {
            null
        }
    }

    private fun write(pack: StickerPack) {
        val json = JSONObject()
            .put("name", pack.name)
            .put("publisher", pack.publisher)
            .put("tray", pack.trayFileName ?: "")
            .put("imageDataVersion", pack.imageDataVersion)
            .put("createdAt", pack.createdAt)
            .put("stickers", JSONArray().apply {
                pack.stickers.forEach { s ->
                    put(JSONObject().put("file", s.fileName).put("emojis", JSONArray(s.emojis)))
                }
            })
        val dir = File(root, pack.id).apply { mkdirs() }
        val temp = File(dir, "pack.json.tmp")
        temp.writeText(json.toString())
        temp.renameTo(File(dir, "pack.json"))
    }
}
