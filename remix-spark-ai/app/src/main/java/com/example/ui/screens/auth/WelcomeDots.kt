package com.example.ui.screens.auth

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.testTag
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

// Each row is a five-bit scanline. The artwork stays independent of system fonts.
private val letters = mapOf(
    'A' to intArrayOf(4,10,17,17,31,17,17),
    'B' to intArrayOf(30,17,17,30,17,17,30),
    'C' to intArrayOf(14,17,16,16,16,17,14),
    'D' to intArrayOf(30,17,17,17,17,17,30),
    'E' to intArrayOf(31,16,16,30,16,16,31),
    'G' to intArrayOf(14,17,16,23,17,17,14),
    'H' to intArrayOf(17,17,17,31,17,17,17),
    'I' to intArrayOf(14,4,4,4,4,4,14),
    'J' to intArrayOf(7,2,2,2,2,18,12),
    'K' to intArrayOf(17,18,20,24,20,18,17),
    'N' to intArrayOf(17,25,25,21,19,19,17),
    'O' to intArrayOf(14,17,17,17,17,17,14),
    'P' to intArrayOf(30,17,17,30,16,16,16),
    'R' to intArrayOf(30,17,17,30,20,18,17),
    'S' to intArrayOf(15,16,16,14,1,1,30),
    'T' to intArrayOf(31,4,4,4,4,4,4),
    'U' to intArrayOf(17,17,17,17,17,17,14)
)

private data class Dot(val x: Float, val y: Float, val character: Int)
private fun lettering(word: String): List<Dot> = buildList {
    word.forEachIndexed { index, letter ->
        letters.getValue(letter).forEachIndexed { row, bits ->
            for (col in 0..4) if (bits and (16 shr col) != 0) {
                add(Dot(index * 6f + col - (word.length * 6 - 2) / 2f, row - 3f, index))
            }
        }
    }
}

internal fun ease(v: Float): Float {
    val x = v.coerceIn(0f, 1f)
    return x * x * (3 - 2 * x)
}

private val coral = Color(0xFFFF6042)
private val softCoral = Color(0xFFFF9878)

private data class Particle(val start: Offset, val target: Offset, val angle: Float,
    val size: Float, val delay: Float, val ink: Boolean, val light: Boolean)

// Normalized strokes sampled as 68 independent targets, with half-steps on the curves.
private fun sparkTargets(): List<Offset> = buildList {
    fun letter(index: Int, vararg xy: Number) {
        for (i in xy.indices step 2)
            add(Offset(index * 6f + xy[i].toFloat() - 14, xy[i + 1].toFloat() - 3))
    }
    letter(0, 4,.5, 3,0, 2,0, 1,0, .15,.7, 0,1.8, .85,2.55, 2,3,
        3.15,3.45, 4,4.2, 3.85,5.35, 3,6, 1.7,6, .45,5.5)
    letter(1, 0,6, 0,5, 0,4, 0,3, 0,2, 0,1, 0,0, 1.3,0, 2.6,0, 3.6,.6, 3.6,2, 2.6,3, 1.3,3)
    letter(2, -.35,6, 0,5, .4,4, .8,3, 1.2,2, 1.6,1, 2,0, 2.4,1, 2.8,2, 3.2,3, 3.6,4, 4,5, 4.35,6, 2,4)
    letter(3, 0,6, 0,5, 0,4, 0,3, 0,2, 0,1, 0,0, 1.25,0, 2.5,0, 3.5,.7, 3.5,2, 2.55,2.85, 1.35,3, 2.55,4.5, 3.8,6)
    letter(4, 0,6, 0,4.8, 0,3.6, 0,2.4, 0,1.2, 0,0, 1.3,2, 2.6,1, 3.9,0, 1.3,4, 2.6,5, 3.9,6)
}

// Stratify the initial cloud to avoid clumps, then assign every circle a distinct destination.
private val particles = run {
    val random = Random(239)
    val targets = sparkTargets().shuffled(random)
    val cells = (0 until 80).shuffled(random)
    targets.mapIndexed { index, dot ->
        val cell = cells[index]
        Particle(
            start = Offset((cell % 10 + .25f + .5f * random.nextFloat()) / 10,
                (cell / 10 + .25f + .5f * random.nextFloat()) / 8),
            target = dot,
            angle = (random.nextDouble() * PI * 2).toFloat(),
            size = if (index % 14 == 0) 2.25f else .45f + random.nextFloat() * .75f,
            delay = random.nextFloat() * 390f,
            ink = index % 11 == 1, light = index % 4 == 3
        )
    }
}

internal val welcomeDotCount get() = particles.size

private fun DrawScope.drawCloud(time: Float, ink: Color) {
    val pitch = minOf(size.width / 39f, size.height / 11f)
    val radius = pitch * .296f
    val seconds = time * .001f
    for (point in particles) {
        val t = ease((time - 1780 - point.delay) / 1300)
        val dx = .04f + .92f * point.start.x + .026f * sin(seconds * .92f + point.angle)
        val dy = .05f + .90f * point.start.y + .033f * cos(seconds * .76f + point.angle)
        val x = dx * size.width
        val y = dy * size.height
        val destX = center.x + pitch * point.target.x
        val destY = center.y + pitch * point.target.y
        val color = when { point.ink -> ink; point.light -> softCoral; else -> coral }
        val scale = point.size + (1f - point.size) * t
        drawCircle(color, radius * scale, Offset(x + (destX - x) * t, y + (destY - y) * t),
            alpha = if (point.ink) .94f else .65f + .35f * t)
    }
}

@Composable
internal fun WelcomeDots(lines: List<String>, ink: Color, time: () -> Float) {
    val glyphs = remember(lines) { lines.map(::lettering) }
    Canvas(Modifier.fillMaxSize().testTag("welcome_dots")) {
        if (glyphs.isEmpty()) {
            drawCloud(time(), ink)
        } else {
            val rowCount = glyphs.size
            val step = minOf(size.width / 87f, size.height * .49f / (7 + (rowCount - 1) * 10))
            for (i in glyphs.indices) {
                val baseline = center.y + (i - (rowCount - 1) * .5f) * 10f * step
                for (dot in glyphs[i]) {
                    val color = if (i == 0 && (rowCount > 2 || dot.character % 3 != 1)) ink else coral
                    drawCircle(color, step * .44f, Offset(center.x + dot.x * step, baseline + dot.y * step))
                }
            }
        }
    }
}
