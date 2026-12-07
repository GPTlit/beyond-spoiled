package com.example.performance

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import coil.request.ImageRequest
import coil.size.Precision

/**
 * Builds tier- and thermal-aware bounded Coil ImageRequests so scrolling lists never
 * decode full-resolution remote images into oversized bitmaps on budget or warm devices.
 */
object CoilImageRequests {
    fun build(
        context: Context,
        url: String,
        widthPx: Int,
        heightPx: Int,
        cfg: AdaptiveRuntimeConfig,
        crossfadeMs: Int = cfg.imageCrossfadeMs
    ): ImageRequest {
        return ImageRequest.Builder(context)
            .data(url)
            .size(widthPx.coerceAtLeast(32), heightPx.coerceAtLeast(32))
            .precision(Precision.INEXACT)
            .bitmapConfig(if (cfg.useRgb565Images) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888)
            .allowHardware(!cfg.useRgb565Images)
            .crossfade(crossfadeMs)
            .build()
    }
}

@Composable
fun rememberBoundedImageRequest(
    url: String?,
    widthPx: Int,
    heightPx: Int,
    crossfadeMs: Int? = null
): ImageRequest? {
    val cleanUrl = url?.trim()?.takeIf { it.isNotBlank() } ?: return null
    val context = LocalContext.current
    val runtimeConfig = LocalAdaptiveRuntimeConfig.current
    val resolvedCrossfade = crossfadeMs ?: runtimeConfig.imageCrossfadeMs
    return remember(
        cleanUrl,
        widthPx,
        heightPx,
        runtimeConfig.useRgb565Images,
        resolvedCrossfade
    ) {
        CoilImageRequests.build(
            context = context,
            url = cleanUrl,
            widthPx = widthPx,
            heightPx = heightPx,
            cfg = runtimeConfig,
            crossfadeMs = resolvedCrossfade
        )
    }
}
