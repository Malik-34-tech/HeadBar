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
            ChargingAnimStyle.NINJA -> drawNinja(time, f, color)
            ChargingAnimStyle.SAMURAI -> drawSamurai(time, f, color)
            ChargingAnimStyle.WITCH -> drawWitch(time, f, color)
            ChargingAnimStyle.MAGE -> drawMage(time, f, color)
            ChargingAnimStyle.KNIGHT -> drawKnight(time, f, color)
            ChargingAnimStyle.PIRATE -> drawPirate(time, f, color)
            ChargingAnimStyle.ASTRONAUT -> drawAstronaut(time, f, color)
            ChargingAnimStyle.ROBOT -> drawRobot(time, f, color)
            ChargingAnimStyle.CHEF -> drawChef(time, f, color)
            ChargingAnimStyle.VAMPIRE -> drawVampire(time, f, color)
            ChargingAnimStyle.HERO -> drawHero(time, f, color)
            ChargingAnimStyle.PRINCESS -> drawPrincess(time, f, color)
            ChargingAnimStyle.FAIRY -> drawFairy(time, f, color)
            ChargingAnimStyle.ELF -> drawElf(time, f, color)
            ChargingAnimStyle.DRAGON -> drawDragon(time, f, color)
            ChargingAnimStyle.UNICORN -> drawUnicorn(time, f, color)
            ChargingAnimStyle.PANDA -> drawPanda(time, f, color)
            ChargingAnimStyle.KITSUNE -> drawKitsune(time, f, color)
            ChargingAnimStyle.BUNNY -> drawBunny(time, f, color)
            ChargingAnimStyle.FROG -> drawFrog(time, f, color)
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

// ---------- чиби-персонажи: общие части ----------

private fun blinkScale(time: Float, phase: Float): Float {
    val p = frac((time + phase) / 3.6f)
    return if (p < 0.03f) 0.12f else 1f
}

/** Большая чиби-голова с мягким свечением. */
private fun DrawScope.chibiHead(cx: Float, cy: Float, r: Float, skin: Color, skinDeep: Color) {
    drawCircle(skinDeep.copy(alpha = 0.30f), r * 1.12f, Offset(cx, cy))
    drawCircle(
        Brush.radialGradient(listOf(Color.White, skin, skinDeep), Offset(cx - r * 0.32f, cy - r * 0.38f), r * 1.45f),
        r, Offset(cx, cy),
    )
}

/** Лицо: глаза с морганием, румянец, улыбка (или открытый ротик). */
private fun DrawScope.chibiFace(
    cx: Float, cy: Float, r: Float, time: Float, phase: Float,
    ink: Color = Color(0xFF3A2E3F), happy: Boolean = false, blush: Boolean = true,
) {
    val blink = blinkScale(time, phase)
    for (side in listOf(-1f, 1f)) {
        val ex = cx + side * r * 0.37f
        val eh = r * 0.27f * blink
        drawOval(ink, Offset(ex - r * 0.085f, cy - eh / 2), Size(r * 0.17f, eh))
        if (blink > 0.5f) {
            drawCircle(Color.White, r * 0.045f, Offset(ex - r * 0.03f, cy - r * 0.05f))
            drawCircle(Color.White.copy(alpha = 0.75f), r * 0.026f, Offset(ex + r * 0.035f, cy + r * 0.045f))
        }
        if (blush) {
            drawOval(
                Color(0xFFFF9EBB).copy(alpha = 0.55f),
                Offset(cx + side * r * 0.63f - r * 0.19f, cy + r * 0.20f),
                Size(r * 0.38f, r * 0.22f),
            )
        }
    }
    if (happy) {
        drawOval(ink, Offset(cx - r * 0.11f, cy + r * 0.22f), Size(r * 0.22f, r * 0.20f))
        drawOval(Color(0xFFFF8FA8), Offset(cx - r * 0.07f, cy + r * 0.32f), Size(r * 0.14f, r * 0.09f))
    } else {
        drawArc(
            ink, 25f, 130f, false,
            Offset(cx - r * 0.16f, cy + r * 0.10f), Size(r * 0.32f, r * 0.26f),
            style = Stroke(max(2f, r * 0.055f), cap = StrokeCap.Round),
        )
    }
}

/** Маленькое тельце: трапеция со скруглённым низом. */
private fun DrawScope.chibiBody(cx: Float, top: Float, halfW: Float, h: Float, brush: Brush) {
    val path = Path().apply {
        moveTo(cx - halfW * 0.70f, top)
        quadraticBezierTo(cx, top - h * 0.10f, cx + halfW * 0.70f, top)
        cubicTo(cx + halfW, top + h * 0.35f, cx + halfW, top + h * 0.80f, cx + halfW * 0.82f, top + h)
        quadraticBezierTo(cx, top + h * 1.10f, cx - halfW * 0.82f, top + h)
        cubicTo(cx - halfW, top + h * 0.80f, cx - halfW, top + h * 0.35f, cx - halfW * 0.70f, top)
        close()
    }
    drawPath(path, brush)
}

/** Ручка-линия с круглой кистью; возвращает точку кисти. */
private fun DrawScope.chibiArm(
    x: Float, y: Float, len: Float, angleDeg: Float, sleeve: Color, hand: Color, w: Float,
): Offset {
    val end = polar(Offset(x, y), len, angleDeg)
    drawLine(sleeve, Offset(x, y), end, strokeWidth = w, cap = StrokeCap.Round)
    drawCircle(hand, w * 0.52f, end)
    return end
}

private fun DrawScope.chibiFeet(cx: Float, y: Float, spread: Float, shoe: Color, m: Float) {
    for (side in listOf(-1f, 1f)) {
        drawOval(shoe, Offset(cx + side * spread - m * 0.045f, y), Size(m * 0.09f, m * 0.045f))
    }
}

/** Искры по эллипсу вокруг персонажа. */
private fun DrawScope.orbitSparkles(
    time: Float, cx: Float, cy: Float, m: Float, c: Color, count: Int, seed: Int,
) {
    for (i in 0 until count) {
        val a = time * 0.55f + i * (2f * PI.toFloat() / count) + hash01(seed + i) * 0.8f
        val sx = cx + cos(a) * m * 0.42f
        val sy = cy + sin(a) * m * 0.36f
        val tw = 0.35f + 0.65f * abs(sin(time * 2.6f + i * 1.9f))
        drawPath(sparklePath(sx, sy, m * 0.026f * tw), c.copy(alpha = 0.85f * tw))
    }
}

private fun DrawScope.drawNinja(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    val bob = sin(time * 2.2f) * m * 0.014f
    val cx = center.x
    val headR = m * 0.205f
    val headCy = center.y - m * 0.13f + bob
    val bodyTop = headCy + headR * 0.80f
    val suit = Color(0xFF2E3A5C)
    val suitDeep = Color(0xFF1C2742)
    val skin = Color(0xFFFFE3C2)
    // сюрикэн крутится сбоку
    val shX = cx + m * 0.36f
    val shY = center.y - m * 0.16f + sin(time * 2.8f) * m * 0.03f
    val spin = time * 320f
    for (k in 0 until 4) {
        val a = spin + k * 90f
        val tip = polar(Offset(shX, shY), m * 0.075f, a)
        val left = polar(Offset(shX, shY), m * 0.030f, a + 38f)
        val right = polar(Offset(shX, shY), m * 0.030f, a - 38f)
        val blade = Path().apply {
            moveTo(left.x, left.y); lineTo(tip.x, tip.y); lineTo(right.x, right.y); close()
        }
        drawPath(blade, Brush.linearGradient(listOf(Color(0xFFF2F6FC), Color(0xFF9FB2CC)), Offset(shX, shY - m * 0.07f), Offset(shX, shY + m * 0.07f)))
    }
    drawCircle(suitDeep, m * 0.020f, Offset(shX, shY))
    drawCircle(color, m * 0.010f, Offset(shX, shY))
    // развевающиеся хвосты повязки
    for (k in 0 until 2) {
        val sway = sin(time * 3.4f + k * 1.4f) * m * 0.03f
        val tail = Path().apply {
            moveTo(cx - headR * 0.92f, headCy - headR * 0.55f + k * m * 0.035f)
            cubicTo(
                cx - headR * 1.55f, headCy - headR * 0.35f + sway,
                cx - headR * 1.80f, headCy + headR * 0.25f + sway * 1.6f,
                cx - headR * 1.95f, headCy + headR * (0.55f + k * 0.30f) + sway,
            )
            cubicTo(
                cx - headR * 1.55f, headCy + headR * 0.30f + sway,
                cx - headR * 1.25f, headCy - headR * 0.05f,
                cx - headR * 0.88f, headCy - headR * 0.28f + k * m * 0.035f,
            )
            close()
        }
        drawPath(tail, Brush.linearGradient(listOf(color, deepOf(color)), Offset(cx - headR * 2, headCy), Offset(cx, headCy)))
    }
    // тело и пояс
    chibiBody(cx, bodyTop, m * 0.20f, m * 0.30f, Brush.verticalGradient(listOf(suit, suitDeep), startY = bodyTop, endY = bodyTop + m * 0.3f))
    drawRoundRect(color, Offset(cx - m * 0.165f, bodyTop + m * 0.155f), Size(m * 0.33f, m * 0.038f), CornerRadius(m * 0.019f))
    drawCircle(lightOf(color), m * 0.026f, Offset(cx, bodyTop + m * 0.174f))
    chibiFeet(cx, bodyTop + m * 0.30f, m * 0.10f, suitDeep, m)
    // рука с кунаем
    val hand = chibiArm(cx + m * 0.15f, bodyTop + m * 0.06f, m * 0.17f, -38f + sin(time * 2.2f) * 7f, suit, skin, m * 0.052f)
    val kunai = Path().apply {
        val tip = polar(hand, m * 0.16f, -52f)
        val l = polar(hand, m * 0.045f, -52f + 80f)
        val rgt = polar(hand, m * 0.045f, -52f - 80f)
        moveTo(l.x, l.y); lineTo(tip.x, tip.y); lineTo(rgt.x, rgt.y); close()
    }
    drawPath(kunai, Brush.linearGradient(listOf(Color.White, Color(0xFFA9BCD4)), hand, polar(hand, m * 0.16f, -52f)))
    drawCircle(color, m * 0.018f, polar(hand, m * 0.045f, 128f))
    chibiArm(cx - m * 0.15f, bodyTop + m * 0.06f, m * 0.15f, 145f, suit, skin, m * 0.052f)
    // голова: маска, видны только глаза
    chibiHead(cx, headCy, headR, suit, suitDeep)
    drawOval(
        Brush.verticalGradient(listOf(Color(0xFFFFEFD8), skin), startY = headCy - headR * 0.5f, endY = headCy + headR * 0.3f),
        Offset(cx - headR * 0.78f, headCy - headR * 0.48f), Size(headR * 1.56f, headR * 0.72f),
    )
    val blink = blinkScale(time, 0.4f)
    for (side in listOf(-1f, 1f)) {
        val ex = cx + side * headR * 0.36f
        val eh = headR * 0.30f * blink
        drawOval(Color(0xFF26304A), Offset(ex - headR * 0.09f, headCy - headR * 0.12f - eh / 2), Size(headR * 0.18f, eh))
        if (blink > 0.5f) drawCircle(Color.White, headR * 0.05f, Offset(ex - headR * 0.03f, headCy - headR * 0.19f))
        // брови — решительный взгляд
        drawLine(
            Color(0xFF26304A),
            Offset(ex - side * headR * 0.16f, headCy - headR * 0.42f),
            Offset(ex + side * headR * 0.14f, headCy - headR * 0.34f),
            strokeWidth = max(2f, m * 0.008f), cap = StrokeCap.Round,
        )
        drawOval(Color(0xFFFF9EBB).copy(alpha = 0.45f), Offset(cx + side * headR * 0.62f - headR * 0.17f, headCy + headR * 0.02f), Size(headR * 0.34f, headR * 0.18f))
    }
    // повязка цвета акцента со звёздочкой
    drawArc(color, 180f, 180f, false, Offset(cx - headR, headCy - headR), Size(headR * 2, headR * 2), style = Stroke(m * 0.055f, cap = StrokeCap.Round))
    drawPath(starPath(cx, headCy - headR * 0.97f, m * 0.040f), Brush.linearGradient(listOf(Color.White, Color(0xFFD8E4F2)), Offset(cx, headCy - headR * 1.1f), Offset(cx, headCy - headR * 0.85f)))
    orbitSparkles(time, cx, center.y, m, lightOf(color), 5, 2100)
}

private fun DrawScope.drawSamurai(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    val bob = sin(time * 1.8f) * m * 0.012f
    val cx = center.x
    val headR = m * 0.205f
    val headCy = center.y - m * 0.13f + bob
    val bodyTop = headCy + headR * 0.80f
    val skin = Color(0xFFFFE3C2)
    val skinDeep = Color(0xFFF5C491)
    val kimono = Color(0xFF3E5C8A)
    val kimonoDeep = Color(0xFF2A4066)
    val hair = Color(0xFF2B2B3A)
    // падающие лепестки
    for (i in 0 until 8) {
        val p = frac(hash01(i * 7 + 5) + time * 0.07f)
        val px = cx + (hash01(i * 13 + 2) - 0.5f) * m * 0.95f + sin(time * 1.4f + i * 2.3f) * m * 0.04f
        val py = center.y - m * 0.42f + p * m * 0.88f
        val fade = sin(p * PI.toFloat()).coerceIn(0f, 1f)
        val s = m * (0.020f + hash01(i * 17) * 0.014f)
        val a = time * 1.8f + i * 1.7f
        val petal = Path().apply {
            moveTo(px, py - s)
            quadraticBezierTo(px + s * cos(a), py, px, py + s)
            quadraticBezierTo(px - s * cos(a), py, px, py - s)
            close()
        }
        drawPath(petal, Color(0xFFFFB7D5).copy(alpha = 0.85f * fade))
    }
    // катана за спиной наискосок
    val grip = Offset(cx + m * 0.30f, bodyTop + m * 0.02f)
    val tip = Offset(cx - m * 0.34f, bodyTop - m * 0.30f + bob)
    drawLine(Color(0xFF5A4632), grip, polar(grip, m * 0.13f, -128f), strokeWidth = m * 0.034f, cap = StrokeCap.Round)
    drawLine(
        Brush.linearGradient(listOf(Color.White, Color(0xFFB9CBE0)), tip, grip),
        polar(grip, m * 0.13f, -128f), tip, strokeWidth = m * 0.026f, cap = StrokeCap.Round,
    )
    drawCircle(Color(0xFFF7C873), m * 0.030f, polar(grip, m * 0.13f, -128f))
    // тело-кимоно
    chibiBody(cx, bodyTop, m * 0.21f, m * 0.30f, Brush.verticalGradient(listOf(kimono, kimonoDeep), startY = bodyTop, endY = bodyTop + m * 0.3f))
    // запах ворота
    for (side in listOf(-1f, 1f)) {
        drawLine(
            Color(0xFFF2E8D8),
            Offset(cx + side * m * 0.085f, bodyTop + m * 0.005f),
            Offset(cx - side * m * 0.02f, bodyTop + m * 0.15f),
            strokeWidth = m * 0.030f, cap = StrokeCap.Round,
        )
    }
    drawRoundRect(color, Offset(cx - m * 0.175f, bodyTop + m * 0.17f), Size(m * 0.35f, m * 0.045f), CornerRadius(m * 0.02f))
    drawRoundRect(lightOf(color), Offset(cx - m * 0.035f, bodyTop + m * 0.162f), Size(m * 0.07f, m * 0.06f), CornerRadius(m * 0.014f))
    chibiFeet(cx, bodyTop + m * 0.30f, m * 0.10f, Color(0xFF5A4632), m)
    chibiArm(cx + m * 0.16f, bodyTop + m * 0.07f, m * 0.16f, -18f, kimono, skin, m * 0.056f)
    chibiArm(cx - m * 0.16f, bodyTop + m * 0.07f, m * 0.15f, 158f, kimono, skin, m * 0.056f)
    // голова и причёска с пучком
    chibiHead(cx, headCy, headR, skin, skinDeep)
    drawArc(hair, 175f, 190f, true, Offset(cx - headR * 1.02f, headCy - headR * 1.10f), Size(headR * 2.04f, headR * 1.55f))
    drawCircle(hair, headR * 0.34f, Offset(cx, headCy - headR * 1.12f))
    drawRoundRect(color, Offset(cx - headR * 0.30f, headCy - headR * 1.02f), Size(headR * 0.60f, m * 0.026f), CornerRadius(m * 0.013f))
    chibiFace(cx, headCy + headR * 0.16f, headR, time, 1.2f)
}

private fun DrawScope.drawWitch(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    twinkles(time, 34, 2300, m, alpha = 0.6f)
    val bob = sin(time * 1.7f) * m * 0.022f
    val cx = center.x
    val headR = m * 0.20f
    val headCy = center.y - m * 0.16f + bob
    val bodyTop = headCy + headR * 0.80f
    val skin = Color(0xFFFFE3C2)
    val skinDeep = Color(0xFFF5C491)
    val dress = Color(0xFF6B4FA1)
    val dressDeep = Color(0xFF4A3378)
    val hairC = Color(0xFFFF9E57)
    // метла под ней
    val broomY = bodyTop + m * 0.335f
    drawLine(Color(0xFF8A5A33), Offset(cx - m * 0.34f, broomY + m * 0.03f), Offset(cx + m * 0.30f, broomY - m * 0.05f), strokeWidth = m * 0.030f, cap = StrokeCap.Round)
    for (k in 0 until 5) {
        val spread = (k - 2) * m * 0.035f
        val bristle = Path().apply {
            moveTo(cx - m * 0.32f, broomY + m * 0.028f)
            quadraticBezierTo(cx - m * 0.46f, broomY + spread * 0.6f, cx - m * 0.50f, broomY + spread + sin(time * 3f + k) * m * 0.008f)
            quadraticBezierTo(cx - m * 0.42f, broomY + m * 0.05f, cx - m * 0.30f, broomY + m * 0.055f)
            close()
        }
        drawPath(bristle, Brush.linearGradient(listOf(Color(0xFFF7C873), Color(0xFFD99A3D)), Offset(cx - m * 0.5f, broomY), Offset(cx - m * 0.3f, broomY)))
    }
    drawRoundRect(color, Offset(cx - m * 0.345f, broomY - m * 0.005f), Size(m * 0.045f, m * 0.075f), CornerRadius(m * 0.016f))
    // волосы по бокам
    for (side in listOf(-1f, 1f)) {
        val lock = Path().apply {
            moveTo(cx + side * headR * 0.55f, headCy - headR * 0.75f)
            cubicTo(cx + side * headR * 1.30f, headCy - headR * 0.2f, cx + side * headR * 1.18f, bodyTop + m * 0.16f, cx + side * headR * 0.95f, bodyTop + m * 0.24f + sin(time * 2.4f + side) * m * 0.012f)
            cubicTo(cx + side * headR * 0.80f, bodyTop + m * 0.08f, cx + side * headR * 0.72f, headCy + headR * 0.3f, cx + side * headR * 0.55f, headCy - headR * 0.75f)
            close()
        }
        drawPath(lock, Brush.verticalGradient(listOf(Color(0xFFFFB37A), hairC), startY = headCy - headR, endY = bodyTop + m * 0.24f))
    }
    // платье
    chibiBody(cx, bodyTop, m * 0.22f, m * 0.27f, Brush.verticalGradient(listOf(dress, dressDeep), startY = bodyTop, endY = bodyTop + m * 0.27f))
    drawPath(starPath(cx, bodyTop + m * 0.13f, m * 0.045f), Color(0xFFFFE29A))
    // ножки болтаются
    for (side in listOf(-1f, 1f)) {
        val swing = sin(time * 2.6f + side * 1.6f) * m * 0.02f
        drawLine(dressDeep, Offset(cx + side * m * 0.09f, bodyTop + m * 0.24f), Offset(cx + side * m * 0.11f + swing, bodyTop + m * 0.36f), strokeWidth = m * 0.045f, cap = StrokeCap.Round)
        drawOval(Color(0xFF3A2A5C), Offset(cx + side * m * 0.11f + swing - m * 0.04f, bodyTop + m * 0.355f), Size(m * 0.085f, m * 0.042f))
    }
    chibiArm(cx + m * 0.16f, bodyTop + m * 0.06f, m * 0.17f, 42f, dress, skin, m * 0.050f)
    chibiArm(cx - m * 0.16f, bodyTop + m * 0.06f, m * 0.16f, 128f, dress, skin, m * 0.050f)
    // голова и чёлка
    chibiHead(cx, headCy, headR, skin, skinDeep)
    drawArc(hairC, 180f, 180f, true, Offset(cx - headR * 1.02f, headCy - headR * 1.12f), Size(headR * 2.04f, headR * 1.30f))
    chibiFace(cx, headCy + headR * 0.18f, headR, time, 0.9f, happy = true)
    // остроконечная шляпа
    val hatBaseY = headCy - headR * 0.72f
    val tipX = cx + m * 0.10f + sin(time * 1.7f) * m * 0.012f
    val tipY = headCy - m * 0.46f
    val cone = Path().apply {
        moveTo(cx - headR * 0.95f, hatBaseY)
        cubicTo(cx - headR * 0.45f, headCy - m * 0.34f, cx + m * 0.02f, headCy - m * 0.42f, tipX, tipY)
        cubicTo(cx + m * 0.10f, headCy - m * 0.30f, cx + headR * 0.75f, hatBaseY - m * 0.05f, cx + headR * 0.95f, hatBaseY)
        quadraticBezierTo(cx, hatBaseY + m * 0.045f, cx - headR * 0.95f, hatBaseY)
        close()
    }
    drawPath(cone, Brush.linearGradient(listOf(Color(0xFF7A5CB8), dressDeep), Offset(cx - headR, hatBaseY), Offset(cx + headR, hatBaseY)))
    drawOval(
        Brush.horizontalGradient(listOf(dressDeep, dress, dressDeep), startX = cx - headR * 1.45f, endX = cx + headR * 1.45f),
        Offset(cx - headR * 1.45f, hatBaseY - m * 0.035f), Size(headR * 2.90f, m * 0.075f),
    )
    drawArc(color, 15f, 150f, false, Offset(cx - headR * 0.92f, hatBaseY - m * 0.085f), Size(headR * 1.84f, m * 0.11f), style = Stroke(m * 0.042f, cap = StrokeCap.Round))
    drawPath(starPath(cx + headR * 0.55f, hatBaseY - m * 0.045f, m * 0.036f), Color(0xFFFFE29A))
    glowDot(Offset(tipX, tipY), m * 0.016f, Color(0xFFFFE29A), alpha = 0.9f)
    orbitSparkles(time, cx, center.y - m * 0.05f, m, Color(0xFFFFE29A), 6, 2400)
}

private fun DrawScope.drawMage(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    val bob = sin(time * 1.6f) * m * 0.014f
    val cx = center.x - m * 0.04f
    val headR = m * 0.20f
    val headCy = center.y - m * 0.13f + bob
    val bodyTop = headCy + headR * 0.80f
    val skin = Color(0xFFFFE3C2)
    val skinDeep = Color(0xFFF5C491)
    val robe = Color(0xFF35549E)
    val robeDeep = Color(0xFF243A70)
    // посох с сияющей сферой
    val staffX = cx + m * 0.34f
    val orbY = center.y - m * 0.34f + bob
    drawLine(Color(0xFF7A5230), Offset(staffX, orbY + m * 0.05f), Offset(staffX - m * 0.03f, bodyTop + m * 0.34f), strokeWidth = m * 0.032f, cap = StrokeCap.Round)
    val pulse = 0.85f + 0.25f * sin(time * 3.2f)
    val orbR = m * (0.055f + 0.035f * fraction) * pulse
    drawCircle(color.copy(alpha = 0.16f + 0.20f * fraction), orbR * 2.5f, Offset(staffX, orbY))
    drawCircle(color.copy(alpha = 0.28f), orbR * 1.6f, Offset(staffX, orbY))
    drawCircle(
        Brush.radialGradient(listOf(Color.White, lightOf(color), color), Offset(staffX - orbR * 0.3f, orbY - orbR * 0.3f), orbR * 1.3f),
        orbR, Offset(staffX, orbY),
    )
    drawArc(Color(0xFFF7C873), 20f, 140f, false, Offset(staffX - orbR * 1.25f, orbY + orbR * 0.35f), Size(orbR * 2.5f, orbR * 1.5f), style = Stroke(m * 0.020f, cap = StrokeCap.Round))
    // магические искры по спирали к сфере
    for (i in 0 until 14) {
        val p = frac(time * 0.22f + i / 14f)
        val a = p * 5.2f + time * 0.8f
        val rad = m * 0.30f * (1f - p) + orbR
        val sx = staffX + cos(a) * rad
        val sy = orbY + m * 0.34f * (1f - p) + sin(a) * rad * 0.45f
        val fade = sin(p * PI.toFloat()).coerceIn(0f, 1f)
        drawPath(sparklePath(sx, sy, m * 0.022f * (0.5f + fade)), lightOf(color).copy(alpha = 0.9f * fade))
    }
    // мантия
    chibiBody(cx, bodyTop, m * 0.22f, m * 0.32f, Brush.verticalGradient(listOf(robe, robeDeep), startY = bodyTop, endY = bodyTop + m * 0.32f))
    drawPath(starPath(cx - m * 0.08f, bodyTop + m * 0.16f, m * 0.038f), Color(0xFFFFE29A).copy(alpha = 0.9f))
    drawPath(starPath(cx + m * 0.07f, bodyTop + m * 0.24f, m * 0.028f), Color(0xFFFFE29A).copy(alpha = 0.75f))
    drawRoundRect(Color(0xFF8A5A33), Offset(cx - m * 0.185f, bodyTop + m * 0.185f), Size(m * 0.37f, m * 0.040f), CornerRadius(m * 0.02f))
    drawRoundRect(Color(0xFFF7C873), Offset(cx - m * 0.032f, bodyTop + m * 0.178f), Size(m * 0.064f, m * 0.055f), CornerRadius(m * 0.012f))
    chibiFeet(cx, bodyTop + m * 0.32f, m * 0.10f, robeDeep, m)
    chibiArm(cx + m * 0.16f, bodyTop + m * 0.06f, m * 0.19f, -6f, robe, skin, m * 0.054f)
    chibiArm(cx - m * 0.16f, bodyTop + m * 0.06f, m * 0.15f, 150f, robe, skin, m * 0.054f)
    // голова, бородка, шляпа
    chibiHead(cx, headCy, headR, skin, skinDeep)
    val beard = Path().apply {
        moveTo(cx - headR * 0.72f, headCy + headR * 0.30f)
        quadraticBezierTo(cx, headCy + headR * 1.55f, cx + headR * 0.72f, headCy + headR * 0.30f)
        quadraticBezierTo(cx, headCy + headR * 0.72f, cx - headR * 0.72f, headCy + headR * 0.30f)
        close()
    }
    drawPath(beard, Brush.verticalGradient(listOf(Color.White, Color(0xFFD5DEEE)), startY = headCy, endY = headCy + headR * 1.4f))
    chibiFace(cx, headCy - headR * 0.05f, headR, time, 2.0f, blush = false)
    val hatBaseY = headCy - headR * 0.70f
    val cone = Path().apply {
        moveTo(cx - headR * 0.92f, hatBaseY)
        cubicTo(cx - headR * 0.40f, headCy - m * 0.36f, cx - m * 0.06f, headCy - m * 0.44f, cx - m * 0.13f, headCy - m * 0.48f)
        cubicTo(cx + m * 0.02f, headCy - m * 0.36f, cx + headR * 0.70f, hatBaseY - m * 0.04f, cx + headR * 0.92f, hatBaseY)
        quadraticBezierTo(cx, hatBaseY + m * 0.04f, cx - headR * 0.92f, hatBaseY)
        close()
    }
    drawPath(cone, Brush.linearGradient(listOf(Color(0xFF4A6FC0), robeDeep), Offset(cx - headR, hatBaseY), Offset(cx + headR, hatBaseY)))
    drawPath(starPath(cx - m * 0.02f, headCy - m * 0.30f, m * 0.034f), Color(0xFFFFE29A))
    drawPath(starPath(cx + m * 0.07f, hatBaseY - m * 0.06f, m * 0.026f), Color(0xFFFFE29A).copy(alpha = 0.85f))
    drawOval(
        Brush.horizontalGradient(listOf(robeDeep, robe, robeDeep), startX = cx - headR * 1.5f, endX = cx + headR * 1.5f),
        Offset(cx - headR * 1.5f, hatBaseY - m * 0.033f), Size(headR * 3.0f, m * 0.072f),
    )
    drawArc(color, 15f, 150f, false, Offset(cx - headR * 0.90f, hatBaseY - m * 0.082f), Size(headR * 1.80f, m * 0.105f), style = Stroke(m * 0.040f, cap = StrokeCap.Round))
}

private fun DrawScope.drawKnight(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    val bob = sin(time * 2.0f) * m * 0.012f
    val cx = center.x
    val headR = m * 0.21f
    val headCy = center.y - m * 0.13f + bob
    val bodyTop = headCy + headR * 0.82f
    val steel = Color(0xFFC9D6E8)
    val steelDeep = Color(0xFF8FA3BC)
    val skin = Color(0xFFFFE3C2)
    // плащ за спиной
    val capeWave = sin(time * 2.6f) * m * 0.02f
    val cape = Path().apply {
        moveTo(cx - m * 0.16f, bodyTop)
        cubicTo(cx - m * 0.34f, bodyTop + m * 0.16f, cx - m * 0.32f + capeWave, bodyTop + m * 0.34f, cx - m * 0.20f + capeWave, bodyTop + m * 0.42f)
        lineTo(cx + m * 0.20f, bodyTop + m * 0.42f)
        cubicTo(cx + m * 0.32f, bodyTop + m * 0.30f, cx + m * 0.30f, bodyTop + m * 0.12f, cx + m * 0.16f, bodyTop)
        close()
    }
    drawPath(cape, Brush.verticalGradient(listOf(color, deepOf(color)), startY = bodyTop, endY = bodyTop + m * 0.42f))
    // доспех
    chibiBody(cx, bodyTop, m * 0.205f, m * 0.30f, Brush.verticalGradient(listOf(Color(0xFFE4ECF7), steel, steelDeep), startY = bodyTop, endY = bodyTop + m * 0.3f))
    drawArc(steelDeep.copy(alpha = 0.7f), 15f, 150f, false, Offset(cx - m * 0.13f, bodyTop + m * 0.10f), Size(m * 0.26f, m * 0.16f), style = Stroke(m * 0.016f, cap = StrokeCap.Round))
    drawPath(starPath(cx, bodyTop + m * 0.115f, m * 0.042f), Brush.linearGradient(listOf(lightOf(color), color), Offset(cx, bodyTop + m * 0.07f), Offset(cx, bodyTop + m * 0.16f)))
    drawRoundRect(Color(0xFF8A5A33), Offset(cx - m * 0.17f, bodyTop + m * 0.21f), Size(m * 0.34f, m * 0.038f), CornerRadius(m * 0.018f))
    chibiFeet(cx, bodyTop + m * 0.30f, m * 0.10f, steelDeep, m)
    // меч в правой руке
    val hand = chibiArm(cx + m * 0.16f, bodyTop + m * 0.06f, m * 0.16f, -30f + sin(time * 2f) * 6f, steel, skin, m * 0.054f)
    val bladeTip = polar(hand, m * 0.30f, -68f)
    drawLine(Color(0xFF8A5A33), polar(hand, m * 0.05f, 112f), hand, strokeWidth = m * 0.030f, cap = StrokeCap.Round)
    drawLine(Color(0xFFF7C873), polar(hand, m * 0.055f, -68f + 90f), polar(hand, m * 0.055f, -68f - 90f), strokeWidth = m * 0.024f, cap = StrokeCap.Round)
    val blade = Path().apply {
        val l = polar(hand, m * 0.028f, -68f + 90f)
        val rgt = polar(hand, m * 0.028f, -68f - 90f)
        moveTo(l.x, l.y); lineTo(bladeTip.x, bladeTip.y); lineTo(rgt.x, rgt.y); close()
    }
    drawPath(blade, Brush.linearGradient(listOf(Color.White, Color(0xFFA9BCD4)), hand, bladeTip))
    // блик бежит по клинку
    val shineP = frac(time * 0.45f)
    val shineAt = Offset(hand.x + (bladeTip.x - hand.x) * shineP, hand.y + (bladeTip.y - hand.y) * shineP)
    drawPath(sparklePath(shineAt.x, shineAt.y, m * 0.034f * sin(shineP * PI.toFloat()).coerceIn(0f, 1f)), Color.White.copy(alpha = 0.95f))
    // щит слева
    val shieldCx = cx - m * 0.30f
    val shieldCy = bodyTop + m * 0.16f
    val shield = Path().apply {
        moveTo(shieldCx - m * 0.105f, shieldCy - m * 0.13f)
        quadraticBezierTo(shieldCx, shieldCy - m * 0.165f, shieldCx + m * 0.105f, shieldCy - m * 0.13f)
        cubicTo(shieldCx + m * 0.105f, shieldCy + m * 0.04f, shieldCx + m * 0.06f, shieldCy + m * 0.13f, shieldCx, shieldCy + m * 0.19f)
        cubicTo(shieldCx - m * 0.06f, shieldCy + m * 0.13f, shieldCx - m * 0.105f, shieldCy + m * 0.04f, shieldCx - m * 0.105f, shieldCy - m * 0.13f)
        close()
    }
    drawPath(shield, Brush.linearGradient(listOf(lightOf(color), color, deepOf(color)), Offset(shieldCx - m * 0.1f, shieldCy), Offset(shieldCx + m * 0.1f, shieldCy)))
    drawPath(starPath(shieldCx, shieldCy - m * 0.01f, m * 0.055f), Color(0xFFFFE29A))
    // шлем с плюмажем
    for (k in 0 until 3) {
        val sway = sin(time * 3f + k * 0.9f) * m * 0.016f
        val plume = Path().apply {
            moveTo(cx - m * 0.02f + k * m * 0.03f, headCy - headR * 0.92f)
            cubicTo(
                cx - m * 0.10f - k * m * 0.035f + sway, headCy - headR * 1.55f,
                cx - m * 0.24f - k * m * 0.04f + sway, headCy - headR * 1.35f,
                cx - m * 0.27f - k * m * 0.035f + sway, headCy - headR * 0.95f,
            )
            cubicTo(cx - m * 0.16f, headCy - headR * 1.05f, cx - m * 0.06f, headCy - headR * 1.0f, cx - m * 0.02f + k * m * 0.03f, headCy - headR * 0.92f)
            close()
        }
        drawPath(plume, Brush.linearGradient(listOf(lightOf(color), color), Offset(cx, headCy - headR * 1.6f), Offset(cx, headCy - headR * 0.9f)))
    }
    chibiHead(cx, headCy, headR, steel, steelDeep)
    // прорезь для лица
    drawOval(
        Brush.verticalGradient(listOf(Color(0xFFFFEFD8), skin), startY = headCy - headR * 0.45f, endY = headCy + headR * 0.55f),
        Offset(cx - headR * 0.66f, headCy - headR * 0.42f), Size(headR * 1.32f, headR * 1.02f),
    )
    chibiFace(cx, headCy + headR * 0.10f, headR * 0.92f, time, 0.7f)
    // гребень и заклёпки шлема
    drawArc(steelDeep, 185f, 170f, false, Offset(cx - headR * 0.98f, headCy - headR * 1.02f), Size(headR * 1.96f, headR * 1.70f), style = Stroke(m * 0.030f, cap = StrokeCap.Round))
    for (side in listOf(-1f, 1f)) {
        drawCircle(Color(0xFFF7C873), m * 0.016f, Offset(cx + side * headR * 0.88f, headCy + headR * 0.28f))
    }
    orbitSparkles(time, cx, center.y, m, Color(0xFFFFE29A), 5, 2600)
}

private fun DrawScope.drawPirate(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    val bob = sin(time * 2.1f) * m * 0.014f
    val cx = center.x
    val headR = m * 0.205f
    val headCy = center.y - m * 0.13f + bob
    val bodyTop = headCy + headR * 0.80f
    val skin = Color(0xFFFFE3C2)
    val skinDeep = Color(0xFFF5C491)
    // золотые монетки сверкают
    for (i in 0 until 7) {
        val p = frac(hash01(i * 7 + 9) + time * 0.12f)
        val gx = cx + (hash01(i * 13 + 4) - 0.5f) * m * 0.95f
        val gy = center.y + m * 0.36f - p * m * 0.80f
        val fade = sin(p * PI.toFloat()).coerceIn(0f, 1f)
        val gr = m * (0.024f + hash01(i * 17) * 0.016f)
        drawCircle(Color(0xFFF7C873).copy(alpha = 0.25f * fade), gr * 1.7f, Offset(gx, gy))
        drawOval(
            Brush.linearGradient(listOf(Color(0xFFFFE29A), Color(0xFFF0A83D)), Offset(gx - gr, gy), Offset(gx + gr, gy)),
            Offset(gx - gr * abs(cos(time * 2.4f + i * 1.8f)).coerceAtLeast(0.25f), gy - gr),
            Size(gr * 2 * abs(cos(time * 2.4f + i * 1.8f)).coerceAtLeast(0.25f), gr * 2),
        )
        drawPath(starPath(gx, gy, gr * 0.5f), Color(0xFFB97A1E).copy(alpha = 0.8f * fade))
    }
    // тельняшка
    chibiBody(cx, bodyTop, m * 0.205f, m * 0.30f, Brush.verticalGradient(listOf(Color.White, Color(0xFFE3EAF4)), startY = bodyTop, endY = bodyTop + m * 0.3f))
    for (k in 0 until 3) {
        val sy = bodyTop + m * (0.07f + k * 0.085f)
        drawRoundRect(color.copy(alpha = 0.9f), Offset(cx - m * (0.155f + k * 0.012f), sy), Size(m * (0.31f + k * 0.024f), m * 0.034f), CornerRadius(m * 0.017f))
    }
    drawRoundRect(Color(0xFF5A4632), Offset(cx - m * 0.17f, bodyTop + m * 0.24f), Size(m * 0.34f, m * 0.042f), CornerRadius(m * 0.02f))
    drawRoundRect(Color(0xFFF7C873), Offset(cx - m * 0.035f, bodyTop + m * 0.233f), Size(m * 0.07f, m * 0.056f), CornerRadius(m * 0.013f))
    chibiFeet(cx, bodyTop + m * 0.30f, m * 0.10f, Color(0xFF4A3428), m)
    // рука с саблей вверх
    val hand = chibiArm(cx + m * 0.16f, bodyTop + m * 0.06f, m * 0.17f, -52f + sin(time * 2.1f) * 8f, Color.White, skin, m * 0.054f)
    val saberTip = polar(hand, m * 0.27f, -78f)
    drawLine(Color(0xFFF7C873), polar(hand, m * 0.05f, -78f + 90f), polar(hand, m * 0.05f, -78f - 90f), strokeWidth = m * 0.022f, cap = StrokeCap.Round)
    val saber = Path().apply {
        val l = polar(hand, m * 0.024f, -78f + 90f)
        val rgt = polar(hand, m * 0.024f, -78f - 90f)
        moveTo(l.x, l.y)
        quadraticBezierTo(polar(hand, m * 0.18f, -88f).x, polar(hand, m * 0.18f, -88f).y, saberTip.x, saberTip.y)
        quadraticBezierTo(polar(hand, m * 0.16f, -70f).x, polar(hand, m * 0.16f, -70f).y, rgt.x, rgt.y)
        close()
    }
    drawPath(saber, Brush.linearGradient(listOf(Color.White, Color(0xFFA9BCD4)), hand, saberTip))
    chibiArm(cx - m * 0.16f, bodyTop + m * 0.06f, m * 0.15f, 140f, Color.White, skin, m * 0.054f)
    // голова, бородка
    chibiHead(cx, headCy, headR, skin, skinDeep)
    drawArc(Color(0xFF5A4030), 25f, 130f, true, Offset(cx - headR * 0.88f, headCy - headR * 0.30f), Size(headR * 1.76f, headR * 1.55f))
    chibiFace(cx, headCy + headR * 0.02f, headR, time, 1.5f)
    // повязка на глаз
    drawLine(Color(0xFF2B2B3A), Offset(cx - headR * 0.95f, headCy - headR * 0.55f), Offset(cx + headR * 0.95f, headCy - headR * 0.05f), strokeWidth = m * 0.026f, cap = StrokeCap.Round)
    drawCircle(Color(0xFF2B2B3A), headR * 0.30f, Offset(cx + headR * 0.37f, headCy - headR * 0.02f))
    drawPath(starPath(cx + headR * 0.37f, headCy - headR * 0.02f, headR * 0.16f), Color(0xFFFFE29A))
    // пиратская шляпа
    val hatY = headCy - headR * 0.78f
    val brim = Path().apply {
        moveTo(cx - headR * 1.55f, hatY + m * 0.02f)
        cubicTo(cx - headR * 1.30f, hatY - m * 0.10f, cx - headR * 0.55f, hatY - m * 0.13f, cx, hatY - m * 0.10f)
        cubicTo(cx + headR * 0.55f, hatY - m * 0.13f, cx + headR * 1.30f, hatY - m * 0.10f, cx + headR * 1.55f, hatY + m * 0.02f)
        cubicTo(cx + headR * 0.90f, hatY + m * 0.075f, cx - headR * 0.90f, hatY + m * 0.075f, cx - headR * 1.55f, hatY + m * 0.02f)
        close()
    }
    drawPath(brim, Brush.verticalGradient(listOf(Color(0xFF3D3D52), Color(0xFF23233A)), startY = hatY - m * 0.13f, endY = hatY + m * 0.07f))
    val crown = Path().apply {
        moveTo(cx - headR * 0.85f, hatY - m * 0.02f)
        cubicTo(cx - headR * 0.80f, hatY - m * 0.20f, cx + headR * 0.80f, hatY - m * 0.20f, cx + headR * 0.85f, hatY - m * 0.02f)
        quadraticBezierTo(cx, hatY + m * 0.03f, cx - headR * 0.85f, hatY - m * 0.02f)
        close()
    }
    drawPath(crown, Brush.verticalGradient(listOf(Color(0xFF45455E), Color(0xFF2B2B42)), startY = hatY - m * 0.2f, endY = hatY))
    drawArc(color, 12f, 156f, false, Offset(cx - headR * 0.86f, hatY - m * 0.075f), Size(headR * 1.72f, m * 0.09f), style = Stroke(m * 0.034f, cap = StrokeCap.Round))
    // череп с костями (простые фигурки)
    val skullY = hatY - m * 0.115f
    for (side in listOf(-1f, 1f)) {
        drawLine(Color.White, Offset(cx - side * m * 0.055f, skullY + m * 0.045f), Offset(cx + side * m * 0.055f, skullY - m * 0.030f), strokeWidth = m * 0.020f, cap = StrokeCap.Round)
        drawCircle(Color.White, m * 0.016f, Offset(cx + side * m * 0.058f, skullY - m * 0.033f))
        drawCircle(Color.White, m * 0.016f, Offset(cx - side * m * 0.058f, skullY + m * 0.048f))
    }
    drawCircle(Color.White, m * 0.046f, Offset(cx, skullY))
    drawRoundRect(Color.White, Offset(cx - m * 0.030f, skullY + m * 0.028f), Size(m * 0.060f, m * 0.036f), CornerRadius(m * 0.012f))
    for (side in listOf(-1f, 1f)) {
        drawCircle(Color(0xFF2B2B42), m * 0.014f, Offset(cx + side * m * 0.020f, skullY - m * 0.004f))
    }
}

private fun DrawScope.drawAstronaut(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    twinkles(time, 48, 2800, m)
    val floatY = sin(time * 1.15f) * m * 0.028f
    val tilt = sin(time * 0.9f) * m * 0.012f
    val cx = center.x + tilt
    val headR = m * 0.215f
    val headCy = center.y - m * 0.15f + floatY
    val bodyTop = headCy + headR * 0.86f
    val skin = Color(0xFFFFE3C2)
    val skinDeep = Color(0xFFF5C491)
    val suit = Color(0xFFF2F6FC)
    val suitDeep = Color(0xFFB9C6DA)
    // маленькая планета сбоку
    val plX = cx - m * 0.38f
    val plY = center.y - m * 0.30f + sin(time * 1.3f) * m * 0.015f
    drawCircle(Color(0xFFFFB37A).copy(alpha = 0.25f), m * 0.085f, Offset(plX, plY))
    drawCircle(Brush.radialGradient(listOf(Color(0xFFFFD9A0), Color(0xFFF2994A)), Offset(plX - m * 0.02f, plY - m * 0.02f), m * 0.09f), m * 0.058f, Offset(plX, plY))
    drawArc(Color(0xFFFFE9C4), 15f, 150f, false, Offset(plX - m * 0.105f, plY - m * 0.030f), Size(m * 0.21f, m * 0.062f), style = Stroke(m * 0.016f, cap = StrokeCap.Round))
    // ранец
    drawRoundRect(suitDeep, Offset(cx - m * 0.27f, bodyTop - m * 0.01f), Size(m * 0.54f, m * 0.30f), CornerRadius(m * 0.06f))
    drawCircle(color, m * 0.022f, Offset(cx - m * 0.22f, bodyTop + m * 0.05f))
    // скафандр
    chibiBody(cx, bodyTop, m * 0.21f, m * 0.30f, Brush.verticalGradient(listOf(suit, suitDeep), startY = bodyTop, endY = bodyTop + m * 0.3f))
    // панель на груди с лампочками
    drawRoundRect(Color(0xFF33415C), Offset(cx - m * 0.105f, bodyTop + m * 0.075f), Size(m * 0.21f, m * 0.13f), CornerRadius(m * 0.028f))
    val lampColors = listOf(Color(0xFFFF6B81), Color(0xFFFFD60A), Color(0xFF30D158))
    for (i in 0 until 3) {
        val on = sin(time * 3.4f + i * 2.1f) > -0.2f
        glowDot(Offset(cx + (i - 1) * m * 0.058f, bodyTop + m * 0.115f), m * 0.016f, lampColors[i], alpha = if (on) 1f else 0.35f)
    }
    // полоска заряда на панели
    drawRoundRect(Color.White.copy(alpha = 0.25f), Offset(cx - m * 0.082f, bodyTop + m * 0.158f), Size(m * 0.164f, m * 0.026f), CornerRadius(m * 0.013f))
    if (fraction > 0.01f) {
        drawRoundRect(color, Offset(cx - m * 0.082f, bodyTop + m * 0.158f), Size(m * 0.164f * fraction, m * 0.026f), CornerRadius(m * 0.013f))
    }
    drawRoundRect(color, Offset(cx - m * 0.175f, bodyTop + m * 0.235f), Size(m * 0.35f, m * 0.036f), CornerRadius(m * 0.018f))
    chibiFeet(cx, bodyTop + m * 0.30f, m * 0.11f, suitDeep, m)
    // руки парят: одна машет
    val wave = sin(time * 3.6f) * 16f
    chibiArm(cx + m * 0.17f, bodyTop + m * 0.06f, m * 0.17f, -58f + wave, suit, suit, m * 0.058f)
    chibiArm(cx - m * 0.17f, bodyTop + m * 0.06f, m * 0.16f, 132f - wave * 0.5f, suit, suit, m * 0.058f)
    // лицо внутри шлема
    chibiHead(cx, headCy, headR * 0.80f, skin, skinDeep)
    drawArc(Color(0xFF6B4A2F), 180f, 180f, true, Offset(cx - headR * 0.82f, headCy - headR * 0.92f), Size(headR * 1.64f, headR * 1.05f))
    chibiFace(cx, headCy + headR * 0.14f, headR * 0.80f, time, 0.3f, happy = true)
    // стеклянный купол
    drawCircle(Color(0xFFBFE9FF).copy(alpha = 0.16f), headR * 1.08f, Offset(cx, headCy))
    drawCircle(Color.White.copy(alpha = 0.55f), headR * 1.08f, Offset(cx, headCy), style = Stroke(m * 0.014f))
    drawArc(Color.White.copy(alpha = 0.85f), 130f, 70f, false, Offset(cx - headR * 0.92f, headCy - headR * 0.92f), Size(headR * 1.84f, headR * 1.84f), style = Stroke(m * 0.026f, cap = StrokeCap.Round))
    drawCircle(Color.White.copy(alpha = 0.9f), m * 0.014f, Offset(cx - headR * 0.62f, headCy - headR * 0.66f))
    // ободок шлема
    drawArc(color, 18f, 144f, false, Offset(cx - headR * 1.06f, headCy + headR * 0.30f), Size(headR * 2.12f, headR * 1.30f), style = Stroke(m * 0.040f, cap = StrokeCap.Round))
    orbitSparkles(time, cx, center.y, m, Color(0xFFBFE9FF), 6, 2900)
}

private fun DrawScope.drawRobot(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    val bob = sin(time * 2.4f) * m * 0.010f
    val cx = center.x
    val headW = m * 0.235f
    val headH = m * 0.20f
    val headCy = center.y - m * 0.14f + bob
    val bodyTop = headCy + headH * 0.92f
    val shell = Color(0xFFE4ECF7)
    val shellDeep = Color(0xFF9FB2CC)
    val dark = Color(0xFF26304A)
    // антенна с мигающей лампочкой
    drawLine(shellDeep, Offset(cx, headCy - headH), Offset(cx + sin(time * 3f) * m * 0.014f, headCy - headH - m * 0.11f), strokeWidth = m * 0.020f, cap = StrokeCap.Round)
    val lampOn = sin(time * 4.2f) > 0f
    glowDot(Offset(cx + sin(time * 3f) * m * 0.014f, headCy - headH - m * 0.13f), m * 0.026f, color, alpha = if (lampOn) 1f else 0.45f)
    // ушки-колёсики
    for (side in listOf(-1f, 1f)) {
        drawCircle(shellDeep, m * 0.045f, Offset(cx + side * (headW + m * 0.018f), headCy))
        drawCircle(color, m * 0.022f, Offset(cx + side * (headW + m * 0.018f), headCy))
    }
    // тело
    chibiBody(cx, bodyTop, m * 0.20f, m * 0.29f, Brush.verticalGradient(listOf(shell, shellDeep), startY = bodyTop, endY = bodyTop + m * 0.29f))
    // индикатор заряда на груди
    val gaugeW = m * 0.24f
    val gaugeY = bodyTop + m * 0.085f
    drawRoundRect(dark, Offset(cx - gaugeW / 2, gaugeY), Size(gaugeW, m * 0.085f), CornerRadius(m * 0.026f))
    for (i in 0 until 5) {
        val segX = cx - gaugeW / 2 + m * 0.018f + i * (gaugeW - m * 0.036f) / 5f
        val segW = (gaugeW - m * 0.036f) / 5f - m * 0.010f
        val filled = fraction * 5f > i + 0.15f
        val segColor = if (filled) lerp(Color(0xFFFF9500), Color(0xFF30D158), i / 4f) else Color.White.copy(alpha = 0.16f)
        drawRoundRect(segColor, Offset(segX, gaugeY + m * 0.016f), Size(segW, m * 0.053f), CornerRadius(m * 0.012f))
    }
    drawPath(boltPath(Offset(cx, bodyTop + m * 0.235f), m * 0.085f), Brush.verticalGradient(listOf(Color(0xFFFFE29A), Color(0xFFFF9500)), startY = bodyTop + m * 0.19f, endY = bodyTop + m * 0.28f))
    chibiFeet(cx, bodyTop + m * 0.29f, m * 0.11f, shellDeep, m)
    // руки-сегменты машут
    for (side in listOf(-1f, 1f)) {
        val wave = sin(time * 3.2f + side * 1.8f) * 14f
        val shoulder = Offset(cx + side * m * 0.17f, bodyTop + m * 0.06f)
        val elbow = polar(shoulder, m * 0.11f, if (side > 0) -34f + wave else 214f - wave)
        val handAt = polar(elbow, m * 0.10f, if (side > 0) -78f + wave else 258f - wave)
        drawLine(shellDeep, shoulder, elbow, strokeWidth = m * 0.046f, cap = StrokeCap.Round)
        drawLine(shellDeep, elbow, handAt, strokeWidth = m * 0.040f, cap = StrokeCap.Round)
        drawCircle(shell, m * 0.038f, handAt)
        drawCircle(color, m * 0.018f, handAt)
    }
    // голова-экран
    drawRoundRect(
        Brush.verticalGradient(listOf(shell, shellDeep), startY = headCy - headH, endY = headCy + headH),
        Offset(cx - headW, headCy - headH), Size(headW * 2, headH * 2), CornerRadius(m * 0.085f),
    )
    drawRoundRect(dark, Offset(cx - headW * 0.82f, headCy - headH * 0.78f), Size(headW * 1.64f, headH * 1.56f), CornerRadius(m * 0.065f))
    // LED-глаза сердечками при высоком заряде
    val blink = blinkScale(time, 1.1f)
    for (side in listOf(-1f, 1f)) {
        val ex = cx + side * headW * 0.40f
        val ey = headCy - headH * 0.16f
        if (fraction > 0.8f) {
            drawPath(heartPath(ex, ey, m * 0.038f), Color(0xFFFF6B81))
        } else {
            drawOval(lightOf(color), Offset(ex - m * 0.026f, ey - m * 0.042f * blink), Size(m * 0.052f, m * 0.084f * blink))
            if (blink > 0.5f) drawCircle(Color.White, m * 0.011f, Offset(ex - m * 0.010f, ey - m * 0.018f))
        }
        drawOval(Color(0xFFFF9EBB).copy(alpha = 0.5f), Offset(cx + side * headW * 0.62f - m * 0.034f, headCy + headH * 0.22f), Size(m * 0.068f, m * 0.040f))
    }
    // ротик-эквалайзер
    for (i in 0 until 4) {
        val bh = m * (0.020f + 0.026f * abs(sin(time * 5f + i * 1.4f)) * (0.4f + 0.6f * fraction))
        drawRoundRect(
            lightOf(color),
            Offset(cx + (i - 1.5f) * m * 0.042f - m * 0.013f, headCy + headH * 0.42f - bh / 2),
            Size(m * 0.026f, bh), CornerRadius(m * 0.013f),
        )
    }
    orbitSparkles(time, cx, center.y, m, lightOf(color), 5, 3100)
}

private fun DrawScope.drawChef(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    val bob = sin(time * 2.3f) * m * 0.013f
    val cx = center.x
    val headR = m * 0.205f
    val headCy = center.y - m * 0.11f + bob
    val bodyTop = headCy + headR * 0.80f
    val skin = Color(0xFFFFE3C2)
    val skinDeep = Color(0xFFF5C491)
    // сердечки-пар поднимаются
    for (i in 0 until 6) {
        val p = frac(hash01(i * 7 + 11) + time * 0.13f)
        val hx = cx + (hash01(i * 13 + 6) - 0.5f) * m * 0.85f + sin(time * 2f + i * 2.2f) * m * 0.025f
        val hy = center.y + m * 0.30f - p * m * 0.82f
        val fade = sin(p * PI.toFloat()).coerceIn(0f, 1f)
        drawPath(heartPath(hx, hy, m * (0.026f + hash01(i * 17) * 0.018f)), lerp(Color(0xFFFF9EBB), color, 0.3f).copy(alpha = 0.85f * fade))
    }
    // китель
    chibiBody(cx, bodyTop, m * 0.215f, m * 0.30f, Brush.verticalGradient(listOf(Color.White, Color(0xFFDDE6F2)), startY = bodyTop, endY = bodyTop + m * 0.3f))
    for (k in 0 until 3) {
        for (side in listOf(-1f, 1f)) {
            drawCircle(Color(0xFF33415C), m * 0.014f, Offset(cx + side * m * 0.055f, bodyTop + m * (0.10f + k * 0.075f)))
        }
    }
    // шейный платок цвета акцента
    val scarf = Path().apply {
        moveTo(cx - m * 0.11f, bodyTop + m * 0.005f)
        lineTo(cx + m * 0.11f, bodyTop + m * 0.005f)
        lineTo(cx, bodyTop + m * 0.115f)
        close()
    }
    drawPath(scarf, Brush.verticalGradient(listOf(lightOf(color), color), startY = bodyTop, endY = bodyTop + m * 0.12f))
    drawCircle(deepOf(color), m * 0.024f, Offset(cx, bodyTop + m * 0.02f))
    chibiFeet(cx, bodyTop + m * 0.30f, m * 0.10f, Color(0xFF33415C), m)
    // рука с ложкой помешивает
    val stir = sin(time * 4.4f) * 12f
    val hand = chibiArm(cx + m * 0.17f, bodyTop + m * 0.07f, m * 0.16f, -24f + stir, Color.White, skin, m * 0.054f)
    val spoonTip = polar(hand, m * 0.20f, -64f + stir)
    drawLine(Color(0xFF8A5A33), hand, spoonTip, strokeWidth = m * 0.026f, cap = StrokeCap.Round)
    drawOval(
        Brush.radialGradient(listOf(Color.White, Color(0xFFB9C6DA)), spoonTip, m * 0.07f),
        Offset(spoonTip.x - m * 0.038f, spoonTip.y - m * 0.052f), Size(m * 0.076f, m * 0.104f),
    )
    drawPath(heartPath(spoonTip.x, spoonTip.y - m * 0.085f + sin(time * 4.4f) * m * 0.008f, m * 0.030f), Color(0xFFFF6B81))
    chibiArm(cx - m * 0.17f, bodyTop + m * 0.07f, m * 0.15f, 148f, Color.White, skin, m * 0.054f)
    // голова и усы
    chibiHead(cx, headCy, headR, skin, skinDeep)
    chibiFace(cx, headCy - headR * 0.06f, headR, time, 0.6f, happy = true)
    for (side in listOf(-1f, 1f)) {
        val mustache = Path().apply {
            moveTo(cx, headCy + headR * 0.34f)
            cubicTo(
                cx + side * headR * 0.42f, headCy + headR * 0.20f,
                cx + side * headR * 0.78f, headCy + headR * 0.30f,
                cx + side * headR * 0.84f, headCy + headR * 0.52f,
            )
            cubicTo(
                cx + side * headR * 0.55f, headCy + headR * 0.52f,
                cx + side * headR * 0.25f, headCy + headR * 0.50f,
                cx, headCy + headR * 0.44f,
            )
            close()
        }
        drawPath(mustache, Color(0xFF5A4030))
    }
    // поварской колпак
    val hatY = headCy - headR * 0.72f
    cloudPuff(cx, hatY - m * 0.085f, m * 0.155f, Brush.verticalGradient(listOf(Color.White, Color(0xFFDDE6F2)), startY = hatY - m * 0.24f, endY = hatY))
    drawRoundRect(
        Brush.verticalGradient(listOf(Color.White, Color(0xFFCBD8EA)), startY = hatY - m * 0.05f, endY = hatY + m * 0.05f),
        Offset(cx - headR * 0.92f, hatY - m * 0.045f), Size(headR * 1.84f, m * 0.085f), CornerRadius(m * 0.03f),
    )
    drawRoundRect(color, Offset(cx - headR * 0.92f, hatY + m * 0.022f), Size(headR * 1.84f, m * 0.026f), CornerRadius(m * 0.013f))
}

private fun DrawScope.drawVampire(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    twinkles(time, 36, 3300, m, alpha = 0.65f)
    val bob = sin(time * 1.5f) * m * 0.016f
    val cx = center.x
    val headR = m * 0.205f
    val headCy = center.y - m * 0.13f + bob
    val bodyTop = headCy + headR * 0.80f
    val skin = Color(0xFFF3E9FF)
    val skinDeep = Color(0xFFD9C6F2)
    val suit = Color(0xFF2B2B42)
    // луна сбоку
    val moonX = cx + m * 0.38f
    val moonY = center.y - m * 0.34f
    drawCircle(Color(0xFFFFE29A).copy(alpha = 0.22f), m * 0.10f, Offset(moonX, moonY))
    drawCircle(Brush.radialGradient(listOf(Color(0xFFFFF6D8), Color(0xFFF7C873)), Offset(moonX - m * 0.02f, moonY - m * 0.02f), m * 0.09f), m * 0.062f, Offset(moonX, moonY))
    drawCircle(Color(0xFFF0D9A8), m * 0.014f, Offset(moonX + m * 0.02f, moonY + m * 0.015f))
    // летучие мыши
    for (i in 0 until 3) {
        val bx = cx + sin(time * 0.7f + i * 2.2f) * m * 0.40f
        val by = center.y - m * 0.30f + cos(time * 0.9f + i * 1.7f) * m * 0.10f + i * m * 0.07f
        val flap = abs(sin(time * 9f + i * 2f)) * m * 0.035f
        val bat = Path().apply {
            moveTo(bx, by)
            quadraticBezierTo(bx - m * 0.05f, by - m * 0.045f - flap, bx - m * 0.105f, by - flap * 0.4f)
            quadraticBezierTo(bx - m * 0.065f, by + m * 0.012f, bx - m * 0.038f, by + m * 0.028f)
            quadraticBezierTo(bx - m * 0.018f, by + m * 0.008f, bx, by + m * 0.030f)
            quadraticBezierTo(bx + m * 0.018f, by + m * 0.008f, bx + m * 0.038f, by + m * 0.028f)
            quadraticBezierTo(bx + m * 0.065f, by + m * 0.012f, bx + m * 0.105f, by - flap * 0.4f)
            quadraticBezierTo(bx + m * 0.05f, by - m * 0.045f - flap, bx, by)
            close()
        }
        drawPath(bat, Color(0xFF3D3D5C).copy(alpha = 0.92f))
        drawCircle(Color(0xFFFF6B81), m * 0.006f, Offset(bx - m * 0.014f, by + m * 0.008f))
        drawCircle(Color(0xFFFF6B81), m * 0.006f, Offset(bx + m * 0.014f, by + m * 0.008f))
    }
    // плащ с высоким воротником
    val capeWave = sin(time * 2.2f) * m * 0.022f
    val cape = Path().apply {
        moveTo(cx - m * 0.15f, bodyTop - m * 0.04f)
        cubicTo(cx - m * 0.36f, bodyTop + m * 0.14f, cx - m * 0.34f + capeWave, bodyTop + m * 0.36f, cx - m * 0.22f + capeWave, bodyTop + m * 0.45f)
        lineTo(cx + m * 0.22f, bodyTop + m * 0.45f)
        cubicTo(cx + m * 0.34f, bodyTop + m * 0.32f, cx + m * 0.32f, bodyTop + m * 0.10f, cx + m * 0.15f, bodyTop - m * 0.04f)
        close()
    }
    drawPath(cape, Brush.verticalGradient(listOf(Color(0xFF8E2A3C), Color(0xFF5C1A28)), startY = bodyTop, endY = bodyTop + m * 0.45f))
    for (side in listOf(-1f, 1f)) {
        val collar = Path().apply {
            moveTo(cx + side * m * 0.07f, bodyTop + m * 0.06f)
            lineTo(cx + side * m * 0.30f, headCy - headR * 0.55f)
            lineTo(cx + side * m * 0.17f, bodyTop + m * 0.10f)
            close()
        }
        drawPath(collar, Brush.linearGradient(listOf(Color(0xFFA83448), Color(0xFF6E1F30)), Offset(cx, headCy - headR * 0.5f), Offset(cx, bodyTop + m * 0.1f)))
    }
    // костюм и манишка
    chibiBody(cx, bodyTop, m * 0.20f, m * 0.30f, Brush.verticalGradient(listOf(suit, Color(0xFF1B1B2E)), startY = bodyTop, endY = bodyTop + m * 0.3f))
    val shirt = Path().apply {
        moveTo(cx - m * 0.075f, bodyTop + m * 0.01f)
        lineTo(cx + m * 0.075f, bodyTop + m * 0.01f)
        lineTo(cx, bodyTop + m * 0.20f)
        close()
    }
    drawPath(shirt, Color.White)
    drawPath(heartPath(cx, bodyTop + m * 0.055f, m * 0.030f), lerp(Color(0xFFFF6B81), color, 0.35f))
    glowDot(Offset(cx, bodyTop + m * 0.13f), m * 0.020f, Color(0xFFFF6B81), alpha = 0.9f)
    chibiFeet(cx, bodyTop + m * 0.30f, m * 0.10f, Color(0xFF1B1B2E), m)
    chibiArm(cx + m * 0.16f, bodyTop + m * 0.06f, m * 0.16f, -34f + sin(time * 1.5f) * 7f, suit, skin, m * 0.052f)
    chibiArm(cx - m * 0.16f, bodyTop + m * 0.06f, m * 0.15f, 150f, suit, skin, m * 0.052f)
    // голова, причёска с «вдовьим пиком», клыки
    chibiHead(cx, headCy, headR, skin, skinDeep)
    val hairPath = Path().apply {
        moveTo(cx - headR * 1.0f, headCy - headR * 0.25f)
        cubicTo(cx - headR * 1.02f, headCy - headR * 1.15f, cx + headR * 1.02f, headCy - headR * 1.15f, cx + headR * 1.0f, headCy - headR * 0.25f)
        cubicTo(cx + headR * 0.55f, headCy - headR * 0.62f, cx + headR * 0.20f, headCy - headR * 0.55f, cx, headCy - headR * 0.28f)
        cubicTo(cx - headR * 0.20f, headCy - headR * 0.55f, cx - headR * 0.55f, headCy - headR * 0.62f, cx - headR * 1.0f, headCy - headR * 0.25f)
        close()
    }
    drawPath(hairPath, Brush.verticalGradient(listOf(Color(0xFF3D3D5C), Color(0xFF23233A)), startY = headCy - headR * 1.1f, endY = headCy))
    chibiFace(cx, headCy + headR * 0.14f, headR, time, 1.8f, happy = true, blush = false)
    for (side in listOf(-1f, 1f)) {
        drawOval(Color(0xFFFF9EBB).copy(alpha = 0.35f), Offset(cx + side * headR * 0.63f - headR * 0.17f, headCy + headR * 0.34f), Size(headR * 0.34f, headR * 0.19f))
        val fang = Path().apply {
            moveTo(cx + side * headR * 0.13f - headR * 0.055f, headCy + headR * 0.40f)
            lineTo(cx + side * headR * 0.13f + headR * 0.055f, headCy + headR * 0.40f)
            lineTo(cx + side * headR * 0.13f, headCy + headR * 0.60f)
            close()
        }
        drawPath(fang, Color.White)
    }
}

private fun DrawScope.drawHero(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    val bob = sin(time * 2.6f) * m * 0.020f
    val cx = center.x
    val headR = m * 0.205f
    val headCy = center.y - m * 0.14f + bob
    val bodyTop = headCy + headR * 0.80f
    val skin = Color(0xFFFFE3C2)
    val skinDeep = Color(0xFFF5C491)
    val suit = Color(0xFF2E6BE6)
    val suitDeep = Color(0xFF1E4FA8)
    // линии скорости, гуще при высоком заряде
    val lines = 6 + (fraction * 8f).roundToInt()
    for (i in 0 until lines) {
        val p = frac(hash01(i * 7 + 13) + time * (0.55f + hash01(i * 3) * 0.5f))
        val lx = hash01(i * 13 + 8) * size.width
        val ly = p * size.height
        val len = m * (0.07f + hash01(i * 17) * 0.09f)
        val fade = sin(p * PI.toFloat()).coerceIn(0f, 1f)
        drawLine(
            lightOf(color).copy(alpha = 0.55f * fade),
            Offset(lx, ly - len), Offset(lx, ly),
            strokeWidth = max(1.6f, m * 0.005f), cap = StrokeCap.Round,
        )
    }
    // плащ развевается
    val capeWave = sin(time * 3.4f) * m * 0.035f
    val cape = Path().apply {
        moveTo(cx - m * 0.14f, bodyTop)
        cubicTo(cx - m * 0.38f, bodyTop + m * 0.12f, cx - m * 0.40f + capeWave, bodyTop + m * 0.34f, cx - m * 0.26f + capeWave, bodyTop + m * 0.46f)
        quadraticBezierTo(cx, bodyTop + m * 0.40f, cx + m * 0.26f - capeWave, bodyTop + m * 0.46f)
        cubicTo(cx + m * 0.38f - capeWave, bodyTop + m * 0.30f, cx + m * 0.34f, bodyTop + m * 0.10f, cx + m * 0.14f, bodyTop)
        close()
    }
    drawPath(cape, Brush.verticalGradient(listOf(color, deepOf(color)), startY = bodyTop, endY = bodyTop + m * 0.46f))
    // костюм со звездой
    chibiBody(cx, bodyTop, m * 0.21f, m * 0.30f, Brush.verticalGradient(listOf(Color(0xFF4A86F0), suit, suitDeep), startY = bodyTop, endY = bodyTop + m * 0.3f))
    drawCircle(Color(0xFFFFE29A).copy(alpha = 0.30f + 0.35f * fraction), m * 0.085f, Offset(cx, bodyTop + m * 0.115f))
    drawPath(starPath(cx, bodyTop + m * 0.115f, m * 0.062f), Brush.verticalGradient(listOf(Color(0xFFFFF0B8), Color(0xFFF7C873)), startY = bodyTop + m * 0.05f, endY = bodyTop + m * 0.18f))
    drawRoundRect(Color(0xFFF7C873), Offset(cx - m * 0.175f, bodyTop + m * 0.225f), Size(m * 0.35f, m * 0.042f), CornerRadius(m * 0.02f))
    drawRoundRect(suitDeep, Offset(cx - m * 0.035f, bodyTop + m * 0.218f), Size(m * 0.07f, m * 0.056f), CornerRadius(m * 0.013f))
    chibiFeet(cx, bodyTop + m * 0.30f, m * 0.10f, Color(0xFFB03040), m)
    // кулак вверх — героическая поза
    val fist = chibiArm(cx + m * 0.16f, bodyTop + m * 0.05f, m * 0.19f, -72f + sin(time * 2.6f) * 6f, suit, skin, m * 0.056f)
    drawCircle(Color(0xFFB03040), m * 0.042f, fist)
    drawPath(sparklePath(fist.x + m * 0.05f, fist.y - m * 0.05f, m * 0.034f * (0.7f + 0.4f * sin(time * 5f))), Color(0xFFFFE29A))
    chibiArm(cx - m * 0.16f, bodyTop + m * 0.05f, m * 0.16f, 128f, suit, skin, m * 0.056f)
    // голова, причёска, маска
    chibiHead(cx, headCy, headR, skin, skinDeep)
    val hairPath = Path().apply {
        moveTo(cx - headR * 1.0f, headCy - headR * 0.30f)
        cubicTo(cx - headR * 1.05f, headCy - headR * 1.20f, cx - headR * 0.2f, headCy - headR * 1.28f, cx + headR * 0.25f, headCy - headR * 1.05f)
        cubicTo(cx + headR * 0.75f, headCy - headR * 1.22f, cx + headR * 1.05f, headCy - headR * 0.85f, cx + headR * 1.0f, headCy - headR * 0.30f)
        cubicTo(cx + headR * 0.55f, headCy - headR * 0.62f, cx - headR * 0.55f, headCy - headR * 0.62f, cx - headR * 1.0f, headCy - headR * 0.30f)
        close()
    }
    drawPath(hairPath, Brush.verticalGradient(listOf(Color(0xFF5A4030), Color(0xFF3A2A1E)), startY = headCy - headR * 1.25f, endY = headCy))
    // маска цвета акцента
    val mask = Path().apply {
        moveTo(cx - headR * 0.92f, headCy - headR * 0.18f)
        quadraticBezierTo(cx, headCy - headR * 0.52f, cx + headR * 0.92f, headCy - headR * 0.18f)
        quadraticBezierTo(cx + headR * 0.60f, headCy + headR * 0.30f, cx, headCy + headR * 0.16f)
        quadraticBezierTo(cx - headR * 0.60f, headCy + headR * 0.30f, cx - headR * 0.92f, headCy - headR * 0.18f)
        close()
    }
    drawPath(mask, Brush.linearGradient(listOf(lightOf(color), color, deepOf(color)), Offset(cx - headR, headCy), Offset(cx + headR, headCy)))
    val blink = blinkScale(time, 0.2f)
    for (side in listOf(-1f, 1f)) {
        val ex = cx + side * headR * 0.37f
        val eh = headR * 0.26f * blink
        drawOval(Color.White, Offset(ex - headR * 0.13f, headCy - headR * 0.06f - eh / 2), Size(headR * 0.26f, eh))
        if (blink > 0.5f) drawCircle(Color(0xFF26304A), headR * 0.055f, Offset(ex, headCy - headR * 0.06f))
        drawOval(Color(0xFFFF9EBB).copy(alpha = 0.5f), Offset(cx + side * headR * 0.63f - headR * 0.18f, headCy + headR * 0.34f), Size(headR * 0.36f, headR * 0.20f))
    }
    drawArc(
        Color(0xFF3A2E3F), 20f, 140f, false,
        Offset(cx - headR * 0.20f, headCy + headR * 0.28f), Size(headR * 0.40f, headR * 0.32f),
        style = Stroke(max(2.2f, m * 0.009f), cap = StrokeCap.Round),
    )
}

private fun DrawScope.drawPrincess(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    val bob = sin(time * 1.9f) * m * 0.013f
    val cx = center.x
    val headR = m * 0.20f
    val headCy = center.y - m * 0.15f + bob
    val bodyTop = headCy + headR * 0.80f
    val skin = Color(0xFFFFE9D6)
    val skinDeep = Color(0xFFF7CFA8)
    val hairC = Color(0xFFF2C14E)
    val gown = lerp(Color(0xFFFF9EBB), color, 0.45f)
    val gownDeep = lerp(Color(0xFFF06E9C), deepOf(color), 0.45f)
    // длинные волосы за спиной
    val hairBack = Path().apply {
        moveTo(cx - headR * 0.95f, headCy - headR * 0.5f)
        cubicTo(cx - headR * 1.45f, headCy + m * 0.10f, cx - headR * 1.30f, bodyTop + m * 0.30f, cx - headR * 1.05f, bodyTop + m * 0.40f + sin(time * 2.2f) * m * 0.012f)
        quadraticBezierTo(cx, bodyTop + m * 0.30f, cx + headR * 1.05f, bodyTop + m * 0.40f - sin(time * 2.2f) * m * 0.012f)
        cubicTo(cx + headR * 1.30f, headCy + m * 0.10f, cx + headR * 1.45f, headCy - headR * 0.5f, cx + headR * 0.95f, headCy - headR * 0.5f)
        quadraticBezierTo(cx, headCy - headR * 1.25f, cx - headR * 0.95f, headCy - headR * 0.5f)
        close()
    }
    drawPath(hairBack, Brush.verticalGradient(listOf(Color(0xFFFFD97A), hairC, Color(0xFFD99A3D)), startY = headCy - headR, endY = bodyTop + m * 0.4f))
    // пышное платье
    val gownPath = Path().apply {
        moveTo(cx - m * 0.11f, bodyTop)
        quadraticBezierTo(cx, bodyTop - m * 0.03f, cx + m * 0.11f, bodyTop)
        cubicTo(cx + m * 0.20f, bodyTop + m * 0.16f, cx + m * 0.30f, bodyTop + m * 0.30f, cx + m * 0.31f, bodyTop + m * 0.40f)
        quadraticBezierTo(cx, bodyTop + m * 0.46f, cx - m * 0.31f, bodyTop + m * 0.40f)
        cubicTo(cx - m * 0.30f, bodyTop + m * 0.30f, cx - m * 0.20f, bodyTop + m * 0.16f, cx - m * 0.11f, bodyTop)
        close()
    }
    drawPath(gownPath, Brush.verticalGradient(listOf(lightOf(gown), gown, gownDeep), startY = bodyTop, endY = bodyTop + m * 0.42f))
    drawArc(Color.White.copy(alpha = 0.65f), 18f, 144f, false, Offset(cx - m * 0.29f, bodyTop + m * 0.24f), Size(m * 0.58f, m * 0.20f), style = Stroke(m * 0.026f, cap = StrokeCap.Round))
    for (i in 0 until 5) {
        val sx = cx + (i - 2) * m * 0.11f
        val sy = bodyTop + m * (0.30f + abs(i - 2) * 0.018f)
        drawPath(sparklePath(sx, sy, m * 0.024f * (0.7f + 0.4f * sin(time * 3f + i * 1.6f))), Color.White.copy(alpha = 0.9f))
    }
    drawPath(heartPath(cx, bodyTop + m * 0.085f, m * 0.038f), Color(0xFFFF6B81))
    // рука с волшебной палочкой
    val hand = chibiArm(cx + m * 0.13f, bodyTop + m * 0.05f, m * 0.17f, -40f + sin(time * 2.4f) * 9f, skin, skin, m * 0.046f)
    val wandTip = polar(hand, m * 0.19f, -66f + sin(time * 2.4f) * 9f)
    drawLine(Color(0xFFF7C873), hand, wandTip, strokeWidth = m * 0.020f, cap = StrokeCap.Round)
    glowDot(wandTip, m * 0.020f, Color(0xFFFFE29A))
    drawPath(starPath(wandTip.x, wandTip.y, m * 0.052f), Brush.verticalGradient(listOf(Color(0xFFFFF0B8), Color(0xFFF7C873)), startY = wandTip.y - m * 0.05f, endY = wandTip.y + m * 0.05f))
    for (i in 0 until 8) {
        val p = frac(time * 0.35f + i / 8f)
        val sx = wandTip.x + sin(i * 2.6f + time * 2f) * m * 0.07f * p
        val sy = wandTip.y + p * m * 0.22f
        drawPath(sparklePath(sx, sy, m * 0.020f * (1f - p * 0.5f)), Color(0xFFFFE29A).copy(alpha = (1f - p) * 0.9f))
    }
    chibiArm(cx - m * 0.13f, bodyTop + m * 0.05f, m * 0.15f, 138f, skin, skin, m * 0.046f)
    // голова и чёлка
    chibiHead(cx, headCy, headR, skin, skinDeep)
    drawArc(hairC, 178f, 184f, true, Offset(cx - headR * 1.04f, headCy - headR * 1.14f), Size(headR * 2.08f, headR * 1.35f))
    for (side in listOf(-1f, 1f)) {
        drawCircle(Color(0xFFFF9EBB), m * 0.024f, Offset(cx + side * headR * 0.92f, headCy + headR * 0.05f))
        drawCircle(Color(0xFFFFE29A), m * 0.011f, Offset(cx + side * headR * 0.92f, headCy + headR * 0.05f))
    }
    chibiFace(cx, headCy + headR * 0.20f, headR, time, 1.4f, happy = true)
    // корона
    val crownY = headCy - headR * 1.02f
    val crown = Path().apply {
        moveTo(cx - m * 0.085f, crownY)
        lineTo(cx - m * 0.095f, crownY - m * 0.085f)
        lineTo(cx - m * 0.045f, crownY - m * 0.038f)
        lineTo(cx, crownY - m * 0.105f)
        lineTo(cx + m * 0.045f, crownY - m * 0.038f)
        lineTo(cx + m * 0.095f, crownY - m * 0.085f)
        lineTo(cx + m * 0.085f, crownY)
        quadraticBezierTo(cx, crownY + m * 0.022f, cx - m * 0.085f, crownY)
        close()
    }
    drawPath(crown, Brush.verticalGradient(listOf(Color(0xFFFFF0B8), Color(0xFFF0A83D)), startY = crownY - m * 0.11f, endY = crownY))
    for (i in 0 until 3) {
        glowDot(Offset(cx + (i - 1) * m * 0.048f, crownY - m * 0.028f), m * 0.013f, lerp(Color(0xFFFF6B81), color, 0.4f))
    }
    orbitSparkles(time, cx, center.y - m * 0.04f, m, Color(0xFFFFC7DD), 6, 3500)
}

private fun DrawScope.drawFairy(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    val bob = sin(time * 2.8f) * m * 0.024f
    val cx = center.x
    val headR = m * 0.19f
    val headCy = center.y - m * 0.14f + bob
    val bodyTop = headCy + headR * 0.80f
    val skin = Color(0xFFFFE9D6)
    val skinDeep = Color(0xFFF7CFA8)
    val dress = lerp(Color(0xFF7FE0C3), color, 0.4f)
    val dressDeep = lerp(Color(0xFF3DBE96), deepOf(color), 0.4f)
    // крылья машут
    val flap = 0.55f + 0.45f * sin(time * 11f)
    for (side in listOf(-1f, 1f)) {
        for (k in 0 until 2) {
            val wingLen = m * (0.34f - k * 0.09f) * flap
            val wingY = bodyTop + m * (0.02f + k * 0.11f)
            val wing = Path().apply {
                moveTo(cx + side * m * 0.05f, wingY)
                cubicTo(
                    cx + side * wingLen * 0.55f, wingY - m * (0.20f - k * 0.07f),
                    cx + side * wingLen, wingY - m * (0.10f - k * 0.05f),
                    cx + side * wingLen * 0.92f, wingY + m * 0.03f,
                )
                cubicTo(
                    cx + side * wingLen * 0.55f, wingY + m * 0.09f,
                    cx + side * m * 0.10f, wingY + m * 0.07f,
                    cx + side * m * 0.05f, wingY,
                )
                close()
            }
            drawPath(wing, Color(0xFFBFE9FF).copy(alpha = 0.34f - k * 0.08f))
            drawPath(wing, Color.White.copy(alpha = 0.35f))
            drawLine(
                Color.White.copy(alpha = 0.55f),
                Offset(cx + side * m * 0.05f, wingY),
                Offset(cx + side * wingLen * 0.88f, wingY - m * (0.06f - k * 0.03f)),
                strokeWidth = max(1.4f, m * 0.004f), cap = StrokeCap.Round,
            )
        }
    }
    // платье-лепесток
    val dressPath = Path().apply {
        moveTo(cx - m * 0.10f, bodyTop)
        quadraticBezierTo(cx, bodyTop - m * 0.03f, cx + m * 0.10f, bodyTop)
        cubicTo(cx + m * 0.17f, bodyTop + m * 0.14f, cx + m * 0.20f, bodyTop + m * 0.24f, cx + m * 0.16f, bodyTop + m * 0.32f)
        quadraticBezierTo(cx + m * 0.07f, bodyTop + m * 0.26f, cx, bodyTop + m * 0.34f)
        quadraticBezierTo(cx - m * 0.07f, bodyTop + m * 0.26f, cx - m * 0.16f, bodyTop + m * 0.32f)
        cubicTo(cx - m * 0.20f, bodyTop + m * 0.24f, cx - m * 0.17f, bodyTop + m * 0.14f, cx - m * 0.10f, bodyTop)
        close()
    }
    drawPath(dressPath, Brush.verticalGradient(listOf(lightOf(dress), dress, dressDeep), startY = bodyTop, endY = bodyTop + m * 0.34f))
    // ножки с туфельками
    for (side in listOf(-1f, 1f)) {
        val kick = sin(time * 3.4f + side * 1.8f) * m * 0.018f
        drawLine(skin, Offset(cx + side * m * 0.07f, bodyTop + m * 0.28f), Offset(cx + side * m * 0.09f + kick, bodyTop + m * 0.40f), strokeWidth = m * 0.042f, cap = StrokeCap.Round)
        drawCircle(dressDeep, m * 0.030f, Offset(cx + side * m * 0.09f + kick, bodyTop + m * 0.415f))
        drawCircle(Color.White.copy(alpha = 0.8f), m * 0.012f, Offset(cx + side * m * 0.09f + kick - m * 0.01f, bodyTop + m * 0.405f))
    }
    // палочка и пыльца, гуще при высоком заряде
    val hand = chibiArm(cx + m * 0.12f, bodyTop + m * 0.05f, m * 0.16f, -44f + sin(time * 3f) * 10f, skin, skin, m * 0.044f)
    val wandTip = polar(hand, m * 0.17f, -70f + sin(time * 3f) * 10f)
    drawLine(Color(0xFF8A5A33), hand, wandTip, strokeWidth = m * 0.018f, cap = StrokeCap.Round)
    glowDot(wandTip, m * (0.020f + 0.014f * fraction), Color(0xFFFFE29A))
    drawPath(starPath(wandTip.x, wandTip.y, m * 0.046f), Color(0xFFFFE29A))
    val dust = 6 + (fraction * 12f).roundToInt()
    for (i in 0 until dust) {
        val p = frac(time * 0.30f + i / dust.toFloat())
        val sx = wandTip.x + sin(i * 2.9f + time * 2.4f) * m * 0.13f * p
        val sy = wandTip.y + p * m * 0.34f
        val fade = (1f - p) * 0.95f
        if (i % 3 == 0) {
            drawPath(sparklePath(sx, sy, m * 0.022f * (1f - p * 0.4f)), Color(0xFFFFE29A).copy(alpha = fade))
        } else {
            drawCircle(lightOf(color).copy(alpha = fade), m * 0.008f, Offset(sx, sy))
        }
    }
    chibiArm(cx - m * 0.12f, bodyTop + m * 0.05f, m * 0.14f, 142f, skin, skin, m * 0.044f)
    // голова, пучок, венок
    chibiHead(cx, headCy, headR, skin, skinDeep)
    drawArc(Color(0xFFB5651D), 176f, 188f, true, Offset(cx - headR * 1.04f, headCy - headR * 1.14f), Size(headR * 2.08f, headR * 1.32f))
    drawCircle(Color(0xFFB5651D), headR * 0.36f, Offset(cx + headR * 0.30f, headCy - headR * 1.05f))
    drawPath(heartPath(cx + headR * 0.30f, headCy - headR * 1.05f, m * 0.026f), Color(0xFFFF9EBB))
    for (i in 0 until 5) {
        val a = 200f + i * 35f
        val fp = polar(Offset(cx, headCy - headR * 0.18f), headR * 0.98f, a)
        drawCircle(Color(0xFFFFC7DD), m * 0.020f, fp)
        drawCircle(Color(0xFFFFE29A), m * 0.009f, fp)
    }
    chibiFace(cx, headCy + headR * 0.20f, headR, time, 0.5f, happy = true)
    orbitSparkles(time, cx, center.y - m * 0.03f, m, Color(0xFFFFE29A), 6, 3700)
}

private fun DrawScope.drawElf(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    val bob = sin(time * 1.8f) * m * 0.013f
    val cx = center.x
    val headR = m * 0.20f
    val headCy = center.y - m * 0.13f + bob
    val bodyTop = headCy + headR * 0.80f
    val skin = Color(0xFFFFE9D6)
    val skinDeep = Color(0xFFF7CFA8)
    val cloak = Color(0xFF3E8E5A)
    val cloakDeep = Color(0xFF2A6B42)
    val hairC = Color(0xFFE8E4D8)
    // листики кружат
    for (i in 0 until 9) {
        val p = frac(hash01(i * 7 + 15) + time * 0.08f)
        val lx = cx + (hash01(i * 13 + 3) - 0.5f) * m * 0.95f + sin(time * 1.6f + i * 2.1f) * m * 0.045f
        val ly = center.y - m * 0.42f + p * m * 0.88f
        val fade = sin(p * PI.toFloat()).coerceIn(0f, 1f)
        val s = m * (0.024f + hash01(i * 17) * 0.016f)
        val a = time * 2f + i * 1.9f
        val leaf = Path().apply {
            moveTo(lx, ly - s)
            quadraticBezierTo(lx + s * 0.9f * cos(a), ly, lx, ly + s)
            quadraticBezierTo(lx - s * 0.9f * cos(a), ly, lx, ly - s)
            close()
        }
        drawPath(leaf, lerp(Color(0xFF7FE0A3), color, 0.25f).copy(alpha = 0.9f * fade))
    }
    // лук за плечом
    val bowCx = cx - m * 0.30f
    val bowCy = bodyTop + m * 0.10f
    drawArc(Color(0xFF8A5A33), 115f, 130f, false, Offset(bowCx - m * 0.16f, bowCy - m * 0.24f), Size(m * 0.32f, m * 0.48f), style = Stroke(m * 0.026f, cap = StrokeCap.Round))
    drawLine(
        Color.White.copy(alpha = 0.8f),
        polar(Offset(bowCx, bowCy), m * 0.24f, 115f + 65f - 65f),
        Offset(bowCx - m * 0.115f, bowCy + m * 0.205f),
        strokeWidth = max(1.3f, m * 0.0035f), cap = StrokeCap.Round,
    )
    // плащ и туника
    val capeWave = sin(time * 2.4f) * m * 0.018f
    val cape = Path().apply {
        moveTo(cx - m * 0.14f, bodyTop)
        cubicTo(cx - m * 0.33f, bodyTop + m * 0.16f, cx - m * 0.30f + capeWave, bodyTop + m * 0.36f, cx - m * 0.19f + capeWave, bodyTop + m * 0.44f)
        lineTo(cx + m * 0.19f, bodyTop + m * 0.44f)
        cubicTo(cx + m * 0.30f, bodyTop + m * 0.30f, cx + m * 0.28f, bodyTop + m * 0.10f, cx + m * 0.14f, bodyTop)
        close()
    }
    drawPath(cape, Brush.verticalGradient(listOf(cloak, cloakDeep), startY = bodyTop, endY = bodyTop + m * 0.44f))
    chibiBody(cx, bodyTop, m * 0.20f, m * 0.30f, Brush.verticalGradient(listOf(Color(0xFF7A5A38), Color(0xFF5A4030)), startY = bodyTop, endY = bodyTop + m * 0.3f))
    drawRoundRect(Color(0xFF3A2A1E), Offset(cx - m * 0.17f, bodyTop + m * 0.20f), Size(m * 0.34f, m * 0.040f), CornerRadius(m * 0.02f))
    drawPath(heartPath(cx, bodyTop + m * 0.22f, m * 0.028f), Color(0xFF7FE0A3))
    // застёжка-листик цвета акцента
    drawCircle(color, m * 0.032f, Offset(cx, bodyTop + m * 0.035f))
    drawPath(sparklePath(cx, bodyTop + m * 0.035f, m * 0.026f), Color.White.copy(alpha = 0.9f))
    chibiFeet(cx, bodyTop + m * 0.30f, m * 0.10f, Color(0xFF5A4030), m)
    chibiArm(cx + m * 0.16f, bodyTop + m * 0.06f, m * 0.16f, -20f + sin(time * 1.8f) * 7f, cloak, skin, m * 0.052f)
    chibiArm(cx - m * 0.16f, bodyTop + m * 0.06f, m * 0.15f, 152f, cloak, skin, m * 0.052f)
    // длинные уши
    for (side in listOf(-1f, 1f)) {
        val ear = Path().apply {
            moveTo(cx + side * headR * 0.80f, headCy - headR * 0.28f)
            quadraticBezierTo(cx + side * headR * 1.85f, headCy - headR * 0.85f, cx + side * headR * 2.0f, headCy - headR * 0.95f)
            quadraticBezierTo(cx + side * headR * 1.35f, headCy - headR * 0.05f, cx + side * headR * 0.85f, headCy + headR * 0.28f)
            close()
        }
        drawPath(ear, Brush.linearGradient(listOf(Color(0xFFFFE9D6), skinDeep), Offset(cx, headCy - headR), Offset(cx, headCy + headR * 0.3f)))
        drawCircle(Color(0xFFF7C873), m * 0.014f, Offset(cx + side * headR * 1.55f, headCy - headR * 0.62f))
    }
    // голова и серебристые волосы
    chibiHead(cx, headCy, headR, skin, skinDeep)
    val hairPath = Path().apply {
        moveTo(cx - headR * 1.0f, headCy - headR * 0.15f)
        cubicTo(cx - headR * 1.08f, headCy - headR * 1.25f, cx + headR * 1.08f, headCy - headR * 1.25f, cx + headR * 1.0f, headCy - headR * 0.15f)
        cubicTo(cx + headR * 0.60f, headCy - headR * 0.58f, cx + headR * 0.25f, headCy - headR * 0.42f, cx, headCy - headR * 0.58f)
        cubicTo(cx - headR * 0.25f, headCy - headR * 0.42f, cx - headR * 0.60f, headCy - headR * 0.58f, cx - headR * 1.0f, headCy - headR * 0.15f)
        close()
    }
    drawPath(hairPath, Brush.verticalGradient(listOf(Color.White, hairC, Color(0xFFC9C2AE)), startY = headCy - headR * 1.2f, endY = headCy))
    // капюшон поверх
    drawArc(cloak, 172f, 196f, false, Offset(cx - headR * 1.18f, headCy - headR * 1.28f), Size(headR * 2.36f, headR * 2.10f), style = Stroke(m * 0.052f, cap = StrokeCap.Round))
    drawPath(sparklePath(cx, headCy - headR * 1.28f, m * 0.030f), Color(0xFF7FE0A3))
    chibiFace(cx, headCy + headR * 0.18f, headR, time, 1.0f)
}

private fun DrawScope.drawDragon(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    val bob = sin(time * 2.2f) * m * 0.020f
    val cx = center.x - m * 0.05f
    val headR = m * 0.21f
    val headCy = center.y - m * 0.15f + bob
    val bodyTop = headCy + headR * 0.82f
    val scale = lerp(Color(0xFF4ECB8F), color, 0.35f)
    val scaleDeep = lerp(Color(0xFF2E9E6B), deepOf(color), 0.35f)
    val belly = Color(0xFFFFF0C9)
    // крылья машут
    val flap = 0.6f + 0.4f * sin(time * 7.5f)
    for (side in listOf(-1f, 1f)) {
        val wingLen = m * 0.34f * flap
        val wingY = bodyTop + m * 0.03f
        val wing = Path().apply {
            moveTo(cx + side * m * 0.10f, wingY)
            cubicTo(cx + side * wingLen * 0.6f, wingY - m * 0.24f, cx + side * wingLen, wingY - m * 0.16f, cx + side * wingLen * 1.02f, wingY - m * 0.02f)
            quadraticBezierTo(cx + side * wingLen * 0.78f, wingY + m * 0.02f, cx + side * wingLen * 0.72f, wingY + m * 0.10f)
            quadraticBezierTo(cx + side * wingLen * 0.48f, wingY + m * 0.05f, cx + side * wingLen * 0.40f, wingY + m * 0.14f)
            quadraticBezierTo(cx + side * m * 0.16f, wingY + m * 0.10f, cx + side * m * 0.10f, wingY)
            close()
        }
        drawPath(wing, Brush.linearGradient(listOf(lightOf(scale), scaleDeep), Offset(cx, wingY - m * 0.24f), Offset(cx, wingY + m * 0.14f)))
        drawLine(scaleDeep.copy(alpha = 0.6f), Offset(cx + side * m * 0.10f, wingY), Offset(cx + side * wingLen * 0.95f, wingY - m * 0.05f), strokeWidth = m * 0.014f, cap = StrokeCap.Round)
    }
    // хвост с сердечком на конце
    val tailWave = sin(time * 3f) * m * 0.025f
    val tail = Path().apply {
        moveTo(cx - m * 0.14f, bodyTop + m * 0.26f)
        cubicTo(cx - m * 0.36f, bodyTop + m * 0.30f, cx - m * 0.42f, bodyTop + m * 0.14f + tailWave, cx - m * 0.38f, bodyTop + m * 0.02f + tailWave)
        cubicTo(cx - m * 0.30f, bodyTop + m * 0.12f + tailWave, cx - m * 0.24f, bodyTop + m * 0.20f, cx - m * 0.10f, bodyTop + m * 0.20f)
        close()
    }
    drawPath(tail, Brush.verticalGradient(listOf(scale, scaleDeep), startY = bodyTop, endY = bodyTop + m * 0.3f))
    drawPath(heartPath(cx - m * 0.38f, bodyTop - m * 0.015f + tailWave, m * 0.042f), lerp(Color(0xFFFF9EBB), color, 0.3f))
    // тело и животик
    chibiBody(cx, bodyTop, m * 0.21f, m * 0.30f, Brush.verticalGradient(listOf(lightOf(scale), scale, scaleDeep), startY = bodyTop, endY = bodyTop + m * 0.3f))
    drawOval(belly, Offset(cx - m * 0.105f, bodyTop + m * 0.07f), Size(m * 0.21f, m * 0.22f))
    for (k in 0 until 3) {
        drawArc(Color(0xFFE8C98A), 20f, 140f, false, Offset(cx - m * 0.085f, bodyTop + m * (0.10f + k * 0.065f)), Size(m * 0.17f, m * 0.07f), style = Stroke(m * 0.014f, cap = StrokeCap.Round))
    }
    chibiFeet(cx, bodyTop + m * 0.30f, m * 0.11f, scaleDeep, m)
    chibiArm(cx + m * 0.17f, bodyTop + m * 0.07f, m * 0.14f, -16f + sin(time * 2.2f) * 8f, scale, scale, m * 0.052f)
    chibiArm(cx - m * 0.17f, bodyTop + m * 0.07f, m * 0.13f, 150f, scale, scale, m * 0.052f)
    // голова, рожки, ушки-плавники
    for (side in listOf(-1f, 1f)) {
        val horn = Path().apply {
            moveTo(cx + side * headR * 0.52f, headCy - headR * 0.82f)
            quadraticBezierTo(cx + side * headR * 0.72f, headCy - headR * 1.38f, cx + side * headR * 0.88f, headCy - headR * 1.48f)
            quadraticBezierTo(cx + side * headR * 0.95f, headCy - headR * 1.02f, cx + side * headR * 0.86f, headCy - headR * 0.72f)
            close()
        }
        drawPath(horn, Brush.verticalGradient(listOf(Color(0xFFFFF0C9), Color(0xFFF0C46B)), startY = headCy - headR * 1.5f, endY = headCy - headR * 0.7f))
        val fin = Path().apply {
            moveTo(cx + side * headR * 0.88f, headCy - headR * 0.30f)
            quadraticBezierTo(cx + side * headR * 1.45f, headCy - headR * 0.55f, cx + side * headR * 1.42f, headCy - headR * 0.05f)
            quadraticBezierTo(cx + side * headR * 1.15f, headCy + headR * 0.18f, cx + side * headR * 0.88f, headCy + headR * 0.22f)
            close()
        }
        drawPath(fin, lightOf(scale).copy(alpha = 0.9f))
    }
    chibiHead(cx, headCy, headR, scale, scaleDeep)
    // мордочка
    drawOval(belly, Offset(cx - headR * 0.52f, headCy + headR * 0.28f), Size(headR * 1.04f, headR * 0.62f))
    for (side in listOf(-1f, 1f)) {
        drawCircle(scaleDeep, m * 0.011f, Offset(cx + side * headR * 0.20f, headCy + headR * 0.44f))
    }
    chibiFace(cx, headCy - headR * 0.08f, headR, time, 0.8f, happy = true)
    // маленький клык
    val fang = Path().apply {
        moveTo(cx + headR * 0.16f, headCy + headR * 0.52f)
        lineTo(cx + headR * 0.28f, headCy + headR * 0.52f)
        lineTo(cx + headR * 0.22f, headCy + headR * 0.70f)
        close()
    }
    drawPath(fang, Color.White)
    // огненные пуфы, больше при высоком заряде
    for (i in 0 until 5) {
        val p = frac(time * 0.42f + i / 5f)
        val fx = cx + headR * 0.55f + p * m * (0.20f + 0.16f * fraction)
        val fy = headCy + headR * 0.55f - p * m * 0.10f + sin(time * 6f + i * 2f) * m * 0.012f
        val fr = m * (0.020f + p * 0.045f) * (0.65f + 0.6f * fraction)
        val fade = (1f - p) * 0.95f
        drawCircle(Color(0xFFFF7A1A).copy(alpha = 0.35f * fade), fr * 1.7f, Offset(fx, fy))
        drawCircle(lerp(Color(0xFFFF9500), Color(0xFFFFD60A), p).copy(alpha = fade), fr, Offset(fx, fy))
        drawCircle(Color(0xFFFFF6D8).copy(alpha = 0.8f * fade), fr * 0.45f, Offset(fx, fy))
    }
    orbitSparkles(time, cx, center.y - m * 0.03f, m, Color(0xFFFFD60A), 5, 3900)
}

private fun DrawScope.drawUnicorn(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    val gallop = abs(sin(time * 3.4f))
    val bob = -gallop * m * 0.030f
    val cx = center.x
    val headR = m * 0.205f
    val headCy = center.y - m * 0.14f + bob
    val bodyTop = headCy + headR * 0.82f
    val white = Color(0xFFFFFBF5)
    val whiteDeep = Color(0xFFE8DFF2)
    val rainbow = listOf(
        Color(0xFFFF6B81), Color(0xFFFFA94D), Color(0xFFFFD60A),
        Color(0xFF51CF66), Color(0xFF4DABF7), Color(0xFF9775FA),
    )
    // радужный хвост
    for (k in 0 until 4) {
        val sway = sin(time * 3.4f + k * 0.8f) * m * 0.022f
        val strand = Path().apply {
            moveTo(cx - m * 0.15f, bodyTop + m * 0.20f + k * m * 0.02f)
            cubicTo(
                cx - m * 0.36f, bodyTop + m * 0.16f + k * m * 0.035f,
                cx - m * 0.42f + sway, bodyTop + m * 0.34f,
                cx - m * 0.36f + sway, bodyTop + m * 0.46f,
            )
            cubicTo(
                cx - m * 0.28f + sway, bodyTop + m * 0.34f,
                cx - m * 0.22f, bodyTop + m * 0.28f + k * m * 0.02f,
                cx - m * 0.12f, bodyTop + m * 0.26f + k * m * 0.02f,
            )
            close()
        }
        drawPath(strand, rainbow[k % rainbow.size].copy(alpha = 0.92f))
    }
    // тело
    chibiBody(cx, bodyTop, m * 0.205f, m * 0.29f, Brush.verticalGradient(listOf(white, whiteDeep), startY = bodyTop, endY = bodyTop + m * 0.29f))
    drawPath(heartPath(cx, bodyTop + m * 0.13f, m * 0.045f), lerp(Color(0xFFFF9EBB), color, 0.4f))
    drawPath(sparklePath(cx - m * 0.09f, bodyTop + m * 0.22f, m * 0.026f), Color(0xFFFFD60A))
    drawPath(sparklePath(cx + m * 0.09f, bodyTop + m * 0.22f, m * 0.026f), Color(0xFF4DABF7))
    // ножки в галопе
    for (side in listOf(-1f, 1f)) {
        val kick = sin(time * 6.8f + side * 1.7f) * m * 0.028f
        drawLine(white, Offset(cx + side * m * 0.10f, bodyTop + m * 0.25f), Offset(cx + side * m * 0.12f + kick, bodyTop + m * 0.37f), strokeWidth = m * 0.052f, cap = StrokeCap.Round)
        drawOval(lerp(Color(0xFFFFC7DD), color, 0.35f), Offset(cx + side * m * 0.12f + kick - m * 0.042f, bodyTop + m * 0.355f), Size(m * 0.088f, m * 0.046f))
    }
    chibiArm(cx + m * 0.17f, bodyTop + m * 0.07f, m * 0.14f, -14f + sin(time * 3.4f) * 10f, white, white, m * 0.052f)
    chibiArm(cx - m * 0.17f, bodyTop + m * 0.07f, m * 0.13f, 152f, white, white, m * 0.052f)
    // ушки
    for (side in listOf(-1f, 1f)) {
        val ear = Path().apply {
            moveTo(cx + side * headR * 0.78f, headCy - headR * 0.55f)
            lineTo(cx + side * headR * 0.92f, headCy - headR * 1.30f)
            lineTo(cx + side * headR * 0.30f, headCy - headR * 0.92f)
            close()
        }
        drawPath(ear, Brush.verticalGradient(listOf(white, whiteDeep), startY = headCy - headR * 1.3f, endY = headCy - headR * 0.5f))
        val inner = Path().apply {
            moveTo(cx + side * headR * 0.70f, headCy - headR * 0.68f)
            lineTo(cx + side * headR * 0.80f, headCy - headR * 1.10f)
            lineTo(cx + side * headR * 0.44f, headCy - headR * 0.88f)
            close()
        }
        drawPath(inner, Color(0xFFFFC7DD))
    }
    // радужная грива прядями
    for (k in 0 until 5) {
        val sway = sin(time * 3.4f + k * 0.7f) * m * 0.014f
        val lockX = cx - headR * 0.85f + k * headR * 0.42f
        val lock = Path().apply {
            moveTo(lockX - headR * 0.24f, headCy - headR * 0.72f)
            cubicTo(lockX - headR * 0.30f + sway, headCy - headR * 1.28f, lockX + headR * 0.30f + sway, headCy - headR * 1.28f, lockX + headR * 0.24f, headCy - headR * 0.72f)
            quadraticBezierTo(lockX, headCy - headR * 0.52f, lockX - headR * 0.24f, headCy - headR * 0.72f)
            close()
        }
        drawPath(lock, rainbow[k % rainbow.size].copy(alpha = 0.95f))
    }
    // голова и мордочка
    chibiHead(cx, headCy, headR, white, whiteDeep)
    drawOval(Color(0xFFFFE9F2), Offset(cx - headR * 0.50f, headCy + headR * 0.30f), Size(headR * 1.0f, headR * 0.58f))
    for (side in listOf(-1f, 1f)) {
        drawCircle(Color(0xFFF0A8C0), m * 0.012f, Offset(cx + side * headR * 0.18f, headCy + headR * 0.50f))
    }
    chibiFace(cx, headCy - headR * 0.06f, headR, time, 0.4f, happy = true)
    // рог с блёстками
    val hornBaseY = headCy - headR * 0.88f
    val hornTip = Offset(cx + m * 0.015f, headCy - m * 0.42f)
    val horn = Path().apply {
        moveTo(cx - m * 0.045f, hornBaseY)
        quadraticBezierTo(cx - m * 0.01f, headCy - m * 0.30f, hornTip.x, hornTip.y)
        quadraticBezierTo(cx + m * 0.045f, headCy - m * 0.28f, cx + m * 0.05f, hornBaseY)
        quadraticBezierTo(cx, hornBaseY + m * 0.03f, cx - m * 0.045f, hornBaseY)
        close()
    }
    drawPath(horn, Brush.linearGradient(listOf(Color(0xFFFFF0B8), Color(0xFFF7C873), Color(0xFFF0A83D)), Offset(cx - m * 0.05f, hornBaseY), Offset(cx + m * 0.05f, hornBaseY)))
    for (k in 0 until 3) {
        val hy = hornBaseY - m * (0.05f + k * 0.065f)
        drawLine(Color(0xFFD99A3D).copy(alpha = 0.8f), Offset(cx - m * (0.040f - k * 0.009f), hy), Offset(cx + m * (0.042f - k * 0.009f), hy - m * 0.018f), strokeWidth = m * 0.012f, cap = StrokeCap.Round)
    }
    glowDot(hornTip, m * (0.016f + 0.010f * fraction), Color(0xFFFFE29A))
    // радужные искры вокруг
    for (i in 0 until 10) {
        val a = time * 0.6f + i * (2f * PI.toFloat() / 10f)
        val sx = cx + cos(a) * m * 0.43f
        val sy = center.y - m * 0.03f + sin(a) * m * 0.37f
        val tw = 0.4f + 0.6f * abs(sin(time * 3f + i * 1.7f))
        drawPath(sparklePath(sx, sy, m * 0.028f * tw), rainbow[i % rainbow.size].copy(alpha = 0.9f * tw))
    }
}

private fun DrawScope.drawPanda(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    val munch = sin(time * 3.6f) * m * 0.008f
    val bob = sin(time * 1.8f) * m * 0.011f
    val cx = center.x
    val headR = m * 0.215f
    val headCy = center.y - m * 0.13f + bob
    val bodyTop = headCy + headR * 0.82f
    val white = Color(0xFFFFFBF5)
    val whiteDeep = Color(0xFFE3E0D8)
    val dark = Color(0xFF33333F)
    // листики бамбука падают
    for (i in 0 until 8) {
        val p = frac(hash01(i * 7 + 17) + time * 0.07f)
        val lx = cx + (hash01(i * 13 + 5) - 0.5f) * m * 0.95f + sin(time * 1.5f + i * 2.2f) * m * 0.04f
        val ly = center.y - m * 0.42f + p * m * 0.88f
        val fade = sin(p * PI.toFloat()).coerceIn(0f, 1f)
        val s = m * (0.026f + hash01(i * 17) * 0.014f)
        val a = time * 2.2f + i * 1.8f
        val leaf = Path().apply {
            moveTo(lx, ly - s)
            quadraticBezierTo(lx + s * 0.85f * cos(a), ly, lx, ly + s)
            quadraticBezierTo(lx - s * 0.85f * cos(a), ly, lx, ly - s)
            close()
        }
        drawPath(leaf, Color(0xFF51CF66).copy(alpha = 0.9f * fade))
    }
    // тело с чёрными лапками
    chibiBody(cx, bodyTop, m * 0.22f, m * 0.29f, Brush.verticalGradient(listOf(white, whiteDeep), startY = bodyTop, endY = bodyTop + m * 0.29f))
    drawOval(white, Offset(cx - m * 0.115f, bodyTop + m * 0.06f), Size(m * 0.23f, m * 0.21f))
    drawPath(heartPath(cx, bodyTop + m * 0.145f, m * 0.040f), lerp(Color(0xFF51CF66), color, 0.35f))
    for (side in listOf(-1f, 1f)) {
        drawOval(dark, Offset(cx + side * m * 0.13f - m * 0.055f, bodyTop + m * 0.265f), Size(m * 0.11f, m * 0.06f))
        drawOval(Color(0xFFFFC7DD).copy(alpha = 0.85f), Offset(cx + side * m * 0.13f - m * 0.026f, bodyTop + m * 0.285f), Size(m * 0.052f, m * 0.034f))
    }
    // стебель бамбука в лапках
    val stalkX = cx + m * 0.20f
    val stalkTop = bodyTop - m * 0.16f + munch
    drawLine(Color(0xFF3DBE6B), Offset(stalkX, bodyTop + m * 0.30f), Offset(stalkX + m * 0.03f, stalkTop), strokeWidth = m * 0.040f, cap = StrokeCap.Round)
    for (k in 0 until 3) {
        val ny = bodyTop + m * (0.20f - k * 0.13f) + munch * (k * 0.4f)
        drawLine(Color(0xFF2A8F4D), Offset(stalkX + m * 0.008f + k * m * 0.008f - m * 0.024f, ny), Offset(stalkX + m * 0.008f + k * m * 0.008f + m * 0.024f, ny), strokeWidth = m * 0.014f, cap = StrokeCap.Round)
        val leafSide = if (k % 2 == 0) 1f else -1f
        val leaf = Path().apply {
            moveTo(stalkX + k * m * 0.008f, ny - m * 0.05f)
            quadraticBezierTo(stalkX + leafSide * m * 0.11f, ny - m * 0.13f, stalkX + leafSide * m * 0.16f, ny - m * 0.06f + sin(time * 2.6f + k) * m * 0.010f)
            quadraticBezierTo(stalkX + leafSide * m * 0.07f, ny - m * 0.03f, stalkX + k * m * 0.008f, ny - m * 0.05f)
            close()
        }
        drawPath(leaf, Color(0xFF51CF66))
    }
    chibiArm(cx + m * 0.16f, bodyTop + m * 0.07f, m * 0.13f, 8f, dark, dark, m * 0.058f)
    chibiArm(cx - m * 0.17f, bodyTop + m * 0.07f, m * 0.14f, 146f + sin(time * 1.8f) * 7f, dark, dark, m * 0.058f)
    // ушки
    for (side in listOf(-1f, 1f)) {
        drawCircle(dark, headR * 0.42f, Offset(cx + side * headR * 0.78f, headCy - headR * 0.78f))
        drawCircle(Color(0xFF55556B), headR * 0.22f, Offset(cx + side * headR * 0.78f, headCy - headR * 0.78f))
    }
    // голова и пятна вокруг глаз
    chibiHead(cx, headCy, headR, white, whiteDeep)
    val blink = blinkScale(time, 0.9f)
    for (side in listOf(-1f, 1f)) {
        drawOval(
            dark,
            Offset(cx + side * headR * 0.38f - headR * 0.24f, headCy - headR * 0.38f),
            Size(headR * 0.48f, headR * 0.62f),
        )
        val eh = headR * 0.24f * blink
        drawOval(Color.White, Offset(cx + side * headR * 0.38f - headR * 0.10f, headCy - headR * 0.10f - eh / 2), Size(headR * 0.20f, eh))
        if (blink > 0.5f) {
            drawCircle(dark, headR * 0.062f, Offset(cx + side * headR * 0.38f, headCy - headR * 0.10f))
            drawCircle(Color.White, headR * 0.028f, Offset(cx + side * headR * 0.38f - headR * 0.025f, headCy - headR * 0.14f))
        }
        drawOval(Color(0xFFFF9EBB).copy(alpha = 0.55f), Offset(cx + side * headR * 0.66f - headR * 0.18f, headCy + headR * 0.26f), Size(headR * 0.36f, headR * 0.21f))
    }
    // носик и жующий ротик
    drawOval(dark, Offset(cx - headR * 0.11f, headCy + headR * 0.24f), Size(headR * 0.22f, headR * 0.15f))
    drawArc(
        dark, 25f, 130f, false,
        Offset(cx - headR * 0.17f, headCy + headR * 0.30f + munch), Size(headR * 0.34f, headR * 0.28f),
        style = Stroke(max(2.2f, m * 0.009f), cap = StrokeCap.Round),
    )
    // бантик цвета акцента
    val bowX = cx + headR * 0.78f
    val bowY = headCy - headR * 0.92f
    for (side in listOf(-1f, 1f)) {
        val wing = Path().apply {
            moveTo(bowX, bowY)
            lineTo(bowX + side * m * 0.055f, bowY - m * 0.038f)
            lineTo(bowX + side * m * 0.055f, bowY + m * 0.038f)
            close()
        }
        drawPath(wing, Brush.linearGradient(listOf(lightOf(color), color), Offset(bowX, bowY - m * 0.04f), Offset(bowX, bowY + m * 0.04f)))
    }
    drawCircle(lightOf(color), m * 0.020f, Offset(bowX, bowY))
}

private fun DrawScope.drawKitsune(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    val bob = sin(time * 1.9f) * m * 0.014f
    val cx = center.x
    val headR = m * 0.20f
    val headCy = center.y - m * 0.13f + bob
    val bodyTop = headCy + headR * 0.80f
    val skin = Color(0xFFFFE9D6)
    val skinDeep = Color(0xFFF7CFA8)
    val fox = Color(0xFFFF8A3D)
    val foxDeep = Color(0xFFE56B1F)
    val hairC = Color(0xFFFFF3E2)
    // пять хвостов веером
    for (k in 0 until 5) {
        val spread = (k - 2) * 0.62f
        val sway = sin(time * 2.2f + k * 0.9f) * m * 0.02f
        val baseX = cx + spread * m * 0.10f
        val tipX = cx + spread * m * 0.24f + sway
        val tipY = bodyTop - m * (0.10f - abs(k - 2) * 0.035f)
        val tail = Path().apply {
            moveTo(baseX - m * 0.055f, bodyTop + m * 0.30f)
            cubicTo(baseX - m * 0.13f, bodyTop + m * 0.10f, tipX - m * 0.09f, tipY + m * 0.12f, tipX, tipY)
            cubicTo(tipX + m * 0.09f, tipY + m * 0.12f, baseX + m * 0.13f, bodyTop + m * 0.10f, baseX + m * 0.055f, bodyTop + m * 0.30f)
            quadraticBezierTo(baseX, bodyTop + m * 0.36f, baseX - m * 0.055f, bodyTop + m * 0.30f)
            close()
        }
        drawPath(tail, Brush.verticalGradient(listOf(Color(0xFFFFB37A), fox, foxDeep), startY = tipY, endY = bodyTop + m * 0.32f))
        drawCircle(Color.White.copy(alpha = 0.92f), m * 0.045f, Offset(tipX, tipY + m * 0.045f))
    }
    // лисьи огоньки
    for (i in 0 until 5) {
        val a = time * 0.8f + i * (2f * PI.toFloat() / 5f)
        val fx = cx + cos(a) * m * 0.42f
        val fy = center.y - m * 0.02f + sin(a * 1.4f) * m * 0.30f
        val flick = 0.8f + 0.35f * sin(time * 6f + i * 2.1f)
        val fr = m * 0.030f * flick
        val flame = Path().apply {
            moveTo(fx, fy - fr * 1.7f)
            cubicTo(fx + fr * 1.1f, fy - fr * 0.4f, fx + fr * 0.8f, fy + fr * 0.8f, fx, fy + fr)
            cubicTo(fx - fr * 0.8f, fy + fr * 0.8f, fx - fr * 1.1f, fy - fr * 0.4f, fx, fy - fr * 1.7f)
            close()
        }
        drawCircle(Color(0xFF4DABF7).copy(alpha = 0.22f), fr * 2.2f, Offset(fx, fy))
        drawPath(flame, Brush.verticalGradient(listOf(Color(0xFFBFE9FF), Color(0xFF4DABF7), Color(0xFF2E6BE6)), startY = fy - fr * 1.7f, endY = fy + fr))
        drawCircle(Color.White.copy(alpha = 0.9f), fr * 0.34f, Offset(fx, fy + fr * 0.35f))
    }
    // кимоно
    chibiBody(cx, bodyTop, m * 0.205f, m * 0.30f, Brush.verticalGradient(listOf(Color(0xFFFFE9EC), Color(0xFFFFC7D6)), startY = bodyTop, endY = bodyTop + m * 0.3f))
    for (side in listOf(-1f, 1f)) {
        drawLine(
            fox,
            Offset(cx + side * m * 0.085f, bodyTop + m * 0.005f),
            Offset(cx - side * m * 0.02f, bodyTop + m * 0.15f),
            strokeWidth = m * 0.030f, cap = StrokeCap.Round,
        )
    }
    drawRoundRect(color, Offset(cx - m * 0.175f, bodyTop + m * 0.175f), Size(m * 0.35f, m * 0.048f), CornerRadius(m * 0.02f))
    drawPath(heartPath(cx, bodyTop + m * 0.199f, m * 0.030f), Color.White)
    chibiFeet(cx, bodyTop + m * 0.30f, m * 0.10f, foxDeep, m)
    chibiArm(cx + m * 0.16f, bodyTop + m * 0.06f, m * 0.16f, -26f + sin(time * 1.9f) * 8f, Color(0xFFFFC7D6), skin, m * 0.052f)
    chibiArm(cx - m * 0.16f, bodyTop + m * 0.06f, m * 0.15f, 150f, Color(0xFFFFC7D6), skin, m * 0.052f)
    // лисьи уши
    for (side in listOf(-1f, 1f)) {
        val ear = Path().apply {
            moveTo(cx + side * headR * 0.82f, headCy - headR * 0.55f)
            lineTo(cx + side * headR * 1.02f, headCy - headR * 1.55f)
            lineTo(cx + side * headR * 0.28f, headCy - headR * 0.95f)
            close()
        }
        drawPath(ear, Brush.verticalGradient(listOf(Color(0xFFFFB37A), fox), startY = headCy - headR * 1.55f, endY = headCy - headR * 0.5f))
        val inner = Path().apply {
            moveTo(cx + side * headR * 0.74f, headCy - headR * 0.70f)
            lineTo(cx + side * headR * 0.90f, headCy - headR * 1.32f)
            lineTo(cx + side * headR * 0.44f, headCy - headR * 0.92f)
            close()
        }
        drawPath(inner, Color.White)
        drawCircle(Color(0xFFF7C873), m * 0.015f, Offset(cx + side * headR * 0.95f, headCy - headR * 0.78f))
    }
    // голова, белые волосы, красные отметины
    chibiHead(cx, headCy, headR, skin, skinDeep)
    drawArc(hairC, 176f, 188f, true, Offset(cx - headR * 1.05f, headCy - headR * 1.16f), Size(headR * 2.10f, headR * 1.38f))
    for (side in listOf(-1f, 1f)) {
        val lock = Path().apply {
            moveTo(cx + side * headR * 0.85f, headCy - headR * 0.55f)
            cubicTo(cx + side * headR * 1.22f, headCy + headR * 0.2f, cx + side * headR * 1.10f, bodyTop + m * 0.10f, cx + side * headR * 0.88f, bodyTop + m * 0.16f)
            cubicTo(cx + side * headR * 0.78f, headCy + headR * 0.3f, cx + side * headR * 0.72f, headCy - headR * 0.2f, cx + side * headR * 0.85f, headCy - headR * 0.55f)
            close()
        }
        drawPath(lock, Brush.verticalGradient(listOf(hairC, Color(0xFFFFDFC0)), startY = headCy - headR, endY = bodyTop + m * 0.16f))
        drawLine(
            Color(0xFFE5484D),
            Offset(cx + side * headR * 0.52f, headCy - headR * 0.34f),
            Offset(cx + side * headR * 0.24f, headCy - headR * 0.26f),
            strokeWidth = max(2f, m * 0.007f), cap = StrokeCap.Round,
        )
    }
    drawCircle(Color(0xFFE5484D), m * 0.016f, Offset(cx, headCy - headR * 0.52f))
    chibiFace(cx, headCy + headR * 0.20f, headR, time, 1.6f, happy = true)
}

private fun DrawScope.drawBunny(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    val hop = abs(sin(time * 3.0f))
    val bob = -hop * m * 0.045f
    val cx = center.x
    val headR = m * 0.21f
    val headCy = center.y - m * 0.10f + bob
    val bodyTop = headCy + headR * 0.82f
    val white = Color(0xFFFFFBF5)
    val whiteDeep = Color(0xFFE8DFF2)
    val pink = Color(0xFFFF9EBB)
    // тень под прыжком
    drawOval(
        Color.Black.copy(alpha = 0.30f - 0.16f * hop),
        Offset(cx - m * (0.20f - 0.05f * hop), center.y + m * 0.40f),
        Size(m * (0.40f - 0.10f * hop), m * 0.055f),
    )
    // сердечки вокруг
    for (i in 0 until 6) {
        val p = frac(hash01(i * 7 + 19) + time * 0.11f)
        val hx = cx + (hash01(i * 13 + 7) - 0.5f) * m * 0.92f
        val hy = center.y + m * 0.32f - p * m * 0.80f
        val fade = sin(p * PI.toFloat()).coerceIn(0f, 1f)
        drawPath(heartPath(hx, hy, m * (0.024f + hash01(i * 17) * 0.016f)), lerp(pink, color, 0.3f).copy(alpha = 0.85f * fade))
    }
    // длинные уши: одно торчит, другое висит
    val earSway = sin(time * 3.0f) * m * 0.018f
    val earUp = Path().apply {
        moveTo(cx - headR * 0.55f, headCy - headR * 0.78f)
        cubicTo(cx - headR * 0.85f + earSway, headCy - m * 0.42f, cx - headR * 0.35f + earSway, headCy - m * 0.50f, cx - headR * 0.12f, headCy - headR * 0.92f)
        quadraticBezierTo(cx - headR * 0.35f, headCy - headR * 0.70f, cx - headR * 0.55f, headCy - headR * 0.78f)
        close()
    }
    drawPath(earUp, Brush.verticalGradient(listOf(white, whiteDeep), startY = headCy - m * 0.5f, endY = headCy - headR * 0.7f))
    val earUpInner = Path().apply {
        moveTo(cx - headR * 0.45f, headCy - headR * 0.85f)
        cubicTo(cx - headR * 0.62f + earSway, headCy - m * 0.38f, cx - headR * 0.32f + earSway, headCy - m * 0.44f, cx - headR * 0.20f, headCy - headR * 0.92f)
        quadraticBezierTo(cx - headR * 0.34f, headCy - headR * 0.78f, cx - headR * 0.45f, headCy - headR * 0.85f)
        close()
    }
    drawPath(earUpInner, pink.copy(alpha = 0.85f))
    val flop = sin(time * 3.0f + 0.7f) * m * 0.02f
    val earDown = Path().apply {
        moveTo(cx + headR * 0.35f, headCy - headR * 0.88f)
        cubicTo(cx + headR * 1.15f, headCy - headR * 1.05f, cx + headR * 1.45f + flop, headCy - headR * 0.30f, cx + headR * 1.30f + flop, headCy + headR * 0.35f)
        cubicTo(cx + headR * 1.02f + flop, headCy + headR * 0.05f, cx + headR * 0.85f, headCy - headR * 0.45f, cx + headR * 0.55f, headCy - headR * 0.75f)
        close()
    }
    drawPath(earDown, Brush.verticalGradient(listOf(white, whiteDeep), startY = headCy - headR, endY = headCy + headR * 0.35f))
    val earDownInner = Path().apply {
        moveTo(cx + headR * 0.52f, headCy - headR * 0.80f)
        cubicTo(cx + headR * 1.05f, headCy - headR * 0.88f, cx + headR * 1.28f + flop, headCy - headR * 0.28f, cx + headR * 1.18f + flop, headCy + headR * 0.20f)
        cubicTo(cx + headR * 0.95f + flop, headCy - headR * 0.05f, cx + headR * 0.78f, headCy - headR * 0.42f, cx + headR * 0.52f, headCy - headR * 0.80f)
        close()
    }
    drawPath(earDownInner, pink.copy(alpha = 0.85f))
    // бантик у основания уха
    val bowX = cx - headR * 0.38f
    val bowY = headCy - headR * 0.95f
    for (side in listOf(-1f, 1f)) {
        val wing = Path().apply {
            moveTo(bowX, bowY)
            lineTo(bowX + side * m * 0.058f, bowY - m * 0.040f)
            lineTo(bowX + side * m * 0.058f, bowY + m * 0.040f)
            close()
        }
        drawPath(wing, Brush.linearGradient(listOf(lightOf(color), color), Offset(bowX, bowY - m * 0.04f), Offset(bowX, bowY + m * 0.04f)))
    }
    drawCircle(lightOf(color), m * 0.021f, Offset(bowX, bowY))
    // тело и животик
    chibiBody(cx, bodyTop, m * 0.21f, m * 0.28f, Brush.verticalGradient(listOf(white, whiteDeep), startY = bodyTop, endY = bodyTop + m * 0.28f))
    drawOval(Color(0xFFFFE9F2), Offset(cx - m * 0.105f, bodyTop + m * 0.07f), Size(m * 0.21f, m * 0.20f))
    for (side in listOf(-1f, 1f)) {
        val kick = sin(time * 6f + side * 1.7f) * m * 0.02f
        drawOval(white, Offset(cx + side * m * 0.12f + kick - m * 0.055f, bodyTop + m * 0.27f), Size(m * 0.11f, m * 0.058f))
        drawOval(pink.copy(alpha = 0.8f), Offset(cx + side * m * 0.12f + kick - m * 0.026f, bodyTop + m * 0.288f), Size(m * 0.052f, m * 0.034f))
    }
    // морковка в лапках
    val carrotX = cx + m * 0.05f
    val carrotY = bodyTop + m * 0.17f
    for (k in 0 until 3) {
        val a = -90f + (k - 1) * 32f + sin(time * 3f + k) * 6f
        val leafTip = polar(Offset(carrotX, carrotY - m * 0.05f), m * 0.085f, a)
        drawLine(Color(0xFF51CF66), Offset(carrotX, carrotY - m * 0.05f), leafTip, strokeWidth = m * 0.020f, cap = StrokeCap.Round)
        drawCircle(Color(0xFF51CF66), m * 0.016f, leafTip)
    }
    val carrot = Path().apply {
        moveTo(carrotX - m * 0.055f, carrotY - m * 0.055f)
        quadraticBezierTo(carrotX, carrotY - m * 0.085f, carrotX + m * 0.055f, carrotY - m * 0.055f)
        cubicTo(carrotX + m * 0.045f, carrotY + m * 0.05f, carrotX + m * 0.015f, carrotY + m * 0.13f, carrotX, carrotY + m * 0.165f)
        cubicTo(carrotX - m * 0.015f, carrotY + m * 0.13f, carrotX - m * 0.045f, carrotY + m * 0.05f, carrotX - m * 0.055f, carrotY - m * 0.055f)
        close()
    }
    drawPath(carrot, Brush.linearGradient(listOf(Color(0xFFFFB37A), Color(0xFFF07D1F)), Offset(carrotX - m * 0.05f, carrotY), Offset(carrotX + m * 0.05f, carrotY)))
    for (k in 0 until 2) {
        drawLine(Color(0xFFD96A12).copy(alpha = 0.8f), Offset(carrotX - m * 0.032f, carrotY + m * (0.01f + k * 0.055f)), Offset(carrotX + m * 0.010f, carrotY + m * (0.01f + k * 0.055f)), strokeWidth = m * 0.012f, cap = StrokeCap.Round)
    }
    chibiArm(cx + m * 0.15f, bodyTop + m * 0.06f, m * 0.13f, 24f, white, white, m * 0.050f)
    chibiArm(cx - m * 0.15f, bodyTop + m * 0.06f, m * 0.13f, 156f, white, white, m * 0.050f)
    // голова и мордочка
    chibiHead(cx, headCy, headR, white, whiteDeep)
    chibiFace(cx, headCy + headR * 0.10f, headR, time, 0.7f, happy = true)
    // носик и зубки
    val nose = Path().apply {
        moveTo(cx - headR * 0.08f, headCy + headR * 0.30f)
        lineTo(cx + headR * 0.08f, headCy + headR * 0.30f)
        lineTo(cx, headCy + headR * 0.42f)
        close()
    }
    drawPath(nose, pink)
    drawRoundRect(Color.White, Offset(cx - headR * 0.09f, headCy + headR * 0.52f), Size(headR * 0.18f, headR * 0.20f), CornerRadius(headR * 0.05f))
    drawLine(Color(0xFFD8CFE8), Offset(cx, headCy + headR * 0.52f), Offset(cx, headCy + headR * 0.72f), strokeWidth = max(1.3f, m * 0.004f), cap = StrokeCap.Round)
}

private fun DrawScope.drawFrog(time: Float, fraction: Float, color: Color) {
    val m = size.minDimension
    val bob = sin(time * 2.0f) * m * 0.012f
    val cx = center.x
    val headR = m * 0.22f
    val headCy = center.y - m * 0.12f + bob
    val bodyTop = headCy + headR * 0.82f
    val green = Color(0xFF51CF66)
    val greenDeep = Color(0xFF2E9E4F)
    val belly = Color(0xFFF2FAD8)
    // пузырьки поднимаются
    for (i in 0 until 12) {
        val p = frac(hash01(i * 7 + 21) + time * (0.10f + hash01(i * 3) * 0.08f))
        val bx = cx + (hash01(i * 13 + 9) - 0.5f) * m * 0.92f + sin(time * 2.2f + i * 1.9f) * m * 0.02f
        val by = center.y + m * 0.38f - p * m * 0.84f
        val fade = sin(p * PI.toFloat()).coerceIn(0f, 1f)
        val br = m * (0.014f + hash01(i * 17) * 0.022f)
        drawCircle(Color(0xFFBFE9FF).copy(alpha = 0.30f * fade), br, Offset(bx, by))
        drawCircle(Color.White.copy(alpha = 0.85f * fade), br * 0.32f, Offset(bx - br * 0.35f, by - br * 0.35f))
    }
    // кувшинка
    val padY = bodyTop + m * 0.335f
    val pad = Path().apply {
        moveTo(cx, padY)
        arcTo(Rect(cx - m * 0.40f, padY - m * 0.085f, cx + m * 0.40f, padY + m * 0.085f), 24f, 312f, false)
        close()
    }
    drawPath(pad, Brush.verticalGradient(listOf(Color(0xFF69DB7C), Color(0xFF2E9E4F)), startY = padY - m * 0.08f, endY = padY + m * 0.08f))
    drawArc(Color.White.copy(alpha = 0.35f), 30f, 120f, false, Offset(cx - m * 0.34f, padY - m * 0.068f), Size(m * 0.68f, m * 0.136f), style = Stroke(m * 0.014f, cap = StrokeCap.Round))
    // цветок на кувшинке
    val flowerX = cx - m * 0.30f
    val flowerY = padY - m * 0.045f + sin(time * 2f) * m * 0.006f
    for (k in 0 until 5) {
        val a = -90f + k * 72f
        val petalAt = polar(Offset(flowerX, flowerY), m * 0.034f, a)
        drawCircle(Color(0xFFFFC7DD), m * 0.028f, petalAt)
    }
    drawCircle(Color(0xFFFFE29A), m * 0.022f, Offset(flowerX, flowerY))
    // тело и животик
    chibiBody(cx, bodyTop, m * 0.22f, m * 0.28f, Brush.verticalGradient(listOf(Color(0xFF8CE99A), green, greenDeep), startY = bodyTop, endY = bodyTop + m * 0.28f))
    drawOval(belly, Offset(cx - m * 0.11f, bodyTop + m * 0.06f), Size(m * 0.22f, m * 0.21f))
    drawPath(heartPath(cx, bodyTop + m * 0.145f, m * 0.040f), lerp(Color(0xFFFF9EBB), color, 0.4f))
    for (side in listOf(-1f, 1f)) {
        drawOval(greenDeep, Offset(cx + side * m * 0.16f - m * 0.065f, bodyTop + m * 0.26f), Size(m * 0.13f, m * 0.055f))
        for (toe in 0 until 3) {
            drawCircle(green, m * 0.016f, Offset(cx + side * m * 0.16f + (toe - 1) * m * 0.038f, bodyTop + m * 0.268f))
        }
    }
    chibiArm(cx + m * 0.18f, bodyTop + m * 0.07f, m * 0.14f, -18f + sin(time * 2f) * 9f, green, green, m * 0.052f)
    chibiArm(cx - m * 0.18f, bodyTop + m * 0.07f, m * 0.13f, 154f, green, green, m * 0.052f)
    // голова
    chibiHead(cx, headCy, headR, green, greenDeep)
    drawOval(belly, Offset(cx - headR * 0.62f, headCy + headR * 0.34f), Size(headR * 1.24f, headR * 0.62f))
    // глаза на бугорках
    val blink = blinkScale(time, 1.3f)
    for (side in listOf(-1f, 1f)) {
        val ex = cx + side * headR * 0.48f
        val ey = headCy - headR * 0.78f
        drawCircle(green, headR * 0.34f, Offset(ex, ey))
        drawCircle(Color.White, headR * 0.27f, Offset(ex, ey))
        val eh = headR * 0.34f * blink
        drawOval(Color(0xFF21303A), Offset(ex - headR * 0.11f, ey - eh / 2), Size(headR * 0.22f, eh))
        if (blink > 0.5f) {
            drawCircle(Color.White, headR * 0.055f, Offset(ex - headR * 0.04f, ey - headR * 0.07f))
            drawCircle(Color.White.copy(alpha = 0.8f), headR * 0.032f, Offset(ex + headR * 0.045f, ey + headR * 0.05f))
        }
        drawOval(Color(0xFFFF9EBB).copy(alpha = 0.60f), Offset(cx + side * headR * 0.68f - headR * 0.19f, headCy + headR * 0.22f), Size(headR * 0.38f, headR * 0.22f))
    }
    // широкая улыбка
    drawArc(
        Color(0xFF1E5C33), 18f, 144f, false,
        Offset(cx - headR * 0.42f, headCy + headR * 0.08f), Size(headR * 0.84f, headR * 0.62f),
        style = Stroke(max(2.4f, m * 0.010f), cap = StrokeCap.Round),
    )
    drawOval(Color(0xFFFF8FA8), Offset(cx - headR * 0.13f, headCy + headR * 0.50f), Size(headR * 0.26f, headR * 0.15f))
    // корона царевича
    val crownY = headCy - headR * 1.06f
    val crownTilt = sin(time * 2f) * m * 0.008f
    val crown = Path().apply {
        moveTo(cx - m * 0.075f + crownTilt, crownY)
        lineTo(cx - m * 0.085f + crownTilt, crownY - m * 0.080f)
        lineTo(cx - m * 0.040f + crownTilt, crownY - m * 0.034f)
        lineTo(cx + crownTilt, crownY - m * 0.100f)
        lineTo(cx + m * 0.040f + crownTilt, crownY - m * 0.034f)
        lineTo(cx + m * 0.085f + crownTilt, crownY - m * 0.080f)
        lineTo(cx + m * 0.075f + crownTilt, crownY)
        quadraticBezierTo(cx + crownTilt, crownY + m * 0.020f, cx - m * 0.075f + crownTilt, crownY)
        close()
    }
    drawPath(crown, Brush.verticalGradient(listOf(Color(0xFFFFF0B8), Color(0xFFF0A83D)), startY = crownY - m * 0.10f, endY = crownY))
    for (i in 0 until 3) {
        glowDot(Offset(cx + crownTilt + (i - 1) * m * 0.042f, crownY - m * 0.024f), m * 0.012f, lerp(Color(0xFFFF6B81), color, 0.4f))
    }
    orbitSparkles(time, cx, center.y - m * 0.02f, m, Color(0xFFBFE9FF), 5, 4100)
}
