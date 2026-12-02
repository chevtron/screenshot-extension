package com.example.livestickermaker.sticker

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenter
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlinx.coroutines.tasks.await
import java.io.Closeable

class BackgroundRemoverNotReadyException : Exception(
    "The background remover is still downloading to your phone. " +
        "Try again in a minute, or turn off “Remove background”."
)

/**
 * Cuts the main subject (person, pet, object) out of a picture, leaving a
 * see-through background. Uses Google's free on-device ML Kit tool.
 */
class BackgroundRemover : Closeable {
    private val segmenter: SubjectSegmenter = newSegmenter()

    suspend fun cutOut(bitmap: Bitmap): Bitmap {
        val result = try {
            segmenter.process(InputImage.fromBitmap(bitmap, 0)).await()
        } catch (e: MlKitException) {
            if (e.errorCode == MlKitException.UNAVAILABLE) throw BackgroundRemoverNotReadyException()
            throw e
        }
        return result.foregroundBitmap
            ?: Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
    }

    override fun close() = segmenter.close()

    companion object {
        private fun newSegmenter(): SubjectSegmenter = SubjectSegmentation.getClient(
            SubjectSegmenterOptions.Builder().enableForegroundBitmap().build()
        )

        /** Starts downloading the tool in the background so it's ready when needed. */
        fun prepare(context: Context) {
            val segmenter = newSegmenter()
            ModuleInstall.getClient(context)
                .installModules(ModuleInstallRequest.newBuilder().addApi(segmenter).build())
                .addOnFailureListener { Log.w("BackgroundRemover", "Model download not started", it) }
                .addOnCompleteListener { segmenter.close() }
        }
    }
}
