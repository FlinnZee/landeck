package com.tknirmal.landeck.ui

import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val cache = HashMap<String, ImageVector>()

// names the PC's action deck may use that the shared set spells differently
private val ALIASES = mapOf(
    "volume-1" to "volume", "volume-2" to "volume", "volume-up" to "volume", "mute" to "volume-x",
    "screenshot" to "camera", "desktop" to "layout", "reboot" to "restart", "shutdown" to "power",
    "sleep" to "moon", "rocket" to "zap", "star" to "sparkles", "app" to "apps",
)

fun glyph(name: String): ImageVector = cache.getOrPut(name) {
    val parts = GLYPHS[name] ?: GLYPHS[ALIASES[name] ?: ""] ?: GLYPHS["zap"].orEmpty()
    ImageVector.Builder(name = name, defaultWidth = 24.dp, defaultHeight = 24.dp,
        viewportWidth = 24f, viewportHeight = 24f).apply {
        for (raw in parts) {
            val filled = raw.startsWith("F")
            val nodes = PathParser().parsePathString(if (filled) raw.substring(1) else raw).toNodes()
            addPath(
                pathData = nodes,
                fill = if (filled) SolidColor(Color.White) else null,
                stroke = if (filled) null else SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
    }.build()
}

@Composable
fun Glyph(name: String, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current, size: Dp = 22.dp) {
    Icon(painter = rememberVectorPainter(glyph(name)), contentDescription = null, tint = tint,
        modifier = modifier.size(size))
}
