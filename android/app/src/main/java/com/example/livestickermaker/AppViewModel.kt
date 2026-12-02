package com.example.livestickermaker

import android.app.Activity
import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.livestickermaker.ads.AdsManager
import com.example.livestickermaker.sticker.BackgroundRemoverNotReadyException
import com.example.livestickermaker.sticker.ClipSource
import com.example.livestickermaker.sticker.GifClipSource
import com.example.livestickermaker.sticker.StickerMaker
import com.example.livestickermaker.sticker.StickerSettings
import com.example.livestickermaker.sticker.StickerTooBigException
import com.example.livestickermaker.sticker.UnsupportedClipException
import com.example.livestickermaker.store.Purchases
import com.example.livestickermaker.store.UsageLimit
import com.example.livestickermaker.whatsapp.PackStore
import com.example.livestickermaker.whatsapp.StickerPack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import java.io.File

/** Which screen is showing. */
sealed interface Screen {
    data object Home : Screen
    data class Pack(val packId: String) : Screen
    data class Edit(val packId: String) : Screen
    data class Working(val packId: String, val progress: Float, val message: String) : Screen
    data class Result(val packId: String, val stickerFile: File) : Screen
}

/** The popups that offer the Unlimited purchase. */
enum class Paywall { DailyLimit, GifLocked }

data class EditorState(
    val durationMs: Long = 0,
    val startMs: Long = 0,
    val lengthMs: Long = 3_000,
    val removeBackground: Boolean = true,
    val emoji: String = "😀",
    val preview: Bitmap? = null,
) {
    val maxLengthMs: Long get() = minOf(StickerMaker.MAX_LENGTH_MS, durationMs)
    val latestStartMs: Long get() = (durationMs - lengthMs).coerceAtLeast(0)
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val _screen = MutableStateFlow<Screen>(Screen.Home)
    val screen: StateFlow<Screen> = _screen.asStateFlow()

    private val _packs = MutableStateFlow<List<StickerPack>>(emptyList())
    val packs: StateFlow<List<StickerPack>> = _packs.asStateFlow()

    private val _editor = MutableStateFlow(EditorState())
    val editor: StateFlow<EditorState> = _editor.asStateFlow()

    private val _paywall = MutableStateFlow<Paywall?>(null)
    val paywall: StateFlow<Paywall?> = _paywall.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private var clip: ClipSource? = null
    private var previewJob: Job? = null

    /** Something to carry on with once the Unlimited purchase goes through. */
    private var afterPurchase: (() -> Unit)? = null

    init {
        PackStore.init(app)
        UsageLimit.init(app)
        refreshPacks()
        viewModelScope.launch {
            Purchases.hasUnlimited.collect { unlocked ->
                if (unlocked) {
                    _paywall.value = null
                    afterPurchase?.invoke()
                    afterPurchase = null
                }
            }
        }
    }

    fun pack(id: String): StickerPack? = _packs.value.firstOrNull { it.id == id }

    private fun refreshPacks() {
        _packs.value = PackStore.packs()
    }

    fun show(text: String) { _message.value = text }
    fun messageShown() { _message.value = null }

    // Packs

    fun createPack() {
        val pack = PackStore.createPack("My Stickers ${_packs.value.size + 1}")
        refreshPacks()
        _screen.value = Screen.Pack(pack.id)
    }

    fun openPack(id: String) { _screen.value = Screen.Pack(id) }

    fun renamePack(id: String, name: String) {
        PackStore.rename(id, name)
        refreshPacks()
    }

    fun deletePack(id: String) {
        PackStore.deletePack(id)
        refreshPacks()
        _screen.value = Screen.Home
    }

    fun deleteSticker(packId: String, fileName: String) {
        PackStore.deleteSticker(packId, fileName)
        refreshPacks()
    }

    fun back() {
        when (val s = _screen.value) {
            is Screen.Pack -> _screen.value = Screen.Home
            is Screen.Edit -> { closeClip(); _screen.value = Screen.Pack(s.packId) }
            is Screen.Result -> _screen.value = Screen.Pack(s.packId)
            is Screen.Working, Screen.Home -> Unit
        }
    }

    // Making a sticker

    fun startSticker(packId: String, uri: Uri) {
        viewModelScope.launch {
            _screen.value = Screen.Working(packId, -1f, "Opening your clip…")
            try {
                closeClip()
                val source = ClipSource.open(getApplication(), uri)
                if (source is GifClipSource && !Purchases.hasUnlimited.value) {
                    source.close()
                    _screen.value = Screen.Pack(packId)
                    afterPurchase = { startSticker(packId, uri) }
                    _paywall.value = Paywall.GifLocked
                    return@launch
                }
                clip = source
                _editor.update {
                    EditorState(
                        durationMs = source.durationMs,
                        lengthMs = minOf(3_000, source.durationMs, StickerMaker.MAX_LENGTH_MS),
                        removeBackground = it.removeBackground,
                        emoji = it.emoji,
                    )
                }
                _screen.value = Screen.Edit(packId)
                updatePreview()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("AppViewModel", "Couldn't open clip", e)
                show(friendlyMessage(e))
                _screen.value = Screen.Pack(packId)
            }
        }
    }

    fun setStart(ms: Long) {
        _editor.update { it.copy(startMs = ms.coerceIn(0, it.latestStartMs)) }
        updatePreview()
    }

    fun setLength(ms: Long) {
        _editor.update {
            val length = ms.coerceIn(minOf(1_000, it.durationMs), it.maxLengthMs)
            it.copy(lengthMs = length, startMs = it.startMs.coerceAtMost((it.durationMs - length).coerceAtLeast(0)))
        }
        updatePreview()
    }

    fun setRemoveBackground(on: Boolean) = _editor.update { it.copy(removeBackground = on) }
    fun setEmoji(emoji: String) = _editor.update { it.copy(emoji = emoji) }

    private fun updatePreview() {
        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            delay(150) // wait until the slider stops moving
            val frame = clip?.frameAt(_editor.value.startMs, 720) ?: return@launch
            _editor.update { it.copy(preview = frame) }
        }
    }

    /** The "Make Sticker" button. Checks the daily limit first. */
    fun onMakeStickerTapped(activity: Activity) {
        if (UsageLimit.canMakeSticker(Purchases.hasUnlimited.value)) {
            makeSticker(activity)
        } else {
            afterPurchase = { makeSticker(activity) }
            _paywall.value = Paywall.DailyLimit
        }
    }

    private fun makeSticker(activity: Activity) {
        val s = _screen.value as? Screen.Edit ?: return
        val source = clip ?: return
        val e = _editor.value
        val settings = StickerSettings(e.startMs, e.lengthMs, e.removeBackground)
        viewModelScope.launch {
            _screen.value = Screen.Working(s.packId, 0f, "Getting started…")
            val made = try {
                supervisorScope {
                    // Make the sticker and show the full-screen ad (if it's time
                    // for one) at the same time, so the ad fills the wait.
                    val making = async {
                        StickerMaker.make(getApplication(), source, settings) { fraction, text ->
                            _screen.update { cur ->
                                if (cur is Screen.Working) cur.copy(progress = fraction, message = text) else cur
                            }
                        }
                    }
                    AdsManager.showFullScreenAdIfDue(activity)
                    making.await()
                }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                Log.w("AppViewModel", "Sticker failed", ex)
                show(friendlyMessage(ex))
                _screen.value = Screen.Edit(s.packId)
                return@launch
            }
            try {
                val pack = withContext(Dispatchers.IO) {
                    PackStore.addSticker(s.packId, made.webp, made.trayIconPng, e.emoji)
                }
                UsageLimit.recordSticker()
                refreshPacks()
                closeClip()
                val file = PackStore.file(pack.id, pack.stickers.last().fileName) ?: error("Sticker missing")
                _screen.value = Screen.Result(s.packId, file)
            } catch (ex: Exception) {
                show(ex.message ?: "The sticker couldn't be saved.")
                _screen.value = Screen.Pack(s.packId)
            }
        }
    }

    // Paywall buttons

    fun onGetUnlimited(activity: Activity) {
        if (!Purchases.buy(activity)) {
            show("Google Play isn't ready yet. Check your internet connection and try again.")
        }
    }

    fun onWatchAd(activity: Activity) {
        _paywall.value = null
        viewModelScope.launch {
            if (AdsManager.showRewardedAd(activity)) {
                UsageLimit.unlockForRestOfToday()
                show("Unlocked! Make as many stickers as you like today.")
                afterPurchase?.invoke()
            } else {
                show("No ad finished, so nothing was unlocked. Try again in a moment.")
            }
            afterPurchase = null
        }
    }

    fun dismissPaywall() {
        _paywall.value = null
        afterPurchase = null
    }

    fun restorePurchase() {
        viewModelScope.launch {
            Purchases.restore()
            show(if (Purchases.hasUnlimited.value) "Unlimited is unlocked." else "No earlier purchase was found.")
        }
    }

    fun showGetUnlimited() {
        afterPurchase = null
        _paywall.value = Paywall.GifLocked
    }

    // WhatsApp

    fun onWhatsAppResult(resultCode: Int, validationError: String?) {
        when {
            resultCode == Activity.RESULT_OK -> show("Sticker pack added to WhatsApp!")
            validationError != null -> show("WhatsApp couldn't add the pack: $validationError")
        }
    }

    private fun closeClip() {
        previewJob?.cancel()
        clip?.close()
        clip = null
        _editor.update { it.copy(preview = null) }
    }

    override fun onCleared() = closeClip()

    private fun friendlyMessage(e: Exception): String = when (e) {
        is UnsupportedClipException, is BackgroundRemoverNotReadyException, is StickerTooBigException ->
            e.message ?: ""
        else -> "Something went wrong making the sticker. Try a different clip."
    }
}
