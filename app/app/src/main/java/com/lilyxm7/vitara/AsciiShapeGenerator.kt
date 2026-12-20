package com.lilyxm7.vitara

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Generador de fractales y formas geométricas ASCII (se generan una sola vez y se cachean en SQLite).
 */
object AsciiShapeGenerator {

    data class ShapeSpec(val key: String, val title: String)

    val catalog = listOf(
        ShapeSpec("sierpinski", "Triángulo de Sierpinski"),
        ShapeSpec("mandelbrot", "Fractal Mandelbrot"),
        ShapeSpec("koch_star", "Estrella Fractal"),
        ShapeSpec("spiral_galaxy", "Espiral Galáctica"),
        ShapeSpec("cube_3d", "Cubo 3D Isométrico"),
        ShapeSpec("torus", "Toroide Geométrico"),
        ShapeSpec("diamond", "Diamante Octaedro"),
        ShapeSpec("sacred_hex", "Geometría Sagrada Hex")
    )

    fun titleFor(key: String): String =
        catalog.firstOrNull { it.key == key }?.title ?: key

    fun generate(key: String): String = when (key) {
        "sierpinski" -> sierpinski()
        "mandelbrot" -> mandelbrot()
        "koch_star" -> kochStar()
        "spiral_galaxy" -> spiralGalaxy()
        "cube_3d" -> cube3d()
        "torus" -> torus()
        "diamond" -> diamond()
        "sacred_hex" -> sacredHex()
        else -> sierpinski()
    }

    private fun sierpinski(rows: Int = 20): String {
        val sb = StringBuilder()
        for (y in 0 until rows) {
            for (s in 0 until (rows - 1 - y)) sb.append(' ')
            for (x in 0..y) {
                sb.append(if ((x and y) == x) "▲ " else "  ")
            }
            if (y < rows - 1) sb.append('\n')
        }
        return sb.toString()
    }

    private fun mandelbrot(cols: Int = 44, rows: Int = 22): String {
        val ramp = " .:-=+*#%@"
        val sb = StringBuilder()
        for (py in 0 until rows) {
            val y0 = -1.15 + 2.30 * py / (rows - 1)
            for (px in 0 until cols) {
                val x0 = -2.05 + 2.75 * px / (cols - 1)
                var x = 0.0
                var y = 0.0
                var it = 0
                val maxIt = 28
                while (x * x + y * y <= 4.0 && it < maxIt) {
                    val xt = x * x - y * y + x0
                    y = 2.0 * x * y + y0
                    x = xt
                    it++
                }
                val ch = if (it >= maxIt) '@' else ramp[(it * (ramp.length - 1)) / maxIt]
                sb.append(ch)
            }
            if (py < rows - 1) sb.append('\n')
        }
        return sb.toString()
    }

    private fun kochStar(cols: Int = 39, rows: Int = 21): String {
        val cx = (cols - 1) / 2.0
        val cy = (rows - 1) / 2.0
        val sb = StringBuilder()
        for (y in 0 until rows) {
            for (x in 0 until cols) {
                val nx = (x - cx) / (cols * 0.45)
                val ny = (y - cy) / (rows * 0.45)
                val r = hypot(nx, ny)
                val a = kotlin.math.atan2(ny, nx)
                val starR = 0.72 + 0.24 * cos(6.0 * a) + 0.09 * cos(12.0 * a)
                val ch = when {
                    abs(r - starR) < 0.09 -> '*'
                    abs(r - starR * 0.55) < 0.08 -> '+'
                    r < 0.16 -> '@'
                    else -> ' '
                }
                sb.append(ch)
            }
            if (y < rows - 1) sb.append('\n')
        }
        return sb.toString()
    }

    private fun spiralGalaxy(cols: Int = 40, rows: Int = 21): String {
        val cx = (cols - 1) / 2.0
        val cy = (rows - 1) / 2.0
        val sb = StringBuilder()
        for (y in 0 until rows) {
            for (x in 0 until cols) {
                val nx = (x - cx) / (cols * 0.46)
                val ny = (y - cy) / (rows * 0.46)
                val r = hypot(nx, ny)
                val a = kotlin.math.atan2(ny, nx)
                val wave = sin(3.0 * a - r * 11.0)
                val ch = when {
                    r < 0.14 -> '@'
                    r <= 1.0 && wave > 0.62 -> '#'
                    r <= 1.0 && wave > 0.25 -> '*'
                    r <= 1.0 && wave > -0.05 -> '·'
                    else -> ' '
                }
                sb.append(ch)
            }
            if (y < rows - 1) sb.append('\n')
        }
        return sb.toString()
    }

    private fun cube3d(): String = """
              +-------------------+
             /|                  /|
            / |                 / |
           /  |                /  |
          +-------------------+   |
          |   |               |   |
          |   |   ◆ VITARA ◆  |   |
          |   +---------------|---+
          |  /                |  /
          | /                 | /
          |/                  |/
          +-------------------+
    """.trimIndent()

    private fun torus(cols: Int = 40, rows: Int = 20): String {
        val cx = (cols - 1) / 2.0
        val cy = (rows - 1) / 2.0
        val ramp = " .:-=+*#%@"
        val sb = StringBuilder()
        for (y in 0 until rows) {
            for (x in 0 until cols) {
                val nx = (x - cx) / (cols * 0.44)
                val ny = (y - cy) / (rows * 0.44)
                val r = hypot(nx, ny)
                val ring = abs(r - 0.62)
                val ch = if (ring < 0.30) {
                    val idx = ((1.0 - ring / 0.30) * (ramp.length - 1)).toInt().coerceIn(1, ramp.length - 1)
                    ramp[idx]
                } else ' '
                sb.append(ch)
            }
            if (y < rows - 1) sb.append('\n')
        }
        return sb.toString()
    }

    private fun diamond(rows: Int = 19): String {
        val mid = rows / 2
        val sb = StringBuilder()
        for (y in 0 until rows) {
            val d = abs(y - mid)
            val span = (mid - d) * 2 + 1
            for (s in 0 until d) sb.append(' ')
            for (x in 0 until span) {
                sb.append(if (x == 0 || x == span - 1 || y == mid) '#' else if ((x + y) % 2 == 0) '*' else ':')
            }
            if (y < rows - 1) sb.append('\n')
        }
        return sb.toString()
    }

    private fun sacredHex(cols: Int = 39, rows: Int = 21): String {
        val cx = (cols - 1) / 2.0
        val cy = (rows - 1) / 2.0
        val sb = StringBuilder()
        for (y in 0 until rows) {
            for (x in 0 until cols) {
                val nx = (x - cx) / (cols * 0.44)
                val ny = (y - cy) / (rows * 0.44)
                val hex = maxOf(abs(ny), abs(nx) * 0.866 + abs(ny) * 0.5)
                val ch = when {
                    abs(hex - 0.92) < 0.08 -> '#'
                    abs(hex - 0.60) < 0.07 -> '*'
                    abs(hex - 0.30) < 0.07 -> '+'
                    hex < 0.12 -> '@'
                    else -> ' '
                }
                sb.append(ch)
            }
            if (y < rows - 1) sb.append('\n')
        }
        return sb.toString()
    }
}
