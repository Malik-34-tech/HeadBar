package com.akira.island.island

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.unit.dp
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
    // Быстрая зарядка — анимация быстрее и подпись с ваттами; мощность может быть недоступна
    val watts = battery.powerWatts?.takeIf { it > 0.3f }
    val speedFactor = when {
        watts == null -> 1f
        watts > 18f -> 1.6f
        watts < 10f -> 0.7f
        else -> 1f
    }
    val chargeLabel = when {
        watts != null && watts > 18f -> tr("Быстрая зарядка", "Fast charging")
        watts != null && watts < 10f -> tr("Медленная зарядка", "Slow charging")
        else -> tr("Зарядка", "Charging")
    } + if (watts != null) " · " + watts.roundToInt() + tr(" Вт", " W") else ""
    val fast = watts != null && watts > 18f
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
        ChargingAnimCanvas(s.chargingAnimStyle, color, fraction, Modifier.fillMaxSize(), speedFactor)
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (fast) {
                    Canvas(Modifier.size(17.dp)) {
                        val scale = size.minDimension * 1.7f
                        drawPath(boltPath(center, scale * 1.35f), Color(0xFFFFD60A).copy(alpha = 0.25f))
                        drawPath(
                            boltPath(center, scale),
                            Brush.verticalGradient(listOf(Color(0xFFFFF3B0), Color(0xFFFFD60A))),
                        )
                    }
                    Spacer(Modifier.size(5.dp))
                }
                Text(
                    chargeLabel,
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Medium,
                    style = TextStyle(shadow = Shadow(Color.Black.copy(alpha = 0.45f), Offset(0f, 2f), 10f)),
                )
            }
        }
    }
}

/** Один стиль анимации; тот же рисунок показывается миниатюрой в настройках. */
@Composable
fun ChargingAnimCanvas(
    style: ChargingAnimStyle, color: Color, fraction: Float,
    modifier: Modifier = Modifier, speedFactor: Float = 1f,
) {
    // Время накапливается с множителем скорости: быстрая зарядка — анимация живее,
    // медленная — спокойнее; смена множителя не даёт скачка. Миниатюры — обычная скорость.
    val speed by rememberUpdatedState(speedFactor)
    var time by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var last = -1L
        while (true) {
            withFrameNanos { frame ->
                if (last >= 0L) time += (frame - last) / 1_000_000_000f * speed
                last = frame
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
            ChargingAnimStyle.CAT -> drawCat(time, f, color)
            ChargingAnimStyle.ROCKET -> drawRocket(time, f, color)
            ChargingAnimStyle.PLANET -> drawPlanet(time, f, color)
            ChargingAnimStyle.GHOST -> drawGhost(time, f, color)
            ChargingAnimStyle.SLIME -> drawSlime(time, f, color)
            ChargingAnimStyle.SAKURA -> drawSakura(time, f, color)
            ChargingAnimStyle.RAINBOW -> drawRainbow(time, f, color)
            ChargingAnimStyle.HEARTS -> drawHearts(time, f, color)
            ChargingAnimStyle.MOON -> drawMoon(time, f, color)
            ChargingAnimStyle.STORM -> drawStorm(time, f, color)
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

// ---------- мультяшные стили: общие фигурки ----------

private fun heartPath(cx: Float, cy: Float, s: Float): Path = Path().apply {
    moveTo(cx, cy + s * 0.85f)
    cubicTo(cx - s * 1.30f, cy + s * 0.05f, cx - s * 0.75f, cy - s * 0.95f, cx, cy - s * 0.30f)
    cubicTo(cx + s * 0.75f, cy - s * 0.95f, cx + s * 1.30f, cy + s * 0.05f, cx, cy + s * 0.85f)
    close()
}

private fun starPath(cx: Float, cy: Float, r: Float): Path = Path().apply {
    for (k in 0 until 10) {
        val p = polar(Offset(cx, cy), if (k % 2 == 0) r else r * 0.48f, -90f + k * 36f)
        if (k == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
    }
    close()
}

/** Четырёхлучевая искорка, как в аниме. */
private fun sparklePath(cx: Float, cy: Float, r: Float): Path = Path().apply {
    moveTo(cx, cy - r)
    quadraticBezierTo(cx, cy, cx + r, cy)
    quadraticBezierTo(cx, cy, cx, cy + r)
    quadraticBezierTo(cx, cy, cx - r, cy)
    quadraticBezierTo(cx, cy, cx, cy - r)
    close()
}

/** Мультяшное облако из кругов с плоским низом. */
private fun DrawScope.cloudPuff(cx: Float, cy: Float, r: Float, brush: Brush) {
    drawCircle(brush, r * 0.62f, Offset(cx - r * 0.78f, cy + r * 0.18f))
    drawCircle(brush, r * 0.78f, Offset(cx - r * 0.30f, cy - r * 0.22f))
    drawCircle(brush, r * 0.88f, Offset(cx + r * 0.28f, cy - r * 0.30f))
    drawCircle(brush, r * 0.60f, Offset(cx + r * 0.82f, cy + r * 0.16f))
    drawRoundRect(brush, Offset(cx - r * 1.28f, cy - r * 0.05f), Size(r * 2.56f, r * 0.72f), CornerRadius(r * 0.36f))
}

private fun DrawScope.twinkles(time: Float, count: Int, seed: Int, m: Float, alpha: Float = 0.7f) {
    for (i in 0 until count) {
        val x = hash01(seed + i * 3 + 1) * size.width
        val y = hash01(seed + i * 7 + 2) * size.height
        val tw = 0.3f + 0.7f * abs(sin(time * (1.1f + hash01(seed + i)) + i * 2.4f))
        drawCircle(Color.White.copy(alpha = alpha * tw), m * (0.0026f + hash01(seed + i * 11) * 0.0035f), Offset(x, y))
        if (i % 6 == 0) {
            drawPath(
                sparklePath(x, y, m * 0.016f * tw),
                Color.White.copy(alpha = 0.55f * alpha * tw),
            )
        }
    }
}

// ---------- мультяшные стили ----------

private fun DrawScope.drawCat(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    val bob = sin(time * 1.9f) * m * 0.016f
    val cx = center.x
    val cy = center.y + bob
    val r = m * 0.30f
    val cream = Color(0xFFFFF3E2)
    val creamDeep = Color(0xFFFFDFC0)
    val pink = Color(0xFFFF9EBB)
    val ink = Color(0xFF4A3428)
    // сердечки вокруг
    for (i in 0 until 7) {
        val p = frac(hash01(i * 7 + 3) + time * 0.10f)
        val hx = cx + (hash01(i * 13 + 1) - 0.5f) * m * 0.95f + sin(time * 1.6f + i * 2.1f) * m * 0.02f
        val hy = cy + m * 0.34f - p * m * 0.78f
        val fade = sin(p * PI.toFloat()).coerceIn(0f, 1f)
        val hs = m * (0.020f + hash01(i * 17) * 0.020f) * (0.7f + 0.5f * fraction)
        drawPath(heartPath(hx, hy, hs * 1.5f), pink.copy(alpha = 0.14f * fade))
        drawPath(heartPath(hx, hy, hs), lerp(pink, color, 0.35f).copy(alpha = 0.9f * fade))
    }
    // ушки
    for (side in listOf(-1f, 1f)) {
        val ear = Path().apply {
            moveTo(cx + side * r * 0.86f, cy - r * 0.52f)
            lineTo(cx + side * r * 0.94f, cy - r * 1.28f)
            lineTo(cx + side * r * 0.28f, cy - r * 0.92f)
            close()
        }
        drawPath(ear, Brush.linearGradient(listOf(cream, creamDeep), Offset(cx, cy - r * 1.3f), Offset(cx, cy)))
        val inner = Path().apply {
            moveTo(cx + side * r * 0.76f, cy - r * 0.66f)
            lineTo(cx + side * r * 0.84f, cy - r * 1.08f)
            lineTo(cx + side * r * 0.44f, cy - r * 0.88f)
            close()
        }
        drawPath(inner, pink.copy(alpha = 0.85f))
    }
    // голова
    drawCircle(creamDeep.copy(alpha = 0.35f), r * 1.10f, Offset(cx, cy))
    drawCircle(
        Brush.radialGradient(listOf(Color.White, cream, creamDeep), Offset(cx - r * 0.3f, cy - r * 0.35f), r * 1.35f),
        r, Offset(cx, cy),
    )
    // бантик цвета акцента на правом ушке
    val bowX = cx + r * 0.72f
    val bowY = cy - r * 0.98f
    val bowS = r * 0.30f
    for (side in listOf(-1f, 1f)) {
        val wing = Path().apply {
            moveTo(bowX, bowY)
            lineTo(bowX + side * bowS, bowY - bowS * 0.62f)
            lineTo(bowX + side * bowS, bowY + bowS * 0.62f)
            close()
        }
        drawPath(wing, Brush.linearGradient(listOf(lightOf(color), color), Offset(bowX, bowY - bowS), Offset(bowX, bowY + bowS)))
    }
    drawCircle(lightOf(color), bowS * 0.34f, Offset(bowX, bowY))
    // румянец
    for (side in listOf(-1f, 1f)) {
        drawOval(
            pink.copy(alpha = 0.55f),
            Offset(cx + side * r * 0.62f - r * 0.20f, cy + r * 0.16f),
            Size(r * 0.40f, r * 0.24f),
        )
    }
    // закрытые счастливые глаза — дуги
    val eyeW = max(2.2f, m * 0.009f)
    for (side in listOf(-1f, 1f)) {
        val ex = cx + side * r * 0.38f
        drawArc(
            ink, 195f, 150f, false,
            Offset(ex - r * 0.17f, cy - r * 0.22f), Size(r * 0.34f, r * 0.30f),
            style = Stroke(eyeW, cap = StrokeCap.Round),
        )
    }
    // носик и ротик «ω»
    val nose = Path().apply {
        moveTo(cx - r * 0.07f, cy + r * 0.10f)
        lineTo(cx + r * 0.07f, cy + r * 0.10f)
        lineTo(cx, cy + r * 0.20f)
        close()
    }
    drawPath(nose, pink)
    for (side in listOf(-1f, 1f)) {
        drawArc(
            ink, if (side < 0) 15f else 15f, 150f, false,
            Offset(cx + side * r * 0.13f - r * 0.13f, cy + r * 0.12f), Size(r * 0.26f, r * 0.22f),
            style = Stroke(eyeW * 0.85f, cap = StrokeCap.Round),
        )
    }
    // усы
    for (side in listOf(-1f, 1f)) {
        for (k in 0 until 3) {
            val y0 = cy + r * (0.06f + k * 0.13f)
            val lift = (k - 1) * r * 0.10f
            drawLine(
                ink.copy(alpha = 0.45f),
                Offset(cx + side * r * 0.72f, y0),
                Offset(cx + side * r * 1.22f, y0 + lift),
                strokeWidth = max(1.4f, m * 0.0045f), cap = StrokeCap.Round,
            )
        }
    }
}

private fun DrawScope.drawRocket(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    // звёзды пролетают вниз
    for (i in 0 until 42) {
        val p = frac(hash01(i * 7 + 1) + time * (0.16f + hash01(i * 3) * 0.22f))
        val x = hash01(i * 13 + 2) * size.width
        val y = p * size.height
        val tw = 0.35f + 0.65f * abs(sin(time * 2.2f + i * 1.8f))
        drawLine(
            Color.White.copy(alpha = 0.45f * tw),
            Offset(x, y - m * 0.035f), Offset(x, y),
            strokeWidth = max(1.3f, m * 0.0035f), cap = StrokeCap.Round,
        )
        drawCircle(Color.White.copy(alpha = 0.8f * tw), m * 0.0032f, Offset(x, y))
    }
    val bob = sin(time * 2.1f) * m * 0.020f
    val cx = center.x + sin(time * 1.3f) * m * 0.012f
    val top = center.y - m * 0.34f + bob
    val bodyH = m * 0.52f
    val bw = m * 0.155f
    val bottom = top + bodyH
    // дымок снизу
    for (i in 0 until 6) {
        val p = frac(time * 0.55f + i / 6f)
        val px = cx + sin(i * 2.4f + time) * m * 0.05f * p
        val py = bottom + m * 0.16f + p * m * 0.20f
        drawCircle(
            Color.White.copy(alpha = (1f - p) * 0.20f),
            m * (0.035f + p * 0.075f), Offset(px, py),
        )
    }
    // пламя: мерцающий язычок, больше при высоком заряде
    val flick = 0.85f + 0.30f * sin(time * 17f) * sin(time * 7.3f)
    val flameH = m * (0.20f + 0.16f * fraction) * flick
    val flameW = bw * 0.62f
    fun flame(scale: Float, c: Color) {
        val path = Path().apply {
            moveTo(cx - flameW * scale, bottom - m * 0.01f)
            cubicTo(cx - flameW * scale, bottom + flameH * scale * 0.45f, cx - flameW * 0.25f * scale, bottom + flameH * scale * 0.8f, cx, bottom + flameH * scale)
            cubicTo(cx + flameW * 0.25f * scale, bottom + flameH * scale * 0.8f, cx + flameW * scale, bottom + flameH * scale * 0.45f, cx + flameW * scale, bottom - m * 0.01f)
            close()
        }
        drawPath(path, c)
    }
    flame(1.45f, Color(0xFFFF7A1A).copy(alpha = 0.20f))
    flame(1.0f, Color(0xFFFF9500).copy(alpha = 0.92f))
    flame(0.62f, Color(0xFFFFD60A).copy(alpha = 0.95f))
    flame(0.32f, Color(0xFFFFF6D8))
    // крылья-плавники
    for (side in listOf(-1f, 1f)) {
        val fin = Path().apply {
            moveTo(cx + side * bw * 0.82f, bottom - bodyH * 0.30f)
            cubicTo(
                cx + side * bw * 1.85f, bottom - bodyH * 0.16f,
                cx + side * bw * 1.95f, bottom + m * 0.02f,
                cx + side * bw * 1.55f, bottom + m * 0.045f,
            )
            lineTo(cx + side * bw * 0.80f, bottom)
            close()
        }
        drawPath(fin, Brush.linearGradient(listOf(lightOf(color), deepOf(color)), Offset(cx, bottom - bodyH * 0.3f), Offset(cx, bottom)))
    }
    // корпус
    val body = Path().apply {
        moveTo(cx, top)
        cubicTo(cx + bw * 1.05f, top + bodyH * 0.22f, cx + bw, bottom - bodyH * 0.28f, cx + bw * 0.84f, bottom)
        lineTo(cx - bw * 0.84f, bottom)
        cubicTo(cx - bw, bottom - bodyH * 0.28f, cx - bw * 1.05f, top + bodyH * 0.22f, cx, top)
        close()
    }
    drawPath(
        body,
        Brush.linearGradient(
            listOf(Color.White, Color(0xFFE8EEF7), Color(0xFFB9C6DA)),
            Offset(cx - bw, top), Offset(cx + bw, top),
        ),
    )
    // носовой обтекатель цвета акцента
    val nose = Path().apply {
        moveTo(cx, top)
        cubicTo(cx + bw * 0.78f, top + bodyH * 0.13f, cx + bw * 0.97f, top + bodyH * 0.24f, cx + bw * 0.99f, top + bodyH * 0.30f)
        quadraticBezierTo(cx, top + bodyH * 0.40f, cx - bw * 0.99f, top + bodyH * 0.30f)
        cubicTo(cx - bw * 0.97f, top + bodyH * 0.24f, cx - bw * 0.78f, top + bodyH * 0.13f, cx, top)
        close()
    }
    drawPath(nose, Brush.linearGradient(listOf(lightOf(color), color, deepOf(color)), Offset(cx - bw, top), Offset(cx + bw, top)))
    // иллюминатор
    val winY = top + bodyH * 0.52f
    drawCircle(deepOf(color), bw * 0.52f, Offset(cx, winY))
    drawCircle(
        Brush.radialGradient(listOf(Color(0xFFBFE9FF), Color(0xFF3E7CB1)), Offset(cx - bw * 0.18f, winY - bw * 0.18f), bw * 0.85f),
        bw * 0.42f, Offset(cx, winY),
    )
    drawCircle(Color.White.copy(alpha = 0.85f), bw * 0.13f, Offset(cx - bw * 0.16f, winY - bw * 0.17f))
    // полоска и заклёпки
    drawRoundRect(color.copy(alpha = 0.85f), Offset(cx - bw * 0.86f, bottom - bodyH * 0.14f), Size(bw * 1.72f, m * 0.020f), CornerRadius(m * 0.010f))
    for (i in 0 until 3) {
        drawCircle(Color(0xFF8FA3BC), m * 0.006f, Offset(cx + (i - 1) * bw * 0.45f, bottom - bodyH * 0.22f))
    }
}

private fun DrawScope.drawPlanet(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    twinkles(time, 46, 500, m)
    val bob = sin(time * 1.1f) * m * 0.012f
    val cx = center.x
    val cy = center.y + bob
    val r = m * 0.27f
    val ringRx = r * 1.85f
    val ringRy = r * 0.52f
    val ringTopLeft = Offset(cx - ringRx, cy - ringRy)
    val ringSize = Size(ringRx * 2, ringRy * 2)
    val ringW = m * 0.045f
    val glow = 0.55f + 0.45f * fraction
    // задняя половина кольца
    drawArc(Color(0xFFFFD9A0).copy(alpha = 0.16f * glow), 180f, 180f, false, ringTopLeft, ringSize, style = Stroke(ringW * 2.2f, cap = StrokeCap.Round))
    drawArc(
        Brush.horizontalGradient(listOf(Color(0xFFF7C873), Color(0xFFFFE9C4), Color(0xFFF7C873)), startX = cx - ringRx, endX = cx + ringRx),
        180f, 180f, false, ringTopLeft, ringSize, style = Stroke(ringW, cap = StrokeCap.Round),
    )
    // луна позади планеты
    val moonAngle = time * 0.55f
    val moonX = cx + cos(moonAngle) * r * 2.05f
    val moonY = cy + sin(moonAngle) * r * 0.62f
    val moonBehind = sin(moonAngle) < 0f
    fun moon() {
        drawCircle(Color(0xFFE9EDF5).copy(alpha = 0.25f), m * 0.052f, Offset(moonX, moonY))
        drawCircle(
            Brush.radialGradient(listOf(Color.White, Color(0xFFC9D2E0)), Offset(moonX - m * 0.015f, moonY - m * 0.015f), m * 0.07f),
            m * 0.040f, Offset(moonX, moonY),
        )
        drawCircle(Color(0xFFAEB9CC).copy(alpha = 0.7f), m * 0.010f, Offset(moonX + m * 0.014f, moonY + m * 0.008f))
        drawCircle(Color(0xFFAEB9CC).copy(alpha = 0.55f), m * 0.007f, Offset(moonX - m * 0.016f, moonY + m * 0.016f))
    }
    if (moonBehind) moon()
    // планета
    drawCircle(color.copy(alpha = 0.20f * glow), r * 1.22f, Offset(cx, cy))
    drawCircle(
        Brush.radialGradient(
            listOf(lightOf(color), color, deepOf(color)),
            Offset(cx - r * 0.38f, cy - r * 0.40f), r * 1.55f,
        ),
        r, Offset(cx, cy),
    )
    // полосы-облака
    for (i in 0 until 3) {
        val yy = cy + r * (-0.42f + i * 0.40f) + sin(time * 0.7f + i * 2.0f) * r * 0.03f
        val half = sqrt(max(r * r - (yy - cy) * (yy - cy), 0f)) * 0.92f
        drawLine(
            Color.White.copy(alpha = 0.20f),
            Offset(cx - half, yy), Offset(cx + half, yy),
            strokeWidth = r * 0.16f, cap = StrokeCap.Round,
        )
    }
    drawCircle(Color.White.copy(alpha = 0.16f), r * 0.16f, Offset(cx + r * 0.34f, cy - r * 0.30f))
    drawCircle(deepOf(color).copy(alpha = 0.35f), r * 0.11f, Offset(cx - r * 0.42f, cy + r * 0.38f))
    // передняя половина кольца
    drawArc(Color(0xFFFFD9A0).copy(alpha = 0.22f * glow), 0f, 180f, false, ringTopLeft, ringSize, style = Stroke(ringW * 2.4f, cap = StrokeCap.Round))
    drawArc(
        Brush.horizontalGradient(listOf(Color(0xFFF7C873), Color(0xFFFFF3D6), Color(0xFFF7C873)), startX = cx - ringRx, endX = cx + ringRx),
        0f, 180f, false, ringTopLeft, ringSize, style = Stroke(ringW, cap = StrokeCap.Round),
    )
    drawArc(Color.White.copy(alpha = 0.55f * glow), 0f, 180f, false, ringTopLeft, ringSize, style = Stroke(ringW * 0.28f, cap = StrokeCap.Round))
    if (!moonBehind) moon()
}

private fun DrawScope.drawGhost(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    twinkles(time, 30, 900, m, alpha = 0.55f)
    val floatY = sin(time * 1.6f) * m * 0.030f
    val cx = center.x
    val cy = center.y + floatY
    val w = m * 0.30f
    val top = cy - m * 0.32f
    val bottom = cy + m * 0.26f
    // искорки вокруг
    for (i in 0 until 6) {
        val a = time * 0.7f + i * (PI.toFloat() / 3f)
        val sx = cx + cos(a) * m * 0.42f
        val sy = cy + sin(a * 1.3f) * m * 0.34f
        val tw = 0.4f + 0.6f * abs(sin(time * 2.4f + i * 1.7f))
        drawPath(sparklePath(sx, sy, m * 0.030f * tw), lerp(Color(0xFFFFE29A), color, 0.4f).copy(alpha = 0.85f * tw))
    }
    // ручки
    val wave = sin(time * 3.2f) * m * 0.014f
    for (side in listOf(-1f, 1f)) {
        drawOval(
            Brush.linearGradient(listOf(Color.White, Color(0xFFDCE6F7)), Offset(cx, top), Offset(cx, bottom)),
            Offset(cx + side * w * 1.02f - w * 0.30f, cy - m * 0.02f + if (side < 0) wave else -wave),
            Size(w * 0.60f, m * 0.11f),
        )
    }
    // тело с волнистым низом
    val body = Path().apply {
        moveTo(cx - w, bottom)
        lineTo(cx - w, cy - m * 0.05f)
        cubicTo(cx - w, top + m * 0.02f, cx - w * 0.55f, top - m * 0.06f, cx, top - m * 0.06f)
        cubicTo(cx + w * 0.55f, top - m * 0.06f, cx + w, top + m * 0.02f, cx + w, cy - m * 0.05f)
        lineTo(cx + w, bottom)
        val bumps = 4
        val step = (w * 2) / bumps
        for (i in 0 until bumps) {
            val x0 = cx + w - step * i
            val dip = m * 0.055f * (0.8f + 0.35f * sin(time * 4.2f + i * 1.6f))
            quadraticBezierTo(x0 - step * 0.5f, bottom + dip, x0 - step, bottom)
        }
        close()
    }
    drawPath(body, Color(0xFFBFD4FF).copy(alpha = 0.28f))
    drawPath(
        body,
        Brush.verticalGradient(listOf(Color.White, Color(0xFFE4ECFB), Color(0xFFC3D4F2)), startY = top, endY = bottom),
    )
    // звёздочка цвета акцента на голове
    drawPath(starPath(cx + w * 0.52f, top + m * 0.055f, m * 0.045f), Brush.linearGradient(listOf(lightOf(color), color), Offset(cx, top), Offset(cx, top + m * 0.1f)))
    // лицо
    val ink = Color(0xFF33415C)
    for (side in listOf(-1f, 1f)) {
        drawOval(ink, Offset(cx + side * w * 0.38f - m * 0.021f, cy - m * 0.115f), Size(m * 0.042f, m * 0.068f))
        drawCircle(Color.White, m * 0.009f, Offset(cx + side * w * 0.38f - m * 0.008f, cy - m * 0.095f))
        drawOval(Color(0xFFFF9EBB).copy(alpha = 0.60f), Offset(cx + side * w * 0.66f - m * 0.045f, cy - m * 0.015f), Size(m * 0.090f, m * 0.052f))
    }
    drawOval(ink, Offset(cx - m * 0.020f, cy - m * 0.010f), Size(m * 0.040f, m * 0.052f))
    drawOval(Color(0xFFFF9EBB).copy(alpha = 0.8f), Offset(cx - m * 0.012f, cy + m * 0.016f), Size(m * 0.024f, m * 0.020f))
}

private fun DrawScope.drawSlime(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    val groundY = center.y + m * 0.30f
    val bounce = abs(sin(time * 2.6f))
    val lift = bounce * m * 0.20f
    // при приземлении — сплющивание, в полёте — вытягивание
    val squash = 1f - bounce
    val w = m * (0.30f + 0.055f * squash)
    val h = m * (0.34f - 0.075f * squash + 0.03f * bounce)
    val cx = center.x
    val bottom = groundY - lift
    val top = bottom - h
    // тень
    drawOval(
        Color.Black.copy(alpha = 0.35f - 0.18f * bounce),
        Offset(cx - w * (0.95f - 0.30f * bounce), groundY - m * 0.028f),
        Size(w * 2 * (0.95f - 0.30f * bounce), m * 0.056f),
    )
    drawCircle(color.copy(alpha = 0.18f), w * 1.25f, Offset(cx, bottom - h * 0.45f))
    // тело-капля
    val body = Path().apply {
        moveTo(cx - w, bottom)
        cubicTo(cx - w, top + h * 0.25f, cx - w * 0.55f, top, cx, top)
        cubicTo(cx + w * 0.55f, top, cx + w, top + h * 0.25f, cx + w, bottom)
        quadraticBezierTo(cx, bottom + m * 0.030f, cx - w, bottom)
        close()
    }
    drawPath(
        body,
        Brush.verticalGradient(
            listOf(lightOf(color), color, deepOf(color)),
            startY = top, endY = bottom,
        ),
    )
    // пузырьки внутри
    for (i in 0 until 5) {
        val bx = cx + (hash01(i * 13 + 4) - 0.5f) * w * 1.3f
        val rise = frac(hash01(i * 7 + 2) + time * 0.25f)
        val by = bottom - m * 0.03f - rise * h * 0.55f
        drawCircle(Color.White.copy(alpha = 0.30f * sin(rise * PI.toFloat()).coerceIn(0f, 1f)), m * (0.010f + hash01(i * 17) * 0.014f), Offset(bx, by))
    }
    // глянцевый блик
    drawOval(
        Color.White.copy(alpha = 0.55f),
        Offset(cx - w * 0.62f, top + h * 0.10f),
        Size(w * 0.52f, h * 0.30f),
    )
    drawCircle(Color.White.copy(alpha = 0.8f), m * 0.012f, Offset(cx - w * 0.42f, top + h * 0.16f))
    // капелька на макушке
    val dropBob = sin(time * 5.2f) * m * 0.006f
    drawCircle(lightOf(color), m * 0.030f, Offset(cx + w * 0.18f, top - m * 0.018f + dropBob))
    drawCircle(Color.White.copy(alpha = 0.8f), m * 0.010f, Offset(cx + w * 0.18f - m * 0.010f, top - m * 0.028f + dropBob))
    // лицо
    val faceY = bottom - h * 0.42f
    val ink = Color(0xFF21303A)
    val eyeW = max(2.2f, m * 0.009f)
    for (side in listOf(-1f, 1f)) {
        val ex = cx + side * w * 0.36f
        drawArc(
            ink, 195f, 150f, false,
            Offset(ex - m * 0.032f, faceY - m * 0.035f), Size(m * 0.064f, m * 0.058f),
            style = Stroke(eyeW, cap = StrokeCap.Round),
        )
        drawOval(Color(0xFFFF9EBB).copy(alpha = 0.55f), Offset(cx + side * w * 0.64f - m * 0.042f, faceY + m * 0.018f), Size(m * 0.084f, m * 0.048f))
    }
    drawArc(
        ink, 20f, 140f, false,
        Offset(cx - m * 0.038f, faceY + m * 0.005f), Size(m * 0.076f, m * 0.064f),
        style = Stroke(eyeW, cap = StrokeCap.Round),
    )
}

private fun DrawScope.drawSakura(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    val pink = Color(0xFFFFB7D5)
    val pinkDeep = Color(0xFFFF8FBE)
    // мягкое свечение по центру
    drawCircle(
        Brush.radialGradient(listOf(pink.copy(alpha = 0.14f + 0.08f * fraction), Color.Transparent), center, m * 0.55f),
        m * 0.55f, center,
    )
    fun petal(cx: Float, cy: Float, s: Float, angle: Float, c: Color, alpha: Float) {
        val cosA = cos(angle)
        val sinA = sin(angle)
        fun pt(x: Float, y: Float) = Offset(cx + x * cosA - y * sinA, cy + x * sinA + y * cosA)
        val tip = pt(0f, -s)
        val rightC = pt(s * 0.72f, -s * 0.45f)
        val right = pt(s * 0.58f, s * 0.28f)
        val bottom = pt(0f, s * 0.78f)
        val left = pt(-s * 0.58f, s * 0.28f)
        val leftC = pt(-s * 0.72f, -s * 0.45f)
        val path = Path().apply {
            moveTo(tip.x, tip.y)
            quadraticBezierTo(rightC.x, rightC.y, right.x, right.y)
            quadraticBezierTo(bottom.x, bottom.y, left.x, left.y)
            quadraticBezierTo(leftC.x, leftC.y, tip.x, tip.y)
            close()
        }
        drawPath(path, c.copy(alpha = alpha))
        // прожилка
        val veinEnd = pt(0f, s * 0.55f)
        drawLine(Color.White.copy(alpha = 0.45f * alpha), tip, veinEnd, strokeWidth = max(1.2f, s * 0.07f), cap = StrokeCap.Round)
    }
    // падающие лепестки
    for (i in 0 until 30) {
        val speed = 0.045f + hash01(i * 3) * 0.055f
        val p = frac(hash01(i * 7 + 1) + time * speed)
        val x = hash01(i * 13 + 2) * size.width + sin(time * (0.9f + hash01(i)) + i * 1.9f) * m * 0.045f
        val y = p * (size.height + m * 0.2f) - m * 0.1f
        val s = m * (0.020f + hash01(i * 17) * 0.030f)
        val angle = time * (0.6f + hash01(i * 5)) + i * 1.3f
        val fade = sin(p * PI.toFloat()).coerceIn(0f, 1f)
        val c = if (i % 4 == 0) lerp(pink, color, 0.30f) else if (i % 2 == 0) pink else pinkDeep
        petal(x, y, s, angle, c, 0.92f * fade)
    }
    // несколько целых цветков из пяти лепестков
    for (i in 0 until 5) {
        val speed = 0.030f + hash01(i * 11 + 40) * 0.025f
        val p = frac(hash01(i * 7 + 41) + time * speed)
        val x = (0.14f + hash01(i * 13 + 42) * 0.72f) * size.width + sin(time * 0.8f + i * 2.2f) * m * 0.035f
        val y = p * (size.height + m * 0.3f) - m * 0.15f
        val s = m * (0.045f + hash01(i * 17 + 43) * 0.028f)
        val baseAngle = time * 0.45f + i * 1.1f
        val fade = sin(p * PI.toFloat()).coerceIn(0f, 1f)
        drawCircle(pink.copy(alpha = 0.16f * fade), s * 1.9f, Offset(x, y))
        for (k in 0 until 5) {
            val a = baseAngle + k * (PI.toFloat() * 2f / 5f)
            petal(x + cos(a) * s * 0.62f, y + sin(a) * s * 0.62f, s * 0.78f, a + PI.toFloat() / 2f, pink, 0.95f * fade)
        }
        drawCircle(Color(0xFFFFE29A).copy(alpha = fade), s * 0.30f, Offset(x, y))
        for (k in 0 until 5) {
            val a = baseAngle + k * (PI.toFloat() * 2f / 5f) + 0.4f
            glowDot(Offset(x + cos(a) * s * 0.42f, y + sin(a) * s * 0.42f), s * 0.07f, Color(0xFFFFC94D), alpha = fade)
        }
    }
}

private fun DrawScope.drawRainbow(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    twinkles(time, 26, 1300, m, alpha = 0.5f)
    val cx = center.x
    val cy = center.y + m * 0.30f
    val baseR = m * 0.40f
    val bandW = m * 0.052f
    val colors = listOf(
        Color(0xFFFF5A5A), Color(0xFFFF9F43), Color(0xFFFFD60A),
        Color(0xFF4CD964), Color(0xFF32ADE6), Color(0xFF7D5CFF),
    )
    // дуга раскрывается с зарядом, но никогда не пустая
    val sweep = 180f * (0.38f + 0.62f * fraction)
    val shimmer = 0.88f + 0.12f * sin(time * 2.2f)
    colors.forEachIndexed { i, c ->
        val r = baseR - i * bandW
        val topLeft = Offset(cx - r, cy - r)
        val arcSize = Size(r * 2, r * 2)
        drawArc(c.copy(alpha = 0.14f * shimmer), 180f, sweep, false, topLeft, arcSize, style = Stroke(bandW * 1.9f, cap = StrokeCap.Round))
        drawArc(c.copy(alpha = 0.92f * shimmer), 180f, sweep, false, topLeft, arcSize, style = Stroke(bandW * 0.94f, cap = StrokeCap.Round))
    }
    // облачка на концах дуги
    val cloudBrush = Brush.verticalGradient(listOf(Color.White, Color(0xFFDCE6F7)), startY = cy - m * 0.1f, endY = cy + m * 0.1f)
    val leftEnd = polar(Offset(cx, cy), baseR - bandW * 2.5f, 180f)
    val rightEnd = polar(Offset(cx, cy), baseR - bandW * 2.5f, 180f + sweep)
    val bobL = sin(time * 1.8f) * m * 0.010f
    val bobR = cos(time * 1.6f) * m * 0.010f
    cloudPuff(leftEnd.x, leftEnd.y + bobL, m * 0.105f, cloudBrush)
    cloudPuff(rightEnd.x, rightEnd.y + bobR, m * 0.105f, cloudBrush)
    // мордочки на облачках
    val ink = Color(0xFF4A5A75)
    for ((ex, ey) in listOf(leftEnd.x to leftEnd.y + bobL, rightEnd.x to rightEnd.y + bobR)) {
        for (side in listOf(-1f, 1f)) {
            drawArc(
                ink, 195f, 150f, false,
                Offset(ex + side * m * 0.034f - m * 0.016f, ey - m * 0.020f), Size(m * 0.032f, m * 0.028f),
                style = Stroke(max(1.8f, m * 0.006f), cap = StrokeCap.Round),
            )
        }
        drawArc(
            ink, 20f, 140f, false,
            Offset(ex - m * 0.018f, ey + m * 0.006f), Size(m * 0.036f, m * 0.030f),
            style = Stroke(max(1.8f, m * 0.006f), cap = StrokeCap.Round),
        )
        for (side in listOf(-1f, 1f)) {
            drawOval(Color(0xFFFF9EBB).copy(alpha = 0.55f), Offset(ex + side * m * 0.062f - m * 0.022f, ey + m * 0.012f), Size(m * 0.044f, m * 0.026f))
        }
    }
    // искорки вдоль дуги
    for (i in 0 until 8) {
        val a = 180f + sweep * (i / 7f)
        val at = polar(Offset(cx, cy), baseR + m * 0.045f, a)
        val tw = 0.4f + 0.6f * abs(sin(time * 2.6f + i * 1.9f))
        drawPath(sparklePath(at.x, at.y, m * 0.026f * tw), lerp(Color(0xFFFFE29A), color, 0.35f).copy(alpha = 0.9f * tw))
    }
}

private fun DrawScope.drawHearts(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    val pink = Color(0xFFFF6B9D)
    val red = Color(0xFFFF3B5C)
    drawCircle(
        Brush.radialGradient(listOf(pink.copy(alpha = 0.13f + 0.07f * fraction), Color.Transparent), center, m * 0.55f),
        m * 0.55f, center,
    )
    val count = 18
    // чем выше заряд, тем больше сердечек видно
    val visible = count * (0.45f + 0.55f * fraction)
    for (i in 0 until count) {
        if (i > visible) continue
        val speed = 0.055f + hash01(i * 3) * 0.065f
        val p = frac(hash01(i * 7 + 1) + time * speed)
        val x = (0.08f + hash01(i * 13 + 2) * 0.84f) * size.width +
            sin(time * (1.0f + hash01(i)) + i * 2.0f) * m * 0.035f
        val y = size.height * (1f - p) + m * 0.06f
        val pulse = 1f + 0.10f * sin(time * 3.4f + i * 1.7f)
        val s = m * (0.024f + hash01(i * 17) * 0.042f) * pulse
        val fade = sin(p * PI.toFloat()).coerceIn(0f, 1f)
        val c = lerp(pink, red, hash01(i * 19))
        val tinted = if (i % 4 == 0) lerp(c, color, 0.45f) else c
        drawPath(heartPath(x, y, s * 1.55f), tinted.copy(alpha = 0.15f * fade))
        drawPath(
            heartPath(x, y, s),
            Brush.verticalGradient(
                listOf(lerp(tinted, Color.White, 0.45f).copy(alpha = fade), tinted.copy(alpha = fade)),
                startY = y - s, endY = y + s,
            ),
        )
        drawCircle(Color.White.copy(alpha = 0.75f * fade), s * 0.16f, Offset(x - s * 0.38f, y - s * 0.34f))
    }
    // одно большое сердечко по центру, пульсирует
    val beat = 1f + 0.07f * sin(time * 3.6f) + 0.04f * sin(time * 7.2f)
    val bs = m * 0.16f * beat * (0.8f + 0.3f * fraction)
    drawPath(heartPath(center.x, center.y, bs * 1.5f), red.copy(alpha = 0.16f))
    drawPath(
        heartPath(center.x, center.y, bs),
        Brush.verticalGradient(
            listOf(Color(0xFFFF8FB3), red, Color(0xFFD81B4C)),
            startY = center.y - bs, endY = center.y + bs,
        ),
    )
    drawOval(Color.White.copy(alpha = 0.55f), Offset(center.x - bs * 0.62f, center.y - bs * 0.62f), Size(bs * 0.55f, bs * 0.36f))
    drawPath(sparklePath(center.x + bs * 0.85f, center.y - bs * 0.75f, m * 0.034f), Color(0xFFFFE29A).copy(alpha = 0.9f))
}

private fun DrawScope.drawMoon(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    twinkles(time, 52, 1700, m)
    val bob = sin(time * 1.2f) * m * 0.014f
    val cx = center.x - m * 0.05f
    val cy = center.y + bob
    val r = m * 0.34f
    fun crescent(scale: Float, brush: Brush) {
        val rr = r * scale
        val path = Path().apply {
            moveTo(cx, cy - rr)
            cubicTo(cx - rr * 1.32f, cy - rr * 0.55f, cx - rr * 1.32f, cy + rr * 0.55f, cx, cy + rr)
            cubicTo(cx + rr * 0.58f, cy + rr * 0.48f, cx + rr * 0.58f, cy - rr * 0.48f, cx, cy - rr)
            close()
        }
        drawPath(path, brush)
    }
    // свечение
    crescent(1.16f, Brush.radialGradient(listOf(Color(0xFFFFE29A).copy(alpha = 0.30f), Color.Transparent), Offset(cx - r * 0.3f, cy), r * 1.5f))
    crescent(
        1f,
        Brush.linearGradient(
            listOf(Color(0xFFFFF6D8), Color(0xFFFFE29A), Color(0xFFF7C873)),
            Offset(cx - r, cy - r), Offset(cx + r * 0.4f, cy + r),
        ),
    )
    // кратеры
    drawCircle(Color(0xFFF0CE8A).copy(alpha = 0.65f), r * 0.10f, Offset(cx - r * 0.52f, cy + r * 0.42f))
    drawCircle(Color(0xFFF0CE8A).copy(alpha = 0.50f), r * 0.07f, Offset(cx - r * 0.30f, cy - r * 0.55f))
    // спящее личико
    val ink = Color(0xFF8A6A2F)
    drawArc(
        ink, 15f, 150f, false,
        Offset(cx - r * 0.62f, cy - r * 0.18f), Size(r * 0.30f, r * 0.24f),
        style = Stroke(max(2.2f, m * 0.008f), cap = StrokeCap.Round),
    )
    drawOval(Color(0xFFFF9EBB).copy(alpha = 0.55f), Offset(cx - r * 0.72f, cy + r * 0.06f), Size(r * 0.34f, r * 0.20f))
    drawArc(
        ink, 20f, 120f, false,
        Offset(cx - r * 0.40f, cy + r * 0.10f), Size(r * 0.20f, r * 0.16f),
        style = Stroke(max(2f, m * 0.007f), cap = StrokeCap.Round),
    )
    // звёздочки на ниточках с верхнего рога месяца
    val tipX = cx
    val tipY = cy - r
    for (i in 0 until 3) {
        val len = m * (0.16f + i * 0.11f)
        val sway = sin(time * (1.4f + i * 0.25f) + i * 1.8f) * 0.16f
        val endX = tipX + sin(sway) * len + i * m * 0.055f
        val endY = tipY + cos(sway) * len
        drawLine(
            Color.White.copy(alpha = 0.45f),
            Offset(tipX + i * m * 0.055f, tipY + m * 0.01f), Offset(endX, endY),
            strokeWidth = max(1.2f, m * 0.003f), cap = StrokeCap.Round,
        )
        val tw = 0.75f + 0.25f * sin(time * 2.8f + i * 2.1f)
        val starR = m * (0.034f - i * 0.005f) * tw
        drawPath(starPath(endX, endY + starR, starR * 1.6f), Color(0xFFFFE29A).copy(alpha = 0.18f))
        drawPath(
            starPath(endX, endY + starR, starR),
            Brush.verticalGradient(listOf(Color(0xFFFFF3B0), Color(0xFFFFC94D)), startY = endY, endY = endY + starR * 2),
        )
    }
    // сонные точки, уходящие вверх
    for (i in 0 until 3) {
        val p = frac(time * 0.22f + i / 3f)
        val dx = cx - r * 0.85f + p * m * 0.10f
        val dy = cy - r * 0.55f - p * m * 0.22f
        drawCircle(
            lerp(Color.White, color, 0.4f).copy(alpha = (1f - p) * 0.75f),
            m * (0.010f + p * 0.016f), Offset(dx, dy),
        )
    }
}

private fun DrawScope.drawStorm(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    val bob = sin(time * 1.5f) * m * 0.012f
    val cx = center.x
    val cy = center.y - m * 0.16f + bob
    val r = m * 0.24f
    // дождь под тучей
    for (i in 0 until 34) {
        val x = cx + (hash01(i * 13 + 2) - 0.5f) * m * 0.72f
        val speed = 0.55f + hash01(i * 3) * 0.5f
        val p = frac(hash01(i * 7 + 1) + time * speed)
        val y = cy + r * 0.55f + p * m * 0.42f
        val len = m * (0.045f + hash01(i * 17) * 0.04f)
        val fade = sin(p * PI.toFloat()).coerceIn(0f, 1f)
        drawLine(
            lerp(Color(0xFF7FC4FF), color, 0.35f).copy(alpha = 0.75f * fade),
            Offset(x + len * 0.18f, y - len), Offset(x, y),
            strokeWidth = max(1.6f, m * 0.005f), cap = StrokeCap.Round,
        )
        drawCircle(Color(0xFFBFE9FF).copy(alpha = 0.8f * fade), m * 0.0045f, Offset(x, y))
    }
    // вспышки молнии: двойной блик раз в пару секунд
    val cycle = frac(time * 0.42f)
    val flash = when {
        cycle < 0.045f -> 1f
        cycle < 0.09f -> 0.25f
        cycle < 0.14f -> 0.9f
        else -> 0.35f + 0.10f * sin(time * 3f)
    }
    val boltCenter = Offset(cx + m * 0.02f, cy + r * 1.55f)
    val boltScale = m * (0.52f + 0.14f * fraction)
    drawPath(boltPath(boltCenter, boltScale * 1.5f), Color(0xFFFFD60A).copy(alpha = 0.16f * flash))
    drawPath(boltPath(boltCenter, boltScale * 1.22f), Color(0xFFFFD60A).copy(alpha = 0.30f * flash))
    drawPath(
        boltPath(boltCenter, boltScale),
        Brush.verticalGradient(
            listOf(Color(0xFFFFF6D8).copy(alpha = flash), Color(0xFFFFD60A).copy(alpha = flash), Color(0xFFFF9F1A).copy(alpha = flash)),
            startY = boltCenter.y - boltScale * 0.5f, endY = boltCenter.y + boltScale * 0.5f,
        ),
    )
    // туча
    val cloudBrush = Brush.verticalGradient(
        listOf(Color(0xFFD7E1F2), Color(0xFF93A7C9), Color(0xFF64769C)),
        startY = cy - r, endY = cy + r,
    )
    drawCircle(Color(0xFF93A7C9).copy(alpha = 0.22f + 0.25f * flash), r * 1.55f, Offset(cx, cy))
    cloudPuff(cx, cy, r, cloudBrush)
    // сердитое, но милое личико
    val ink = Color(0xFF2E3B55)
    val browW = max(2.2f, m * 0.008f)
    for (side in listOf(-1f, 1f)) {
        drawLine(
            ink,
            Offset(cx + side * r * 0.52f, cy - r * 0.34f),
            Offset(cx + side * r * 0.18f, cy - r * 0.16f),
            strokeWidth = browW, cap = StrokeCap.Round,
        )
        drawOval(ink, Offset(cx + side * r * 0.36f - m * 0.016f, cy - r * 0.10f), Size(m * 0.032f, m * 0.050f))
        drawCircle(Color.White, m * 0.007f, Offset(cx + side * r * 0.36f - m * 0.006f, cy - r * 0.06f))
        drawOval(Color(0xFFFF9EBB).copy(alpha = 0.45f), Offset(cx + side * r * 0.68f - m * 0.040f, cy + r * 0.10f), Size(m * 0.080f, m * 0.046f))
    }
    drawArc(
        ink, 200f, 140f, false,
        Offset(cx - m * 0.032f, cy + r * 0.16f), Size(m * 0.064f, m * 0.052f),
        style = Stroke(browW, cap = StrokeCap.Round),
    )
}
