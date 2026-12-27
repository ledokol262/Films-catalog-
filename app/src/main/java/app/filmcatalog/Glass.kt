@file:android.annotation.SuppressLint("NewApi")

package app.filmcatalog

import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.draw
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp

// Свой «движок стекла»: запоминает то, что нарисовано под панелью, и размывает это (Android 12+)
class Backdrop {
    val node: Any? = if (Build.VERSION.SDK_INT >= 31) RenderNode("backdrop") else null
    var pos by mutableStateOf(Offset.Zero)
}

val AppBackdrop = Backdrop()

fun Modifier.backdropSource(b: Backdrop): Modifier = onGloballyPositioned { b.pos = it.positionInRoot() }
    .drawWithContent {
        val canvas = drawContext.canvas.nativeCanvas
        val node = b.node as? RenderNode
        if (node != null && canvas.isHardwareAccelerated) {
            node.setPosition(0, 0, size.width.toInt(), size.height.toInt())
            val rec = node.beginRecording()
            draw(this, layoutDirection, Canvas(rec), size) { this@drawWithContent.drawContent() }
            node.endRecording()
            canvas.drawRenderNode(node)
        } else drawContent()
    }

fun Modifier.liquidGlass(b: Backdrop, shape: Shape): Modifier = composed {
    val cs = MaterialTheme.colorScheme
    val dark = cs.background.red < 0.5f
    var pos by remember { mutableStateOf(Offset.Zero) }
    val blur = remember { if (Build.VERSION.SDK_INT >= 31) RenderNode("glass") else null }
    val real = Build.VERSION.SDK_INT >= 31
    onGloballyPositioned { pos = it.positionInRoot() }
        .clip(shape)
        .drawBehind {
            drawIntoCanvas { c ->
                val src = b.node as? RenderNode
                val canvas = c.nativeCanvas
                if (blur != null && src != null && canvas.isHardwareAccelerated) {
                    blur.setPosition(0, 0, size.width.toInt(), size.height.toInt())
                    blur.setRenderEffect(RenderEffect.createBlurEffect(Ui.blur, Ui.blur, Shader.TileMode.CLAMP))
                    val rec = blur.beginRecording()
                    rec.drawColor(cs.background.toArgb())
                    rec.translate(b.pos.x - pos.x, b.pos.y - pos.y)
                    rec.drawRenderNode(src)
                    blur.endRecording()
                    canvas.drawRenderNode(blur)
                }
            }
        }
        // оттенок, блик сверху и светлая кромка
        .background(cs.surface.copy(alpha = if (!real) 0.92f else ((if (dark) 0.45f else 0.38f) * Ui.tint).coerceIn(0.08f, 0.92f)))
        .background(Brush.verticalGradient(0f to Color.White.copy(alpha = ((if (dark) 0.14f else 0.55f) * Ui.shine).coerceIn(0f, 1f)), 0.5f to Color.Transparent))
        .border(
            1.2.dp,
            Brush.linearGradient(listOf(Color.White.copy(alpha = ((if (dark) 0.55f else 1f) * Ui.shine).coerceIn(0f, 1f)), Color.White.copy(alpha = 0.06f), Color.White.copy(alpha = if (dark) 0.30f else 0.8f))),
            shape
        )
}

// Мягкое растворение списка под верхними кнопками
fun Modifier.topFade(): Modifier = graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithContent {
        drawContent()
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = 0f, endY = 22.dp.toPx()), blendMode = BlendMode.DstIn)
    }
