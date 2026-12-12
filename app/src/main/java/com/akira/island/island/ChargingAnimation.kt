package com.akira.island.island

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import com.akira.island.core.IslandBus
import com.akira.island.core.tr
import com.akira.island.data.ChargingAnimStyle
import com.akira.island.data.SettingsRepo
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Анимация зарядки на весь экран, как в Pika: все стили рисуются кодом на Canvas —
 * без картинок и видео, поэтому приложение остаётся лёгким. Касание закрывает анимацию.
 */
@Composable
fun ChargingAnimationOverlay(onDismiss: () -> Unit) {
    val s by SettingsRepo.state.collectAsState()
    val battery by IslandBus.battery.collectAsState()
    val color = Color(s.chargingAnimColor)
    val fraction = if (battery.level >= 0) battery.level / 100f else 0.5f
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val fade by animateFloatAsState(if (shown) 1f else 0f, tween(450), label = "chargingFade")
    Box(
        Modifier
            .fillMaxSize()
            .alpha(fade)
            .background(Color(0xFF04050A))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onDismiss() },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            if (size.minDimension <= 0f) return@Canvas
            drawRect(
                Brush.radialGradient(
                    listOf(color.copy(alpha = 0.20f), Color.Transparent),
                    center = center,
                    radius = size.minDimension * 0.78f,
                )
            )
        }
        ChargingAnimCanvas(s.chargingAnimStyle, color, fraction, Modifier.fillMaxSize())
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (s.chargingAnimPercent && battery.level >= 0) {
                Text(
                    "${battery.level}%",
                    color = Color.White,
                    fontSize = 76.sp,
                    fontWeight = FontWeight.Light,
                    textAlign = TextAlign.Center,
                    style = TextStyle(shadow = Shadow(Color.Black.copy(alpha = 0.45f), Offset(0f, 4f), 18f)),
                )
            }
            Text(
                tr("Зарядка", "Charging"),
                color = Color.White.copy(alpha = 0.78f),
                fontSize = 17.sp,
                fontWeight = FontWeight.Medium,
                style = TextStyle(shadow = Shadow(Color.Black.copy(alpha = 0.45f), Offset(0f, 2f), 10f)),
            )
        }
    }
}

/** Один стиль анимации; тот же рисунок показывается миниатюрой в настройках. */
@Composable
fun ChargingAnimCanvas(style: ChargingAnimStyle, color: Color, fraction: Float, modifier: Modifier = Modifier) {
    var time by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var start = -1L
        while (true) {
            withFrameNanos { frame ->
                if (start < 0L) start = frame
                time = (frame - start) / 1_000_000_000f
            }
        }
    }
    Canvas(modifier) {
        // Нулевой размер: у сот и сетки пульса шаг стал бы нулевым — бесконечный цикл
        if (size.minDimension <= 0f) return@Canvas
        drawRect(
            Brush.radialGradient(
                listOf(color.copy(alpha = 0.13f), Color.Transparent),
                center = center,
                radius = size.minDimension * 0.72f,
            )
        )
        val f = fraction.coerceIn(0f, 1f)
        when (style) {
            ChargingAnimStyle.RING -> drawRing(time, f, color)
            ChargingAnimStyle.DOUBLE_RING -> drawDoubleRing(time, f, color)
            ChargingAnimStyle.WAVE -> drawWave(time, f, color)
            ChargingAnimStyle.BUBBLES -> drawBubbles(time, f, color)
            ChargingAnimStyle.PARTICLES -> drawParticles(time, f, color)
            ChargingAnimStyle.STARS -> drawStars(time, f, color)
            ChargingAnimStyle.MINIMAL -> drawMinimal(time, f, color)
            ChargingAnimStyle.BOLT -> drawBolt(time, f, color)
            ChargingAnimStyle.NEON_FRAME -> drawNeonFrame(time, f, color)
            ChargingAnimStyle.BATTERY -> drawBattery(time, f, color)
            ChargingAnimStyle.DOTS -> drawDots(time, f, color)
            ChargingAnimStyle.BARS -> drawBars(time, f, color)
            ChargingAnimStyle.PULSE_LINE -> drawPulseLine(time, f, color)
            ChargingAnimStyle.RIPPLE -> drawRipple(time, f, color)
            ChargingAnimStyle.FIREFLIES -> drawFireflies(time, f, color)
            ChargingAnimStyle.RAIN -> drawRain(time, f, color)
            ChargingAnimStyle.AURORA -> drawAurora(time, f, color)
            ChargingAnimStyle.HEX -> drawHex(time, f, color)
            ChargingAnimStyle.SPIRAL -> drawSpiral(time, f, color)
            ChargingAnimStyle.COMET -> drawComet(time, f, color)
        }
    }
}

// ---------- общие помощники ----------

private fun hash01(n: Int): Float {
    val x = sin(n * 127.1f + 311.7f) * 43758.5453f
    return x - floor(x)
}

private fun frac(x: Float): Float = x - floor(x)

private fun lightOf(color: Color): Color = lerp(color, Color.White, 0.6f)

private fun deepOf(color: Color): Color = lerp(color, Color(0xFF7D5CFF), 0.35f)

private fun DrawScope.glowDot(at: Offset, radius: Float, color: Color, alpha: Float = 1f) {
    drawCircle(color.copy(alpha = 0.10f * alpha), radius * 2.6f, at)
    drawCircle(color.copy(alpha = 0.18f * alpha), radius * 1.7f, at)
    drawCircle(color.copy(alpha = 0.85f * alpha), radius, at)
    drawCircle(Color.White.copy(alpha = 0.9f * alpha), radius * 0.45f, at)
}

private fun DrawScope.glowArc(
    topLeft: Offset, arcSize: Size, start: Float, sweep: Float,
    color: Color, width: Float, alpha: Float = 1f,
) {
    drawArc(color.copy(alpha = 0.10f * alpha), start, sweep, false, topLeft, arcSize,
        style = Stroke(width * 2.8f, cap = StrokeCap.Round))
    drawArc(color.copy(alpha = 0.20f * alpha), start, sweep, false, topLeft, arcSize,
        style = Stroke(width * 1.8f, cap = StrokeCap.Round))
    drawArc(color.copy(alpha = alpha), start, sweep, false, topLeft, arcSize,
        style = Stroke(width, cap = StrokeCap.Round))
}

private fun polar(center: Offset, radius: Float, degrees: Float): Offset {
    val rad = degrees * PI.toFloat() / 180f
    return Offset(center.x + radius * cos(rad), center.y + radius * sin(rad))
}

private fun boltPath(center: Offset, scale: Float): Path {
    // Молния: точки относительно центра, масштаб — в пикселях на единицу
    val pts = listOf(
        0.14f to -0.50f, -0.20f to 0.10f, -0.03f to 0.10f,
        -0.14f to 0.50f, 0.22f to -0.12f, 0.04f to -0.12f,
    )
    return Path().apply {
        pts.forEachIndexed { i, (x, y) ->
            val px = center.x + x * scale
            val py = center.y + y * scale
            if (i == 0) moveTo(px, py) else lineTo(px, py)
        }
        close()
    }
}

// ---------- стили ----------

private fun DrawScope.drawRing(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    val r = m * 0.36f
    val w = m * 0.034f
    val topLeft = Offset(center.x - r, center.y - r)
    val arcSize = Size(r * 2, r * 2)
    // вращающиеся деления снаружи
    for (i in 0 until 60) {
        val a = i * 6f + time * 14f
        val wave = 0.5f + 0.5f * sin(time * 2.4f - i * 0.42f)
        val inner = polar(center, r + m * 0.045f, a)
        val outer = polar(center, r + m * (0.062f + 0.02f * wave), a)
        drawLine(color.copy(alpha = 0.10f + 0.30f * wave), inner, outer, strokeWidth = m * 0.006f, cap = StrokeCap.Round)
    }
    drawCircle(color.copy(alpha = 0.13f), r, center, style = Stroke(w))
    if (fraction > 0.001f) {
        val sweep = 360f * fraction
        drawArc(color.copy(alpha = 0.10f), -90f, sweep, false, topLeft, arcSize,
            style = Stroke(w * 2.8f, cap = StrokeCap.Round))
        drawArc(color.copy(alpha = 0.20f), -90f, sweep, false, topLeft, arcSize,
            style = Stroke(w * 1.8f, cap = StrokeCap.Round))
        drawArc(
            Brush.sweepGradient(listOf(deepOf(color), color, lightOf(color), deepOf(color)), center),
            -90f, sweep, false, topLeft, arcSize,
            style = Stroke(w, cap = StrokeCap.Round),
        )
        glowDot(polar(center, r, -90f + sweep), w * 0.62f, lightOf(color))
    }
    drawCircle(
        Brush.radialGradient(listOf(color.copy(alpha = 0.16f), Color.Transparent), center, r * 0.95f),
        r * 0.95f, center,
    )
}

private fun DrawScope.drawDoubleRing(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    val r1 = m * 0.39f
    val r2 = m * 0.305f
    val w = m * 0.028f
    drawCircle(color.copy(alpha = 0.10f), r1, center, style = Stroke(w))
    drawCircle(color.copy(alpha = 0.10f), r2, center, style = Stroke(w * 0.8f))
    if (fraction > 0.001f) {
        val sweep = 360f * fraction
        val start1 = -90f + time * 26f
        val start2 = -90f - time * 38f
        glowArc(Offset(center.x - r1, center.y - r1), Size(r1 * 2, r1 * 2), start1, sweep, color, w)
        glowArc(Offset(center.x - r2, center.y - r2), Size(r2 * 2, r2 * 2), start2, sweep, lightOf(color), w * 0.8f, alpha = 0.9f)
        glowDot(polar(center, r1, start1 + sweep), w * 0.55f, lightOf(color))
        glowDot(polar(center, r2, start2 + sweep), w * 0.45f, color)
    }
    // спутники на орбитах
    for (i in 0 until 3) {
        val a = time * 46f + i * 120f
        glowDot(polar(center, r1, a), m * 0.010f, lightOf(color), alpha = 0.75f)
        glowDot(polar(center, r2, -a * 1.3f), m * 0.008f, color, alpha = 0.65f)
    }
}

private fun DrawScope.drawWave(time: Float, fraction: Float, color: Color) {
    val w = size.width
    val h = size.height
    val m = size.minDimension
    val level = h * (1f - fraction)
    // пузырьки внутри жидкости
    for (i in 0 until 26) {
        val bx = hash01(i * 3 + 1) * w
        val rise = frac(hash01(i * 7 + 2) + time * (0.03f + hash01(i) * 0.05f))
        val by = h - rise * max(h - level, 1f)
        if (by > level + m * 0.03f) {
            drawCircle(Color.White.copy(alpha = 0.10f + 0.14f * hash01(i * 5)), m * (0.006f + hash01(i * 11) * 0.014f), Offset(bx, by))
        }
    }
    fun layer(phase: Float, amp: Float, top: Color, bottom: Color) {
        val path = Path()
        var x = 0f
        while (x <= w) {
            val y = level + sin(x * 0.016f + phase) * amp + sin(x * 0.007f - phase * 0.7f) * amp * 0.6f
            if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
            x += 10f
        }
        path.lineTo(w, h)
        path.lineTo(0f, h)
        path.close()
        drawPath(path, Brush.verticalGradient(listOf(top, bottom), startY = level - amp * 2, endY = h))
    }
    layer(time * 1.7f + 2.1f, m * 0.020f, deepOf(color).copy(alpha = 0.45f), deepOf(color).copy(alpha = 0.75f))
    layer(time * 2.3f, m * 0.026f, color.copy(alpha = 0.55f), deepOf(color).copy(alpha = 0.92f))
    // светящаяся кромка волны
    val edge = Path()
    var x = 0f
    while (x <= w) {
        val y = level + sin(x * 0.016f + time * 2.3f) * m * 0.026f + sin(x * 0.007f - time * 2.3f * 0.7f) * m * 0.0156f
        if (x == 0f) edge.moveTo(x, y) else edge.lineTo(x, y)
        x += 10f
    }
    drawPath(edge, lightOf(color).copy(alpha = 0.35f), style = Stroke(m * 0.012f, cap = StrokeCap.Round))
    drawPath(edge, lightOf(color).copy(alpha = 0.9f), style = Stroke(m * 0.004f, cap = StrokeCap.Round))
}

private fun DrawScope.drawBubbles(time: Float, fraction: Float, color: Color) {
    val w = size.width
    val h = size.height
    val m = size.minDimension
    for (i in 0 until 44) {
        val speed = 0.035f + hash01(i * 3) * 0.075f
        val p = frac(hash01(i * 7 + 1) + time * speed)
        val x = hash01(i * 13 + 2) * w + sin(time * (0.8f + hash01(i)) + i * 1.7f) * m * 0.02f
        val y = h * (1f - p) + m * 0.05f
        val r = m * (0.012f + hash01(i * 17) * 0.038f)
        val fade = sin(p * PI.toFloat()).coerceIn(0f, 1f)
        val c = if (i % 4 == 0) lightOf(color) else color
        drawCircle(c.copy(alpha = 0.07f * fade), r, Offset(x, y))
        drawCircle(c.copy(alpha = 0.55f * fade), r, Offset(x, y), style = Stroke(max(1.2f, r * 0.09f)))
        drawCircle(Color.White.copy(alpha = 0.65f * fade), r * 0.22f, Offset(x - r * 0.35f, y - r * 0.35f))
    }
    drawCircle(
        Brush.radialGradient(listOf(color.copy(alpha = 0.20f), Color.Transparent), Offset(center.x, h), m * 0.7f),
        m * 0.7f, Offset(center.x, h),
    )
}

private fun DrawScope.drawParticles(time: Float, fraction: Float, color: Color) {
    val w = size.width
    val h = size.height
    val m = size.minDimension
    for (i in 0 until 80) {
        val speed = 0.05f + hash01(i * 3) * 0.11f
        val p = frac(hash01(i * 7 + 1) + time * speed)
        val x = hash01(i * 13 + 2) * w + sin(time * (1.1f + hash01(i)) + i * 2.3f) * m * 0.025f
        val y = h * (1f - p)
        val twinkle = 0.35f + 0.65f * abs(sin(time * (1.6f + hash01(i * 5)) + i * 1.3f))
        val fade = sin(p * PI.toFloat()).coerceIn(0f, 1f)
        val c = when (i % 5) {
            0 -> Color.White
            1, 2 -> lightOf(color)
            else -> color
        }
        val r = m * (0.004f + hash01(i * 19) * 0.009f)
        glowDot(Offset(x, y), r, c, alpha = fade * twinkle)
        if (i % 9 == 0) {
            val len = r * (3.2f + 1.6f * twinkle)
            val a = 0.55f * fade * twinkle
            drawLine(c.copy(alpha = a), Offset(x - len, y), Offset(x + len, y), strokeWidth = 1.6f, cap = StrokeCap.Round)
            drawLine(c.copy(alpha = a), Offset(x, y - len), Offset(x, y + len), strokeWidth = 1.6f, cap = StrokeCap.Round)
        }
    }
}

private fun DrawScope.drawStars(time: Float, fraction: Float, color: Color) {
    val w = size.width
    val h = size.height
    val m = size.minDimension
    // туманность
    for (i in 0 until 3) {
        val cx = w * (0.28f + 0.22f * i) + sin(time * 0.16f + i * 2.1f) * m * 0.06f
        val cy = h * (0.34f + 0.16f * i) + cos(time * 0.13f + i * 1.4f) * m * 0.05f
        val c = if (i == 1) color else deepOf(color)
        drawCircle(
            Brush.radialGradient(listOf(c.copy(alpha = 0.16f), Color.Transparent), Offset(cx, cy), m * 0.42f),
            m * 0.42f, Offset(cx, cy),
        )
    }
    for (i in 0 until 110) {
        val x = hash01(i * 3 + 1) * w
        val y = hash01(i * 7 + 2) * h
        val twinkle = 0.25f + 0.75f * abs(sin(time * (0.9f + hash01(i) * 1.8f) + i * 2.7f))
        val r = m * (0.0022f + hash01(i * 11) * 0.0042f)
        val c = if (i % 6 == 0) lightOf(color) else Color.White
        drawCircle(c.copy(alpha = 0.85f * twinkle), r, Offset(x, y))
        if (i % 17 == 0) {
            val len = r * 5f * twinkle
            drawLine(c.copy(alpha = 0.5f * twinkle), Offset(x - len, y), Offset(x + len, y), strokeWidth = 1.4f, cap = StrokeCap.Round)
            drawLine(c.copy(alpha = 0.5f * twinkle), Offset(x, y - len), Offset(x, y + len), strokeWidth = 1.4f, cap = StrokeCap.Round)
        }
    }
}

private fun DrawScope.drawMinimal(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    val pulse = 0.5f + 0.5f * sin(time * 1.7f)
    val r = m * (0.40f + 0.045f * pulse)
    drawCircle(
        Brush.radialGradient(
            listOf(color.copy(alpha = 0.30f + 0.10f * pulse), deepOf(color).copy(alpha = 0.10f), Color.Transparent),
            center, r,
        ),
        r, center,
    )
    val ringR = m * 0.365f
    drawCircle(color.copy(alpha = 0.16f), ringR, center, style = Stroke(m * 0.004f))
    glowArc(
        Offset(center.x - ringR, center.y - ringR), Size(ringR * 2, ringR * 2),
        -90f + time * 18f, 70f, lightOf(color), m * 0.006f, alpha = 0.8f,
    )
    if (fraction > 0.001f) {
        glowDot(polar(center, ringR, -90f + 360f * fraction), m * 0.011f, lightOf(color))
    }
}

private fun DrawScope.drawBolt(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    // расходящиеся кольца
    for (i in 0 until 3) {
        val p = frac(time * 0.30f + i / 3f)
        drawCircle(
            color.copy(alpha = (1f - p) * 0.32f), p * m * 0.50f, center,
            style = Stroke(m * 0.006f * (1f - p) + 1f),
        )
    }
    val pulse = 1f + 0.045f * sin(time * 3.1f)
    val scale = m * 0.98f * pulse
    drawPath(boltPath(center, scale * 1.30f), color.copy(alpha = 0.08f))
    drawPath(boltPath(center, scale * 1.16f), color.copy(alpha = 0.16f))
    drawPath(
        boltPath(center, scale),
        Brush.verticalGradient(
            listOf(lightOf(color), color, deepOf(color)),
            startY = center.y - scale * 0.5f, endY = center.y + scale * 0.5f,
        ),
    )
    drawPath(boltPath(center, scale), Color.White.copy(alpha = 0.35f), style = Stroke(m * 0.004f))
    // искры вокруг
    for (i in 0 until 14) {
        val a = i * (360f / 14) + time * 24f
        val dist = m * (0.34f + 0.05f * sin(time * 2.2f + i * 1.9f))
        val twinkle = 0.4f + 0.6f * abs(sin(time * 2.8f + i * 2.4f))
        glowDot(polar(center, dist, a), m * 0.007f, lightOf(color), alpha = twinkle)
    }
}

private fun DrawScope.drawNeonFrame(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    val margin = m * 0.075f
    val rect = Rect(margin, margin, size.width - margin, size.height - margin)
    val corner = CornerRadius(m * 0.09f)
    val path = Path().apply { addRoundRect(RoundRect(rect, corner)) }
    drawPath(path, color.copy(alpha = 0.13f), style = Stroke(m * 0.010f))
    val measure = PathMeasure()
    measure.setPath(path, false)
    val length = measure.length
    if (length > 0f && fraction > 0.001f) {
        val segment = Path()
        measure.getSegment(0f, length * fraction, segment, true)
        drawPath(segment, color.copy(alpha = 0.12f), style = Stroke(m * 0.034f, cap = StrokeCap.Round))
        drawPath(segment, color.copy(alpha = 0.28f), style = Stroke(m * 0.020f, cap = StrokeCap.Round))
        drawPath(segment, lightOf(color), style = Stroke(m * 0.009f, cap = StrokeCap.Round))
        glowDot(measure.getPosition(length * fraction), m * 0.014f, lightOf(color))
    }
    // бегущий блик по рамке
    if (length > 0f) {
        val head = frac(time * 0.07f) * length
        val shine = Path()
        measure.getSegment(head, min(head + length * 0.06f, length), shine, true)
        drawPath(shine, Color.White.copy(alpha = 0.55f), style = Stroke(m * 0.009f, cap = StrokeCap.Round))
    }
}

private fun DrawScope.drawBattery(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    val bw = m * 0.66f
    val bh = m * 0.34f
    val left = center.x - bw / 2
    val top = center.y - bh / 2
    val corner = CornerRadius(m * 0.055f)
    // свечение под корпусом
    drawRoundRect(color.copy(alpha = 0.10f), Offset(left, top), Size(bw, bh), corner)
    // наконечник
    val nubW = m * 0.028f
    val nubH = bh * 0.42f
    drawRoundRect(
        lightOf(color).copy(alpha = 0.75f),
        Offset(left + bw + m * 0.012f, center.y - nubH / 2), Size(nubW, nubH),
        CornerRadius(nubW / 2),
    )
    // заливка
    val inset = m * 0.022f
    val fillW = (bw - inset * 2) * fraction
    if (fillW > 1f) {
        drawRoundRect(
            Brush.horizontalGradient(listOf(deepOf(color), color, lightOf(color)), startX = left, endX = left + bw),
            Offset(left + inset, top + inset), Size(fillW, bh - inset * 2),
            CornerRadius(m * 0.038f),
        )
        // бегущий блик по заливке
        val shineW = m * 0.05f
        val shineX = left + inset + frac(time * 0.22f) * max(fillW - shineW, 0f)
        drawRoundRect(
            Color.White.copy(alpha = 0.16f),
            Offset(shineX, top + inset), Size(shineW, bh - inset * 2),
            CornerRadius(m * 0.038f),
        )
    }
    drawRoundRect(
        lightOf(color).copy(alpha = 0.85f), Offset(left, top), Size(bw, bh), corner,
        style = Stroke(m * 0.011f),
    )
    // деления уровня
    for (i in 1 until 4) {
        val x = left + bw * i / 4f
        drawLine(
            Color.White.copy(alpha = 0.20f), Offset(x, top + bh * 0.16f), Offset(x, top + bh * 0.84f),
            strokeWidth = m * 0.004f, cap = StrokeCap.Round,
        )
    }
}

private fun DrawScope.drawDots(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    val ringR = m * 0.37f
    val count = 24
    val lit = (fraction * count).roundToInt()
    drawCircle(color.copy(alpha = 0.07f), ringR, center, style = Stroke(m * 0.003f))
    for (i in 0 until count) {
        val a = -90f + i * (360f / count) + time * 10f
        val at = polar(center, ringR, a)
        if (i < lit) {
            val wave = 0.75f + 0.25f * sin(time * 3f - i * 0.55f)
            val c = lerp(deepOf(color), lightOf(color), i / count.toFloat())
            glowDot(at, m * 0.016f * wave, c)
        } else {
            drawCircle(color.copy(alpha = 0.16f), m * 0.010f, at)
        }
    }
    drawCircle(
        Brush.radialGradient(listOf(color.copy(alpha = 0.14f), Color.Transparent), center, ringR * 0.9f),
        ringR * 0.9f, center,
    )
}

private fun DrawScope.drawBars(time: Float, fraction: Float, color: Color) {
    val w = size.width
    val h = size.height
    val m = size.minDimension
    val count = 18
    val areaW = w * 0.80f
    val step = areaW / count
    val barW = step * 0.52f
    val startX = center.x - areaW / 2
    for (i in 0 until count) {
        val envelope = 0.35f + 0.65f * sin(PI.toFloat() * (i + 0.5f) / count)
        val bounce = 0.55f + 0.45f * sin(time * 3.4f + i * 0.62f)
        val barH = h * 0.46f * envelope * bounce * (0.35f + 0.65f * fraction)
        val x = startX + i * step + (step - barW) / 2
        val top = center.y - barH / 2
        drawRoundRect(
            color.copy(alpha = 0.14f), Offset(x - barW * 0.35f, top - barW * 0.35f),
            Size(barW * 1.7f, barH + barW * 0.7f), CornerRadius(barW * 0.85f),
        )
        drawRoundRect(
            Brush.verticalGradient(listOf(lightOf(color), color, deepOf(color)), startY = top, endY = top + barH),
            Offset(x, top), Size(barW, barH), CornerRadius(barW / 2),
        )
    }
}

private fun DrawScope.drawPulseLine(time: Float, fraction: Float, color: Color) {
    val w = size.width
    val m = size.minDimension
    // фоновая сетка из точек
    val gridStep = m * 0.09f
    var gx = gridStep / 2
    while (gx < w) {
        var gy = gridStep / 2
        while (gy < size.height) {
            drawCircle(color.copy(alpha = 0.07f), 1.6f, Offset(gx, gy))
            gy += gridStep
        }
        gx += gridStep
    }
    drawLine(color.copy(alpha = 0.14f), Offset(0f, center.y), Offset(w, center.y), strokeWidth = 1.6f)
    fun bump(p: Float, c: Float, width: Float, amp: Float): Float {
        val d = (p - c) / width
        return amp * exp(-d * d)
    }
    fun ecg(p: Float): Float =
        bump(p, 0.14f, 0.030f, 0.16f) - bump(p, 0.235f, 0.012f, 0.22f) +
            bump(p, 0.27f, 0.014f, 1.0f) - bump(p, 0.305f, 0.016f, 0.34f) +
            bump(p, 0.47f, 0.045f, 0.30f)
    val amp = m * 0.20f * (0.45f + 0.55f * fraction)
    val path = Path()
    var x = 0f
    while (x <= w) {
        val p = frac(x / w * 2.2f - time * 0.55f)
        val y = center.y - ecg(p) * amp
        if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
        x += 6f
    }
    drawPath(path, color.copy(alpha = 0.14f), style = Stroke(m * 0.020f, cap = StrokeCap.Round))
    drawPath(path, color.copy(alpha = 0.35f), style = Stroke(m * 0.011f, cap = StrokeCap.Round))
    drawPath(path, lightOf(color), style = Stroke(m * 0.005f, cap = StrokeCap.Round))
}

private fun DrawScope.drawRipple(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    for (i in 0 until 5) {
        val p = frac(time * 0.20f + i / 5f)
        val r = m * (0.10f + p * 0.46f)
        val c = lerp(lightOf(color), deepOf(color), p)
        drawCircle(c.copy(alpha = (1f - p) * 0.42f), r, center, style = Stroke(m * 0.007f * (1f - p) + 1f))
        drawCircle(c.copy(alpha = (1f - p) * 0.10f), r, center, style = Stroke(m * 0.020f * (1f - p) + 1f))
    }
    val pulse = 0.5f + 0.5f * sin(time * 2.6f)
    drawCircle(
        Brush.radialGradient(listOf(color.copy(alpha = 0.34f + 0.12f * pulse), Color.Transparent), center, m * 0.20f),
        m * 0.20f, center,
    )
    drawCircle(lightOf(color).copy(alpha = 0.8f), m * 0.105f, center, style = Stroke(m * 0.005f))
    if (fraction > 0.001f) {
        glowArc(
            Offset(center.x - m * 0.105f, center.y - m * 0.105f), Size(m * 0.21f, m * 0.21f),
            -90f, 360f * fraction, lightOf(color), m * 0.009f,
        )
    }
}

private fun DrawScope.drawFireflies(time: Float, fraction: Float, color: Color) {
    val w = size.width
    val h = size.height
    val m = size.minDimension
    for (i in 0 until 38) {
        val bx = hash01(i * 3 + 1) * w
        val by = hash01(i * 7 + 2) * h
        val wander = m * (0.03f + hash01(i * 11) * 0.07f)
        val x = bx + sin(time * (0.24f + hash01(i) * 0.3f) + i * 1.9f) * wander
        val y = by + cos(time * (0.19f + hash01(i * 5) * 0.26f) + i * 2.6f) * wander
        val twinkle = 0.30f + 0.70f * abs(sin(time * (0.8f + hash01(i * 13)) + i * 3.1f))
        val c = when (i % 4) {
            0 -> Color(0xFFFFE29A)
            1 -> lightOf(color)
            else -> color
        }
        glowDot(Offset(x, y), m * (0.006f + hash01(i * 17) * 0.009f), c, alpha = twinkle)
    }
}

private fun DrawScope.drawRain(time: Float, fraction: Float, color: Color) {
    val w = size.width
    val h = size.height
    val m = size.minDimension
    for (i in 0 until 64) {
        val x = hash01(i * 3 + 1) * w
        val speed = h * (0.28f + hash01(i * 7) * 0.45f)
        val y = frac(hash01(i * 11 + 2) + time * speed / (h + m * 0.3f)) * (h + m * 0.3f) - m * 0.15f
        val len = m * (0.05f + hash01(i * 13) * 0.10f)
        val slant = len * 0.16f
        val c = if (i % 5 == 0) lightOf(color) else color
        drawLine(
            Brush.linearGradient(
                listOf(Color.Transparent, c.copy(alpha = 0.75f)),
                start = Offset(x + slant, y - len), end = Offset(x, y),
            ),
            Offset(x + slant, y - len), Offset(x, y),
            strokeWidth = m * 0.0042f, cap = StrokeCap.Round,
        )
        drawCircle(lightOf(color).copy(alpha = 0.8f), m * 0.004f, Offset(x, y))
    }
    drawCircle(
        Brush.radialGradient(listOf(color.copy(alpha = 0.16f), Color.Transparent), Offset(center.x, h), m * 0.75f),
        m * 0.75f, Offset(center.x, h),
    )
}

private fun DrawScope.drawAurora(time: Float, fraction: Float, color: Color) {
    val w = size.width
    val h = size.height
    val m = size.minDimension
    for (i in 0 until 46) {
        val x = hash01(i * 3 + 1) * w
        val y = hash01(i * 7 + 2) * h * 0.8f
        val twinkle = 0.3f + 0.7f * abs(sin(time * 1.2f + i * 2.2f))
        drawCircle(Color.White.copy(alpha = 0.55f * twinkle), m * 0.0026f, Offset(x, y))
    }
    val bands = listOf(
        Triple(0.20f, deepOf(color), 0.30f),
        Triple(0.30f, color, 0.34f),
        Triple(0.42f, lightOf(color), 0.26f),
    )
    bands.forEachIndexed { index, (baseY, bandColor, alpha) ->
        val path = Path()
        var x = 0f
        while (x <= w) {
            val y = h * baseY +
                sin(x * 0.006f + time * (0.5f + index * 0.17f) + index * 1.8f) * m * 0.075f +
                sin(x * 0.013f - time * 0.34f + index) * m * 0.035f
            if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
            x += 12f
        }
        var xr = w
        while (xr >= 0f) {
            val y = h * (baseY + 0.30f) +
                sin(xr * 0.006f + time * (0.5f + index * 0.17f) + index * 1.8f) * m * 0.075f +
                sin(xr * 0.013f - time * 0.34f + index) * m * 0.035f
            path.lineTo(xr, y)
            xr -= 12f
        }
        path.close()
        drawPath(
            path,
            Brush.verticalGradient(
                listOf(bandColor.copy(alpha = alpha), bandColor.copy(alpha = 0f)),
                startY = h * baseY - m * 0.1f, endY = h * (baseY + 0.34f),
            ),
        )
    }
}

private fun DrawScope.drawHex(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    val r = m * 0.058f
    val dx = r * 1.74f
    val dy = r * 1.52f
    val cells = mutableListOf<Offset>()
    var row = 0
    var y = r
    while (y < size.height + r) {
        var x = r + if (row % 2 == 0) 0f else dx / 2
        while (x < size.width + r) {
            cells.add(Offset(x, y))
            x += dx
        }
        y += dy
        row++
    }
    val sorted = cells.sortedBy { (it.x - center.x) * (it.x - center.x) + (it.y - center.y) * (it.y - center.y) }
    val lit = (fraction * sorted.size).roundToInt()
    sorted.forEachIndexed { index, cell ->
        val path = Path()
        for (k in 0 until 6) {
            val p = polar(cell, r * 0.88f, k * 60f - 30f)
            if (k == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
        }
        path.close()
        if (index < lit) {
            val dist = sqrt((cell.x - center.x) * (cell.x - center.x) + (cell.y - center.y) * (cell.y - center.y))
            val pulse = 0.72f + 0.28f * sin(time * 2.4f - dist / m * 5.2f)
            val c = lerp(color, lightOf(color), (dist / (m * 0.75f)).coerceIn(0f, 1f))
            drawPath(path, c.copy(alpha = 0.62f * pulse))
            drawPath(path, lightOf(color).copy(alpha = 0.85f * pulse), style = Stroke(max(1.2f, r * 0.07f)))
        } else {
            drawPath(path, color.copy(alpha = 0.13f), style = Stroke(max(1f, r * 0.05f)))
        }
    }
}

private fun DrawScope.drawSpiral(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    val count = 96
    val lit = (fraction * count).roundToInt()
    for (i in 0 until count) {
        val t = i / count.toFloat()
        val angle = i * 19f + time * 42f
        val radius = t * m * 0.45f
        val at = polar(center, radius, angle)
        val c = lerp(deepOf(color), lightOf(color), t)
        val dotR = m * (0.004f + t * 0.011f)
        if (i < lit) {
            val wave = 0.78f + 0.22f * sin(time * 3.2f - i * 0.30f)
            glowDot(at, dotR * wave, c)
        } else {
            drawCircle(c.copy(alpha = 0.16f), dotR * 0.8f, at)
        }
    }
    drawCircle(
        Brush.radialGradient(listOf(color.copy(alpha = 0.22f), Color.Transparent), center, m * 0.20f),
        m * 0.20f, center,
    )
}

private fun DrawScope.drawComet(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    val orbitR = m * 0.37f
    for (i in 0 until 34) {
        val x = hash01(i * 3 + 1) * size.width
        val y = hash01(i * 7 + 2) * size.height
        val twinkle = 0.3f + 0.7f * abs(sin(time * 1.4f + i * 2.9f))
        drawCircle(Color.White.copy(alpha = 0.5f * twinkle), m * 0.0026f, Offset(x, y))
    }
    drawCircle(color.copy(alpha = 0.13f), orbitR, center, style = Stroke(m * 0.0035f))
    if (fraction > 0.001f) {
        val innerR = m * 0.28f
        drawCircle(color.copy(alpha = 0.10f), innerR, center, style = Stroke(m * 0.016f))
        glowArc(
            Offset(center.x - innerR, center.y - innerR), Size(innerR * 2, innerR * 2),
            -90f, 360f * fraction, color, m * 0.016f, alpha = 0.9f,
        )
    }
    val headAngle = time * 64f
    for (k in 30 downTo 1) {
        val p = k / 30f
        val at = polar(center, orbitR, headAngle - k * 3.4f)
        drawCircle(
            lerp(lightOf(color), deepOf(color), p).copy(alpha = (1f - p) * 0.55f),
            m * 0.016f * (1f - p * 0.75f), at,
        )
    }
    glowDot(polar(center, orbitR, headAngle), m * 0.020f, lightOf(color))
}
