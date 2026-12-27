/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.core.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import org.schabi.newpipe.extractor.InfoItem

@Composable
fun iconForInfoType(infoType: InfoItem.InfoType, intrinsicSize: Size? = null): Painter {
    val vector = when (infoType) {
        // Song
        InfoItem.InfoType.STREAM -> Icons.Rounded.MusicNote
        // Album / Playlist
        InfoItem.InfoType.PLAYLIST -> Icons.AutoMirrored.Rounded.List
        // Artist or Channel
        InfoItem.InfoType.CHANNEL -> Icons.Rounded.Person
        // Comment (unused in here but kept for exhaustive branching)
        InfoItem.InfoType.COMMENT -> Icons.AutoMirrored.Rounded.Comment
    }
    val vectorPainter = rememberVectorPainter(vector)
    val tintColor = MaterialTheme.colorScheme.primary
    return remember(vectorPainter, tintColor, intrinsicSize) {
        forwardingPainter(
            painter = vectorPainter,
            colorFilter = ColorFilter.tint(color = tintColor),
            intrinsicSize = intrinsicSize,
        )
    }
}

val CenteredSquareShape: Shape = object : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val minSide = minOf(size.width, size.height)
        val offsetX = (size.width - minSide) / 2f
        val offsetY = (size.height - minSide) / 2f
        val rect = Rect(
            left = offsetX,
            top = offsetY,
            right = offsetX + minSide,
            bottom = offsetY + minSide,
        )
        return Outline.Rectangle(rect)
    }

    override fun toString(): String = "CenteredSquareShape"
}
