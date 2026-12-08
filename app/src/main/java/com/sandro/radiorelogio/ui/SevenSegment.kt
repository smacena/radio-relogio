package com.sandro.radiorelogio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

val LedRed = Color(0xFFFF2200)
val LedOff = Color(0xFF1A0500)

// Segmentos a, b, c, d, e, f, g — true = aceso.
private val SEGMENTS = mapOf(
    '0' to booleanArrayOf(true, true, true, true, true, true, false),
    '1' to booleanArrayOf(false, true, true, false, false, false, false),
    '2' to booleanArrayOf(true, true, false, true, true, false, true),
    '3' to booleanArrayOf(true, true, true, true, false, false, true),
    '4' to booleanArrayOf(false, true, true, false, false, true, true),
    '5' to booleanArrayOf(true, false, true, true, false, true, true),
    '6' to booleanArrayOf(true, false, true, true, true, true, true),
    '7' to booleanArrayOf(true, true, true, false, false, false, false),
    '8' to booleanArrayOf(true, true, true, true, true, true, true),
    '9' to booleanArrayOf(true, true, true, true, false, true, true)
)

@Composable
fun SevenSegmentDigit(
    char: Char,
    width: Dp = 118.dp,
    height: Dp = 216.dp,
    color: Color = LedRed,
    pointed: Boolean = true
) {
    val segs = SEGMENTS[char] ?: SEGMENTS['8']!!
    Canvas(modifier = Modifier.size(width, height)) {
        val w = size.width
        val h = size.height
        val t = w * 0.16f // espessura do segmento
        val gap = 7f // separação para os segmentos não encostarem um no outro
        val col = color
        val off = LedOff

        fun hSegment(x: Float, y: Float, rw: Float, on: Boolean) {
            val c = if (on) col else off
            if (pointed) {
                // Segmento horizontal com pontas afiadas nas extremidades.
                val p = Path().apply {
                    moveTo(x, y + t / 2)
                    lineTo(x + t / 2, y)
                    lineTo(x + rw - t / 2, y)
                    lineTo(x + rw, y + t / 2)
                    lineTo(x + rw - t / 2, y + t)
                    lineTo(x + t / 2, y + t)
                    close()
                }
                drawPath(p, c)
            } else {
                drawRoundRect(c, topLeft = Offset(x, y), size = Size(rw, t), cornerRadius = CornerRadius(3f, 3f))
            }
        }

        fun vSegment(x: Float, y: Float, rh: Float, on: Boolean) {
            val c = if (on) col else off
            if (pointed) {
                // Segmento vertical com pontas afiadas nas extremidades.
                val p = Path().apply {
                    moveTo(x + t / 2, y)
                    lineTo(x + t, y + t / 2)
                    lineTo(x + t, y + rh - t / 2)
                    lineTo(x + t / 2, y + rh)
                    lineTo(x, y + rh - t / 2)
                    lineTo(x, y + t / 2)
                    close()
                }
                drawPath(p, c)
            } else {
                drawRoundRect(c, topLeft = Offset(x, y), size = Size(t, rh), cornerRadius = CornerRadius(3f, 3f))
            }
        }

        val halfH = h / 2
        // a: topo, f: sup-esq, b: sup-dir, g: meio, e: inf-esq, c: inf-dir, d: base
        hSegment(gap, 0f, w - gap * 2, segs[0])
        vSegment(0f, gap, halfH - t - gap, segs[5])
        vSegment(w - t, gap, halfH - t - gap, segs[1])
        hSegment(gap, halfH - t / 2, w - gap * 2, segs[6])
        vSegment(0f, halfH + gap, halfH - t - gap, segs[4])
        vSegment(w - t, halfH + gap, halfH - t - gap, segs[2])
        hSegment(gap, h - t, w - gap * 2, segs[3])
    }
}

@Composable
fun SevenSegmentColon(color: Color = LedRed, height: Dp = 216.dp) {
    Canvas(modifier = Modifier.size(36.dp, height)) {
        val r = 11f
        drawCircle(color = color, radius = r, center = Offset(size.width / 2, size.height * 0.32f))
        drawCircle(color = color, radius = r, center = Offset(size.width / 2, size.height * 0.68f))
    }
}

@Composable
fun SevenSegmentSlash(color: Color = LedRed, width: Dp = 28.dp, height: Dp = 56.dp) {
    Canvas(modifier = Modifier.size(width, height)) {
        drawLine(
            color = color,
            start = Offset(size.width * 0.75f, 0f),
            end = Offset(size.width * 0.25f, size.height),
            strokeWidth = 7f
        )
    }
}

@Composable
fun SevenSegmentTime(hours: String, minutes: String, seconds: String? = null, color: Color = LedRed) {
    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        hours.forEach { SevenSegmentDigit(it, color = color, pointed = true) }
        SevenSegmentColon(color = color)
        minutes.forEach { SevenSegmentDigit(it, color = color, pointed = true) }
        if (seconds != null) {
            Spacer(modifier = Modifier.width(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                seconds.forEach { SevenSegmentDigit(it, width = 52.dp, height = 96.dp, color = color, pointed = true) }
            }
        }
    }
}

@Composable
fun SevenSegmentDate(date: String, color: Color = LedRed) {
    // Data no formato DD/MM/YYYY, ex: 11/12/2026, no mesmo estilo do relógio,
    // mas com as barras normais (sem pontas), só os números do relógio são pontudos.
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        date.forEach { ch ->
            when (ch) {
                '/' -> SevenSegmentSlash(color = color)
                else -> SevenSegmentDigit(ch, width = 30.dp, height = 56.dp, color = color, pointed = false)
            }
        }
    }
}
