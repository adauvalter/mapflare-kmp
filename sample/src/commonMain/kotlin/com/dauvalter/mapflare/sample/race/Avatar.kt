package com.dauvalter.mapflare.sample.race

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dauvalter.mapflare.sample.Ink

internal class Look(val jersey: Color, val skin: Skin, val hair: Hair, val hairColor: Color)

internal enum class Skin(val color: Color) {
    Light(Color(0xFFF6CFB2)),
    Tan(Color(0xFFDDA074)),
    Brown(Color(0xFFB0734A)),
    Dark(Color(0xFF7A4A30)),
}

internal enum class Hair { Short, Bob, Long, Bun, Curly, Cap }

/** A racer's portrait, drawn so that the sample needs no pictures of real people. */
@Composable
internal fun Avatar(look: Look, size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size).clip(CircleShape).background(lerp(look.jersey, Color(0xFF10141F), 0.62f))) {
        portrait(look)
    }
}

/** What stands on the map: the portrait in a ring of the racer's colour, with the rank. */
@Composable
internal fun RacerMarker(look: Look, rank: Int, isFocused: Boolean) {
    val portrait = if (isFocused) 54.dp else 42.dp
    Box(Modifier.padding(horizontal = 6.dp)) {
        Canvas(Modifier.align(Alignment.BottomCenter).size(18.dp, 12.dp)) {
            val tip = Path().apply {
                moveTo(0f, 0f)
                lineTo(size.width, 0f)
                lineTo(size.width / 2, size.height)
                close()
            }
            drawPath(tip, look.jersey)
        }
        Box(Modifier.padding(bottom = 8.dp).background(look.jersey, CircleShape).padding(3.dp)) {
            Avatar(look, portrait)
        }
        Text(
            "$rank",
            Modifier.align(Alignment.TopEnd).background(Ink, CircleShape).padding(horizontal = 6.dp, vertical = 1.dp),
            color = look.jersey,
            fontSize = 12.sp,
            fontWeight = FontWeight.Black,
        )
    }
}

private fun DrawScope.portrait(look: Look) {
    val unit = size.minDimension / 100
    val skin = look.skin.color
    val shade = lerp(skin, Color(0xFF3B1F14), 0.22f)

    fun at(x: Float, y: Float) = Offset(x * unit, y * unit)

    fun oval(color: Color, left: Float, top: Float, width: Float, height: Float) =
        drawOval(color, at(left, top), Size(width * unit, height * unit))

    fun block(color: Color, left: Float, top: Float, width: Float, height: Float, corner: Float) =
        drawRoundRect(color, at(left, top), Size(width * unit, height * unit), CornerRadius(corner * unit))

    // Behind the head.
    when (look.hair) {
        Hair.Long -> block(look.hairColor, 24f, 22f, 52f, 62f, 24f)
        Hair.Bob -> block(look.hairColor, 24f, 20f, 52f, 46f, 22f)
        Hair.Bun -> drawCircle(look.hairColor, 12 * unit, at(50f, 13f))
        else -> Unit
    }
    // Shoulders in the jersey, neck and head.
    oval(look.jersey, 12f, 78f, 76f, 60f)
    block(Color.White.copy(alpha = 0.35f), 46f, 84f, 8f, 30f, 2f)
    block(shade, 42f, 62f, 16f, 22f, 8f)
    oval(skin, 30f, 22f, 40f, 48f)
    oval(skin, 26f, 42f, 8f, 11f)
    oval(skin, 66f, 42f, 8f, 11f)

    hairline(look, unit)

    // Face.
    drawCircle(Ink, 2.6f * unit, at(42f, 47f))
    drawCircle(Ink, 2.6f * unit, at(58f, 47f))
    drawArc(Ink, 20f, 140f, false, at(43f, 50f), Size(14 * unit, 11 * unit), style = stroke(2.4f * unit))
}

private fun DrawScope.hairline(look: Look, unit: Float) {
    val color = look.hairColor
    val fringe = Path().apply {
        moveTo(28 * unit, 44 * unit)
        cubicTo(24 * unit, 8 * unit, 76 * unit, 8 * unit, 72 * unit, 44 * unit)
        cubicTo(68 * unit, 30 * unit, 56 * unit, 30 * unit, 46 * unit, 31 * unit)
        cubicTo(38 * unit, 31 * unit, 31 * unit, 34 * unit, 28 * unit, 44 * unit)
        close()
    }
    when (look.hair) {
        Hair.Curly -> for ((x, y) in listOf(30 to 32, 36 to 22, 47 to 17, 58 to 19, 67 to 26, 71 to 36)) {
            drawCircle(color, 9.5f * unit, Offset(x * unit, y * unit))
        }

        Hair.Cap -> {
            drawPath(fringe, look.jersey)
            drawRoundRect(
                lerp(look.jersey, Color.Black, 0.25f),
                Offset(40 * unit, 29 * unit),
                Size(42 * unit, 7 * unit),
                CornerRadius(4 * unit),
            )
        }

        else -> {
            drawPath(fringe, color)
            // A headband.
            drawArc(
                look.jersey,
                200f,
                140f,
                false,
                Offset(29.5f * unit, 27 * unit),
                Size(41 * unit, 26 * unit),
                style = stroke(4 * unit),
            )
        }
    }
}

private fun stroke(width: Float) = androidx.compose.ui.graphics.drawscope.Stroke(width)
