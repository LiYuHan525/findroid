package dev.jdtech.jellyfin.utils

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.SurfaceView
import androidx.media3.ui.PlayerView
import dev.jdtech.jellyfin.player.core.domain.models.Trickplay

fun captureCurrentVideoFrame(
    playerView: PlayerView,
    positionMs: Long,
    fallbackTrickplay: Trickplay?,
    onResult: (Bitmap?) -> Unit,
) {
    val surfaceView = playerView.videoSurfaceView as? SurfaceView
    val surface = surfaceView?.holder?.surface
    val width = surfaceView?.width ?: 0
    val height = surfaceView?.height ?: 0

    fun trickplayFallback(): Bitmap? {
        val trickplay = fallbackTrickplay ?: return null
        if (trickplay.interval <= 0 || trickplay.images.isEmpty()) return null
        val index =
            (positionMs / trickplay.interval).toInt().coerceIn(0, trickplay.images.lastIndex)
        return trickplay.images[index]
    }

    if (surfaceView == null || surface == null || !surface.isValid || width <= 0 || height <= 0) {
        onResult(trickplayFallback())
        return
    }

    val targetWidth = 480
    val targetHeight = (targetWidth.toFloat() * height / width).toInt().coerceIn(120, 480)
    val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)

    try {
        PixelCopy.request(
            surfaceView,
            bitmap,
            { copyResult ->
                if (copyResult == PixelCopy.SUCCESS) {
                    onResult(bitmap)
                } else {
                    bitmap.recycle()
                    onResult(trickplayFallback())
                }
            },
            Handler(Looper.getMainLooper()),
        )
    } catch (_: Exception) {
        bitmap.recycle()
        onResult(trickplayFallback())
    }
}
