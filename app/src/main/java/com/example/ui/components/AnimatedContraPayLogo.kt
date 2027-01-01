package com.example.ui.components

import android.app.ActivityManager
import android.content.Context
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.os.Build
import android.widget.ImageView
import androidx.annotation.RawRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Renders the animated ContraPay GIF logo (`R.raw.contrapay_logo_anim`) using native
 * ImageDecoder + AnimatedImageDrawable on API 28+, safely decoded off the main thread
 * with downsampling and software allocation so scrolling lists and active APK downloads
 * never trigger OOM or HWUI/RenderThread crashes. Immediately displays the matching
 * static logo frame while loading, on low-RAM devices, on API 24-27, or if decoding fails.
 */
@Composable
fun AnimatedContraPayLogo(
    modifier: Modifier = Modifier,
    @RawRes gifResId: Int = R.raw.contrapay_logo_anim,
    scaleType: ImageView.ScaleType = ImageView.ScaleType.FIT_CENTER,
    backdropColor: Color = Color(0xFFF1F1F2),
    loopInfinitely: Boolean = true,
    maxDecodeWidthPx: Int = 480,
    enableAnimation: Boolean = true,
    contentDescriptionText: String = "ContraPay animated logo"
) {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    val isLowRamDevice = remember(appContext) {
        runCatching {
            val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            am?.isLowRamDevice == true
        }.getOrDefault(false)
    }

    val animatedDrawable by produceState<AnimatedImageDrawable?>(
        initialValue = null,
        key1 = appContext,
        key2 = gifResId,
        key3 = Triple(loopInfinitely, maxDecodeWidthPx, enableAnimation && !isLowRamDevice)
    ) {
        value = if (enableAnimation && !isLowRamDevice && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            withContext(Dispatchers.IO) {
                runCatching {
                    val source = ImageDecoder.createSource(appContext.resources, gifResId)
                    val decoded = ImageDecoder.decodeDrawable(source) { decoder, info, _ ->
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        val srcW = info.size.width
                        val srcH = info.size.height
                        if (maxDecodeWidthPx > 0 && srcW > maxDecodeWidthPx && srcH > 0) {
                            val ratio = maxDecodeWidthPx.toFloat() / srcW.toFloat()
                            val targetW = maxDecodeWidthPx.coerceAtLeast(1)
                            val targetH = (srcH * ratio).toInt().coerceAtLeast(1)
                            decoder.setTargetSize(targetW, targetH)
                        }
                    }
                    if (decoded is AnimatedImageDrawable) {
                        decoded.repeatCount = if (loopInfinitely) {
                            AnimatedImageDrawable.REPEAT_INFINITE
                        } else {
                            0
                        }
                        decoded
                    } else {
                        null
                    }
                }.getOrNull()
            }
        } else {
            null
        }
    }

    val currentDrawable = animatedDrawable
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && currentDrawable != null) {
        DisposableEffect(currentDrawable) {
            onDispose {
                runCatching { currentDrawable.stop() }
            }
        }
    }

    Box(
        modifier = modifier
            .background(backdropColor)
            .semantics { contentDescription = contentDescriptionText },
        contentAlignment = Alignment.Center
    ) {
        if (currentDrawable != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    ImageView(ctx).apply {
                        this.scaleType = scaleType
                        contentDescription = contentDescriptionText
                        runCatching {
                            setImageDrawable(currentDrawable)
                        }
                        post {
                            if (isAttachedToWindow) {
                                runCatching {
                                    if (!currentDrawable.isRunning) {
                                        currentDrawable.start()
                                    }
                                }
                            }
                        }
                    }
                },
                update = { view ->
                    if (view.scaleType != scaleType) {
                        view.scaleType = scaleType
                    }
                    if (view.drawable !== currentDrawable) {
                        runCatching { view.setImageDrawable(currentDrawable) }
                        view.post {
                            if (view.isAttachedToWindow) {
                                runCatching {
                                    if (!currentDrawable.isRunning) {
                                        currentDrawable.start()
                                    }
                                }
                            }
                        }
                    }
                },
                onRelease = { view ->
                    runCatching { currentDrawable.stop() }
                    runCatching { view.setImageDrawable(null) }
                }
            )
        } else {
            Image(
                painter = painterResource(id = R.drawable.ic_contrapay_logo_anim_static),
                contentDescription = contentDescriptionText,
                contentScale = if (scaleType == ImageView.ScaleType.CENTER_CROP) {
                    ContentScale.Crop
                } else {
                    ContentScale.Fit
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
