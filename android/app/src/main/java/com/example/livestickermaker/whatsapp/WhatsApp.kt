package com.example.livestickermaker.whatsapp

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

/** Sends a sticker pack to WhatsApp (the official "add sticker pack" request). */
object WhatsApp {
    private const val CONSUMER = "com.whatsapp"
    private const val BUSINESS = "com.whatsapp.w4b"

    fun isInstalled(context: Context): Boolean = installed(context, CONSUMER) || installed(context, BUSINESS)

    /** The request to open in WhatsApp, or null if WhatsApp isn't on the phone. */
    fun addPackIntent(context: Context, pack: StickerPack): Intent? {
        val base = Intent("com.whatsapp.intent.action.ENABLE_STICKER_PACK").apply {
            putExtra("sticker_pack_id", pack.id)
            putExtra("sticker_pack_authority", StickerContentProvider.AUTHORITY)
            putExtra("sticker_pack_name", pack.name)
        }
        val consumer = installed(context, CONSUMER)
        val business = installed(context, BUSINESS)
        return when {
            consumer && business -> Intent.createChooser(base, "Add to which WhatsApp?")
            consumer -> base.setPackage(CONSUMER)
            business -> base.setPackage(BUSINESS)
            else -> null
        }
    }

    private fun installed(context: Context, packageName: String): Boolean = try {
        if (Build.VERSION.SDK_INT >= 33) {
            context.packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(packageName, 0)
        }
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }
}
