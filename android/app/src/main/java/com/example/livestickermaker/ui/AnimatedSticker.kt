package com.example.livestickermaker.ui

import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.widget.ImageView
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File

/** Plays an animated sticker file on screen. */
@Composable
fun AnimatedSticker(file: File, modifier: Modifier = Modifier) {
    AndroidView(
        factory = { context -> ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER } },
        update = { view ->
            val key = "${file.path}:${file.lastModified()}"
            if (view.tag != key) {
                view.tag = key
                try {
                    val drawable = ImageDecoder.decodeDrawable(ImageDecoder.createSource(file))
                    view.setImageDrawable(drawable)
                    (drawable as? AnimatedImageDrawable)?.start()
                } catch (e: Exception) {
                    view.setImageDrawable(null)
                }
            }
        },
        modifier = modifier,
    )
}
