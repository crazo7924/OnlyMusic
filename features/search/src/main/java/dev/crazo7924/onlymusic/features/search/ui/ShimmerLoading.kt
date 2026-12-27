/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.features.search.ui

import androidx.compose.animation.core.EaseInOutQuart
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

private const val SHIMMER_END_VALUE = 500f
private const val SHIMMER_BAND_WIDTH = 180f

@Composable
fun rememberShimmerOffset(durationMillis: Int = 1000): State<Float> {
    val transition = rememberInfiniteTransition(label = "shimmer")
    return transition.animateFloat(
        initialValue = 0f,
        targetValue = SHIMMER_END_VALUE,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = durationMillis,
                easing = EaseInOutQuart,
            ),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shimmerOffset",
    )
}

@Composable
fun Modifier.shimmerLoading(
    durationMillis: Int = 1000,
    offsetState: State<Float> = rememberShimmerOffset(durationMillis),
): Modifier {
    val colors = remember {
        listOf(
            Color.LightGray.copy(alpha = 0.08f),
            Color.LightGray.copy(alpha = 0.22f),
            Color.LightGray.copy(alpha = 0.08f),
        )
    }
    return drawBehind {
        val offset = offsetState.value
        drawRect(
            brush = Brush.linearGradient(
                colors = colors,
                start = Offset(x = offset, y = offset),
                end = Offset(x = offset + SHIMMER_BAND_WIDTH, y = offset + SHIMMER_BAND_WIDTH),
            )
        )
    }
}
