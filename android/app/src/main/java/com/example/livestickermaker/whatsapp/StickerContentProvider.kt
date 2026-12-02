package com.example.livestickermaker.whatsapp

import android.content.ContentProvider
import android.content.ContentValues
import android.content.UriMatcher
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.example.livestickermaker.BuildConfig
import java.io.FileNotFoundException

/**
 * WhatsApp reads sticker packs from apps through this, using the layout from
 * WhatsApp's official sticker app sample:
 *   content://<authority>/metadata                     every pack
 *   content://<authority>/metadata/<pack id>           one pack
 *   content://<authority>/stickers/<pack id>           a pack's stickers
 *   content://<authority>/stickers_asset/<pack id>/<file>   an image file
 */
class StickerContentProvider : ContentProvider() {

    private val matcher = UriMatcher(UriMatcher.NO_MATCH).apply {
        addURI(AUTHORITY, METADATA, ALL_PACKS)
        addURI(AUTHORITY, "$METADATA/*", ONE_PACK)
        addURI(AUTHORITY, "$STICKERS/*", PACK_STICKERS)
        addURI(AUTHORITY, "$STICKERS_ASSET/*/*", ASSET_FILE)
    }

    override fun onCreate(): Boolean {
        PackStore.init(context ?: return false)
        return true
    }

    override fun query(
        uri: Uri, projection: Array<out String>?, selection: String?,
        selectionArgs: Array<out String>?, sortOrder: String?,
    ): Cursor? = when (matcher.match(uri)) {
        ALL_PACKS -> packCursor(PackStore.packs().filter { it.canSendToWhatsApp }, uri)
        ONE_PACK -> packCursor(listOfNotNull(uri.lastPathSegment?.let(PackStore::pack)), uri)
        PACK_STICKERS -> stickerCursor(uri)
        else -> throw IllegalArgumentException("Unknown address: $uri")
    }

    private fun packCursor(packs: List<StickerPack>, uri: Uri): Cursor {
        val playStoreLink = "https://play.google.com/store/apps/details?id=${context?.packageName}"
        val cursor = MatrixCursor(arrayOf(
            "sticker_pack_identifier",
            "sticker_pack_name",
            "sticker_pack_publisher",
            "sticker_pack_icon",
            "android_play_store_link",
            "ios_app_download_link",
            "sticker_pack_publisher_email",
            "sticker_pack_publisher_website",
            "sticker_pack_privacy_policy_website",
            "sticker_pack_license_agreement_website",
            "image_data_version",
            "whatsapp_will_not_cache_stickers",
            "animated_sticker_pack",
        ))
        for (pack in packs) {
            cursor.addRow(arrayOf<Any>(
                pack.id, pack.name, pack.publisher, pack.trayFileName ?: "",
                playStoreLink, "", "", "", "", "",
                pack.imageDataVersion.toString(), 0, 1,
            ))
        }
        context?.let { cursor.setNotificationUri(it.contentResolver, uri) }
        return cursor
    }

    private fun stickerCursor(uri: Uri): Cursor {
        val cursor = MatrixCursor(arrayOf("sticker_file_name", "sticker_emoji", "sticker_accessibility_text"))
        uri.lastPathSegment?.let(PackStore::pack)?.stickers?.forEach { sticker ->
            cursor.addRow(arrayOf<Any>(sticker.fileName, sticker.emojis.joinToString(","), "Animated sticker"))
        }
        context?.let { cursor.setNotificationUri(it.contentResolver, uri) }
        return cursor
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (matcher.match(uri) != ASSET_FILE || mode != "r") throw FileNotFoundException(uri.toString())
        val segments = uri.pathSegments
        val file = PackStore.file(segments[segments.size - 2], segments.last())
            ?: throw FileNotFoundException(uri.toString())
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri): String? = when (matcher.match(uri)) {
        ALL_PACKS -> "vnd.android.cursor.dir/vnd.$AUTHORITY.$METADATA"
        ONE_PACK -> "vnd.android.cursor.item/vnd.$AUTHORITY.$METADATA"
        PACK_STICKERS -> "vnd.android.cursor.dir/vnd.$AUTHORITY.$STICKERS"
        ASSET_FILE -> if (uri.lastPathSegment?.endsWith(".png") == true) "image/png" else "image/webp"
        else -> null
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()

    companion object {
        const val AUTHORITY = BuildConfig.STICKER_AUTHORITY
        private const val METADATA = "metadata"
        private const val STICKERS = "stickers"
        private const val STICKERS_ASSET = "stickers_asset"
        private const val ALL_PACKS = 1
        private const val ONE_PACK = 2
        private const val PACK_STICKERS = 3
        private const val ASSET_FILE = 4
    }
}
