package com.example.ui.components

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

/**
 * Renders the animated ContraPay GIF logo (`R.raw.contrapay_logo_anim`) using native
 * ImageDecoder + AnimatedImageDrawable on API 28+, with clean fallback to the matching
 * static logo frame on API 24-27. Zero extra libraries required.
 */
@Composable
fun AnimatedContraPayLogo(
    modifier: Modifier = Modifier,
    @RawRes gifResId: Int = R.raw.contrapay_logo_anim,
    scaleType: ImageView.ScaleType = ImageView.ScaleType.FIT_CENTER,
    backdropColor: Color = Color(0xFFF1F1F2),
    loopInfinitely: Boolean = true,
    contentDescriptionText: String = "ContraPay animated logo"
) {
    val context = LocalContext.current
    val animatedDrawable = remember(context, gifResId, loopInfinitely) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                val source = ImageDecoder.createSource(context.resources, gifResId)
                val drawable = ImageDecoder.decodeDrawable(source)
                if (drawable is AnimatedImageDrawable) {
                    drawable.repeatCount = if (loopInfinitely) {
                        AnimatedImageDrawable.REPEAT_INFINITE
                    } else {
                        0
                    }
                    drawable.start()
                    drawable
                } else {
                    null
                }
            }.getOrNull()
        } else {
            null
        }
    }

    Box(
        modifier = modifier
            .background(backdropColor)
            .semantics { contentDescription = contentDescriptionText },
        contentAlignment = Alignment.Center
    ) {
        if (animatedDrawable != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    ImageView(ctx).apply {
                        this.scaleType = scaleType
                        setImageDrawable(animatedDrawable)
                        contentDescription = contentDescriptionText
                    }
                },
                update = { view ->
                    view.scaleType = scaleType
                    if (view.drawable !== animatedDrawable) {
                        view.setImageDrawable(animatedDrawable)
                    }
                    if (!animatedDrawable.isRunning) {
                        animatedDrawable.start()
                    }
                },
                onRelease = { view ->
                    runCatching { animatedDrawable.stop() }
                    view.setImageDrawable(null)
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
