package app.pakka.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Where a cheque image comes from. Samples are clearly marked as samples in the UI. */
sealed interface ImageSource {
    data class FromUri(val uri: Uri) : ImageSource
    data class FromAsset(val path: String, val label: String) : ImageSource
    data class FromBitmap(val bitmap: Bitmap) : ImageSource
    data class FromFile(val file: java.io.File) : ImageSource

    suspend fun load(context: Context): Bitmap = withContext(Dispatchers.IO) {
        when (this@ImageSource) {
            is FromBitmap -> bitmap
            is FromUri -> decode(ImageDecoder.createSource(context.contentResolver, uri))
            is FromAsset -> decode(ImageDecoder.createSource(context.assets, path))
            is FromFile -> decode(ImageDecoder.createSource(file))
        }
    }

    private fun decode(src: ImageDecoder.Source): Bitmap =
        ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE   // pixels must be readable
            val longest = maxOf(info.size.width, info.size.height)
            if (longest > 2400) decoder.setTargetSampleSize(longest / 2000)
        }
}
