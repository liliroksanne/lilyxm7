package com.lilyxm7.vitara

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader

/**
 * Generador anatómico de silueta femenina cuerpo completo con curvas Bézier suaves,
 * sombreado interior + contorno definido para lograr el mismo aspecto ASCII del video de referencia.
 * Incluye poses para: IDLE (esperando), TALKING (gesticulando para zoom presentadora) y DANCING.
 */
object FullBodyAvatarGenerator {

    data class Pose(
        val headTiltDeg: Float,
        val headDx: Float,
        val hipDx: Float,
        val bounceY: Float,
        val leftShoulderDeg: Float,
        val leftElbowDeg: Float,
        val rightShoulderDeg: Float,
        val rightElbowDeg: Float,
        val leftHipDeg: Float,
        val leftKneeDeg: Float,
        val rightHipDeg: Float,
        val rightKneeDeg: Float,
        val hairSwing: Float,
        val skirtFlare: Float
    )

    // Poses de baile cuerpo completo fieles al video (brazos, cabello, vestido, piernas en pasos amplios)
    val dancePoses = listOf(
        // 0: Pose elegante de inicio (similar a 00:00 del video)
        Pose(-4f, 0f, -3f, 0f, 18f, 14f, -68f, -18f, 3f, 3f, -8f, 14f, -4f, 1.02f),
        // 1: Brazos arriba/abiertos (similar a 00:01 del video)
        Pose(5f, 1f, 3f, -3f, 122f, 38f, -122f, -38f, 14f, -5f, -14f, 5f, 6f, 1.14f),
        // 2: Paso amplio izquierda + brazo derecho extendido (similar a 00:02 del video)
        Pose(-7f, -2f, -5f, 2f, 82f, 10f, -118f, -46f, 26f, -7f, -28f, 10f, -10f, 1.24f),
        // 3: Paso amplio derecha + brazo izquierdo extendido
        Pose(7f, 2f, 5f, 2f, 118f, 46f, -82f, -10f, 28f, -10f, -26f, 7f, 10f, 1.24f),
        // 4: Headbang Rock abajo
        Pose(16f, 0f, 0f, 5f, 48f, 62f, -48f, -62f, 18f, -9f, -18f, 9f, 13f, 1.10f),
        // 5: Headbang Rock arriba
        Pose(-12f, 0f, 2f, -4f, 138f, 22f, -138f, -22f, 15f, -4f, -15f, 4f, -11f, 1.14f),
        // 6: Cumbia cadera izquierda
        Pose(-5f, -1f, -7f, 1f, 42f, 72f, -92f, -32f, -5f, 16f, -16f, 5f, -7f, 1.18f),
        // 7: Cumbia cadera derecha
        Pose(5f, 1f, 7f, 1f, 92f, 32f, -42f, -72f, 16f, -5f, 5f, -16f, 7f, 1.18f),
        // 8: EDM robot ángulo limpio
        Pose(0f, 0f, 0f, -2f, 90f, 86f, -90f, -86f, 10f, 0f, -10f, 0f, 0f, 1.0f),
        // 9: EDM drop / rodilla
        Pose(-9f, -2f, 4f, 4f, 108f, -22f, -38f, -82f, 20f, -20f, -11f, 9f, 6f, 1.16f),
        // 10: Urbano lean izquierda
        Pose(-10f, -3f, -5f, 2f, 28f, 38f, -132f, -24f, 14f, -12f, -7f, 4f, -6f, 1.08f),
        // 11: Urbano estilo
        Pose(14f, 2f, 4f, 2f, 126f, -14f, -62f, -104f, 16f, -7f, -15f, 9f, 5f, 1.10f),
        // 12: Paso estilizado izquierda
        Pose(6f, 1f, -3f, -2f, 72f, 28f, -102f, -28f, 36f, -9f, -6f, 4f, 10f, 1.20f),
        // 13: Paso estilizado derecha
        Pose(-6f, -1f, 3f, -2f, 102f, 28f, -72f, -28f, 6f, -4f, -36f, 9f, -10f, 1.20f)
    )

    // Poses de espera tranquila (Idle: respiración y cabeceo sutil)
    val idlePoses = listOf(
        Pose(-2f, 0f, -1f, 0f, 14f, 12f, -18f, -16f, 3f, 2f, -6f, 8f, -2f, 1.0f),
        Pose(1f, 0f, 0f, -1f, 16f, 16f, -22f, -20f, 4f, 2f, -5f, 6f, 0f, 1.01f),
        Pose(3f, 1f, 1f, 0f, 18f, 18f, -14f, -12f, 5f, 4f, -4f, 4f, 2f, 1.0f),
        Pose(0f, 0f, 0f, 1f, 15f, 14f, -16f, -14f, 4f, 2f, -5f, 6f, -1f, 1.0f)
    )

    // Poses de presentadora hablando (cabeza asintiendo/ladeada y brazos gesticulando cerca del pecho)
    val talkPoses = listOf(
        Pose(-5f, -1f, 0f, 0f, 42f, 78f, -35f, -65f, 4f, 2f, -5f, 4f, -2f, 1.0f),
        Pose(4f, 1f, 0f, -1f, 54f, 68f, -62f, -76f, 4f, 2f, -5f, 4f, 2f, 1.0f),
        Pose(7f, 0f, 1f, 1f, 36f, 82f, -48f, -70f, 4f, 2f, -5f, 4f, 3f, 1.0f),
        Pose(-3f, -1f, -1f, 0f, 58f, 60f, -38f, -84f, 4f, 2f, -5f, 4f, -3f, 1.0f)
    )

    val allPoses: List<Pose> = dancePoses + idlePoses + talkPoses
    val idleStartIdx = dancePoses.size
    val talkStartIdx = dancePoses.size + idlePoses.size

    fun renderPoseBitmap(pose: Pose, w: Int = 180, h: Int = 250): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.TRANSPARENT)

        val cx = w * 0.5f
        val topY = h * 0.08f + pose.bounceY

        // Relleno suave con gradiente para dar textura ASCII fina como en el video
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = LinearGradient(
                cx - 40f, topY, cx + 40f, h * 0.94f,
                intArrayOf(Color.rgb(85, 85, 85), Color.rgb(145, 145, 145), Color.rgb(75, 75, 75)),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        // Contorno más oscuro para definir la silueta limpia del video
        val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.4f
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
            color = Color.rgb(30, 30, 30)
        }
        val hairFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.rgb(55, 55, 55)
        }

        val hipX = cx + pose.hipDx
        val headX = cx + pose.headDx + pose.hipDx * 0.35f
        val headY = topY + 18f
        val neckBottomY = headY + 19f
        val shoulderX = cx + pose.hipDx * 0.45f
        val shoulderY = neckBottomY + 5f
        val waistY = shoulderY + 34f
        val hipY = waistY + 20f

        // 1. Cabello largo con caída natural y mechones
        val hairPath = Path().apply {
            moveTo(headX - 13f, headY - 6f)
            cubicTo(headX - 12f, headY - 22f, headX + 12f, headY - 22f, headX + 13f, headY - 6f)
            cubicTo(
                headX + 20f + pose.hairSwing * 0.6f, headY + 10f,
                headX + 22f + pose.hairSwing * 1.1f, shoulderY + 20f,
                headX + 16f + pose.hairSwing * 1.3f, waistY + 4f
            )
            quadTo(headX + 4f, waistY + 10f, headX - 16f + pose.hairSwing * 1.3f, waistY + 4f)
            cubicTo(
                headX - 22f + pose.hairSwing * 1.1f, shoulderY + 20f,
                headX - 20f + pose.hairSwing * 0.6f, headY + 10f,
                headX - 13f, headY - 6f
            )
            close()
        }
        canvas.drawPath(hairPath, hairFill)
        canvas.drawPath(hairPath, edgePaint)

        // 2. Cabeza ovalada estilizada + cuello delgado
        canvas.save()
        canvas.rotate(pose.headTiltDeg, headX, headY)
        canvas.drawOval(headX - 10f, headY - 13f, headX + 10f, headY + 13f, fillPaint)
        canvas.drawOval(headX - 10f, headY - 13f, headX + 10f, headY + 13f, edgePaint)
        canvas.restore()

        val neckPath = Path().apply {
            moveTo(headX - 4f, headY + 11f)
            lineTo(headX + 4f, headY + 11f)
            lineTo(shoulderX + 6f, shoulderY + 2f)
            lineTo(shoulderX - 6f, shoulderY + 2f)
            close()
        }
        canvas.drawPath(neckPath, fillPaint)

        // 3. Piernas anatómicas continuas (muslo más ancho -> rodilla -> pantorrilla -> pie)
        fun drawAnatomicalLeg(startX: Float, hipDeg: Float, kneeDeg: Float) {
            val thighLen = 46f
            val calfLen = 48f
            val r1 = Math.toRadians(90.0 + hipDeg)
            val kneeX = startX + (Math.cos(r1) * thighLen).toFloat()
            val kneeY = hipY + (Math.sin(r1) * thighLen).toFloat()
            val r2 = Math.toRadians(90.0 + hipDeg + kneeDeg)
            val ankleX = kneeX + (Math.cos(r2) * calfLen).toFloat()
            val ankleY = kneeY + (Math.sin(r2) * calfLen).toFloat()

            val nx1 = (-Math.sin(r1)).toFloat()
            val ny1 = (Math.cos(r1)).toFloat()
            val nx2 = (-Math.sin(r2)).toFloat()
            val ny2 = (Math.cos(r2)).toFloat()

            val legPath = Path().apply {
                moveTo(startX - nx1 * 9.5f, hipY - ny1 * 9.5f)
                quadTo(
                    (startX + kneeX) * 0.5f - nx1 * 7.5f,
                    (hipY + kneeY) * 0.5f - ny1 * 7.5f,
                    kneeX - nx1 * 5.2f,
                    kneeY - ny1 * 5.2f
                )
                quadTo(
                    (kneeX + ankleX) * 0.5f - nx2 * 6.0f,
                    (kneeY + ankleY) * 0.5f - ny2 * 6.0f,
                    ankleX - nx2 * 3.0f,
                    ankleY - ny2 * 3.0f
                )
                // Pie estilizado
                val footDir = if (hipDeg >= 0) 1f else -1f
                lineTo(ankleX + footDir * 9f, ankleY + 5f)
                lineTo(ankleX + nx2 * 3.0f, ankleY + ny2 * 3.0f)
                quadTo(
                    (kneeX + ankleX) * 0.5f + nx2 * 6.0f,
                    (kneeY + ankleY) * 0.5f + ny2 * 6.0f,
                    kneeX + nx1 * 5.2f,
                    kneeY + ny1 * 5.2f
                )
                quadTo(
                    (startX + kneeX) * 0.5f + nx1 * 7.5f,
                    (hipY + kneeY) * 0.5f + ny1 * 7.5f,
                    startX + nx1 * 9.5f,
                    hipY + ny1 * 9.5f
                )
                close()
            }
            canvas.drawPath(legPath, fillPaint)
            canvas.drawPath(legPath, edgePaint)
        }

        drawAnatomicalLeg(hipX - 9.5f, pose.leftHipDeg, pose.leftKneeDeg)
        drawAnatomicalLeg(hipX + 9.5f, pose.rightHipDeg, pose.rightKneeDeg)

        // 4. Torso femenino + vestido/falda acampanada con curvas Bézier
        val skirtW = 26f * pose.skirtFlare
        val torsoPath = Path().apply {
            moveTo(shoulderX - 17f, shoulderY)
            quadTo(shoulderX, shoulderY - 3f, shoulderX + 17f, shoulderY)
            cubicTo(
                shoulderX + 14f, shoulderY + 18f,
                hipX + 9f, waistY,
                hipX + skirtW, hipY + 20f
            )
            quadTo(hipX, hipY + 26f, hipX - skirtW, hipY + 20f)
            cubicTo(
                hipX - 9f, waistY,
                shoulderX - 14f, shoulderY + 18f,
                shoulderX - 17f, shoulderY
            )
            close()
        }
        canvas.drawPath(torsoPath, fillPaint)
        canvas.drawPath(torsoPath, edgePaint)

        // 5. Brazos continuos y delgados hasta las manos (sin bolas robóticas)
        fun drawAnatomicalArm(startX: Float, shoulderDeg: Float, elbowDeg: Float) {
            val upperLen = 28f
            val foreLen = 27f
            val baseAngle = if (startX < shoulderX) 180.0 - shoulderDeg else shoulderDeg.toDouble()
            val r1 = Math.toRadians(baseAngle)
            val elbowX = startX + (Math.cos(r1) * upperLen).toFloat()
            val elbowY = shoulderY + 3f - (Math.sin(r1) * upperLen).toFloat()
            val foreAngle = if (startX < shoulderX) baseAngle - elbowDeg else baseAngle + elbowDeg
            val r2 = Math.toRadians(foreAngle)
            val handX = elbowX + (Math.cos(r2) * foreLen).toFloat()
            val handY = elbowY - (Math.sin(r2) * foreLen).toFloat()

            val nx1 = (-Math.sin(r1)).toFloat()
            val ny1 = (-Math.cos(r1)).toFloat()
            val nx2 = (-Math.sin(r2)).toFloat()
            val ny2 = (-Math.cos(r2)).toFloat()

            val armPath = Path().apply {
                moveTo(startX - nx1 * 4.5f, shoulderY + 3f - ny1 * 4.5f)
                lineTo(elbowX - nx1 * 3.5f, elbowY - ny1 * 3.5f)
                lineTo(handX - nx2 * 2.4f, handY - ny2 * 2.4f)
                // Mano estilizada
                lineTo(handX + (Math.cos(r2) * 5f).toFloat(), handY - (Math.sin(r2) * 5f).toFloat())
                lineTo(handX + nx2 * 2.4f, handY + ny2 * 2.4f)
                lineTo(elbowX + nx1 * 3.5f, elbowY + ny1 * 3.5f)
                lineTo(startX + nx1 * 4.5f, shoulderY + 3f + ny1 * 4.5f)
                close()
            }
            canvas.drawPath(armPath, fillPaint)
            canvas.drawPath(armPath, edgePaint)
        }

        drawAnatomicalArm(shoulderX - 15f, pose.leftShoulderDeg, pose.leftElbowDeg)
        drawAnatomicalArm(shoulderX + 15f, pose.rightShoulderDeg, pose.rightElbowDeg)

        return bmp
    }

    fun poseIndicesForStyle(style: AsciiDancerEngine.DanceStyle): IntArray = when (style) {
        AsciiDancerEngine.DanceStyle.ROCK -> intArrayOf(4, 5, 2, 3, 12, 13, 1, 4)
        AsciiDancerEngine.DanceStyle.EDM -> intArrayOf(8, 9, 1, 2, 3, 8, 12, 13)
        AsciiDancerEngine.DanceStyle.URBANO -> intArrayOf(10, 11, 2, 3, 9, 10, 6, 7)
        AsciiDancerEngine.DanceStyle.LATINO -> intArrayOf(6, 7, 0, 1, 2, 3, 12, 13)
        AsciiDancerEngine.DanceStyle.CHILL -> intArrayOf(0, 1, 6, 7, 12, 13, 0, 2)
    }
}
