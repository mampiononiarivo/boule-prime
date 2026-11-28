package com.example.boule

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

class BlobView(ctx: Context) : View(ctx) {

    private val pointCount = 120
    private val spikeCount = 14
    private val fastDpPerSec = 700f

    private val dens = resources.displayMetrics.density
    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val binduPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val blobPath = Path()

    private var centerX = 0f
    private var centerY = 0f
    private var baseR = 0f
    private var time = 0f
    private var lastNanos = 0L

    private var size = 1f
    private var spike = 0f
    private var spikeTarget = 0f
    private var joy = 0f
    private var joyTarget = 0f
    private var lookX = 0f
    private var lookY = 0f

    private var touching = false
    private var likes = true
    private var touchX = 0f
    private var touchY = 0f
    private var lastTouchTime = 0L
    private var downTime = 0L
    private var speed = 0f
    private var moved = 0f

    // ---------- Sri Yantra : 9 triangles (mesures sur l'image, en pixels) ----------
    // ordre : 4 triangles pointe en haut (Shiva), 5 pointe en bas (Shakti)
    private val triApex = floatArrayOf(330f, 431f, 548f, 640f, 1175f, 803f, 1075f, 967f, 797f)
    private val triBase = floatArrayOf(862f, 966f, 803f, 735f, 630f, 432f, 538f, 867f, 732f)
    private val triHalf = floatArrayOf(404f, 291f, 145f, 57f, 404f, 225f, 280f, 50f, 40f)
    private val triSign = floatArrayOf(1f, 1f, 1f, 1f, -1f, -1f, -1f, -1f, -1f)
    private val triColor = intArrayOf(
        Color.rgb(76, 141, 255), Color.rgb(76, 141, 255),
        Color.rgb(255, 90, 79), Color.rgb(53, 208, 127),
        Color.rgb(76, 141, 255), Color.rgb(76, 141, 255),
        Color.rgb(255, 90, 79), Color.rgb(232, 232, 245),
        Color.rgb(255, 217, 59)
    )

    // 27 sommets 4D (x, y, z, w)
    private val vx = FloatArray(27)
    private val vy = FloatArray(27)
    private val vz = FloatArray(27)
    private val vw = FloatArray(27)

    private val segs = FloatArray(12)
    private val ringSegs = FloatArray(48 * 4)
    private val pOut = FloatArray(3)

    // rotations
    private var yaw = 0f
    private var phase4 = 0f
    private var c4 = 1f
    private var s4 = 0f
    private var cz4 = 1f
    private var sz4 = 0f
    private var cYaw = 1f
    private var sYaw = 0f
    private var cPit = 1f
    private var sPit = 0f
    private var amp4 = 0.5f
    private var pcx = 0f
    private var pcy = 0f
    private var unit = 1f

    init {
        bodyPaint.style = Paint.Style.FILL
        innerPaint.style = Paint.Style.FILL
        innerPaint.color = Color.argb(228, 12, 10, 28)

        glowPaint.style = Paint.Style.STROKE
        glowPaint.strokeCap = Paint.Cap.ROUND
        corePaint.style = Paint.Style.STROKE
        corePaint.strokeCap = Paint.Cap.ROUND
        ringPaint.style = Paint.Style.STROKE
        ringPaint.strokeCap = Paint.Cap.ROUND
        ringPaint.color = Color.rgb(200, 200, 225)
        binduPaint.style = Paint.Style.FILL

        for (k in 0 until 9) {
            val ay = (752f - triApex[k]) / 423f
            val by = (752f - triBase[k]) / 423f
            val h = triHalf[k] / 423f
            val z = (0.955f - h) * 0.55f
            val i = k * 3
            vx[i] = 0f;  vy[i] = ay;  vz[i] = z; vw[i] = triSign[k]
            vx[i + 1] = -h; vy[i + 1] = by; vz[i + 1] = z; vw[i + 1] = triSign[k]
            vx[i + 2] = h;  vy[i + 2] = by; vz[i + 2] = z; vw[i + 2] = triSign[k]
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        centerX = w / 2f
        centerY = h / 2f
        baseR = min(w, h) * 0.30f
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val now = e.eventTime
        val action = e.actionMasked
        if (action == MotionEvent.ACTION_DOWN) {
            val r = baseR * size
            touching = hypot(e.x - centerX, e.y - centerY) < r * 1.5f
            if (touching) {
                likes = Random.nextFloat() < 0.7f
                touchX = e.x
                touchY = e.y
                lastTouchTime = now
                downTime = now
                speed = 0f
                moved = 0f
            }
        } else if (action == MotionEvent.ACTION_MOVE) {
            if (touching) {
                val dtMs = max(1L, now - lastTouchTime).toFloat()
                val d = hypot(e.x - touchX, e.y - touchY)
                moved += d
                val inst = d / dens / dtMs * 1000f
                speed = speed * 0.6f + inst * 0.4f
                touchX = e.x
                touchY = e.y
                lastTouchTime = now
            }
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            if (touching && (now - downTime) < 160L && moved < 20f * dens) {
                spike = 1f
                size = max(0.85f, size - 0.1f)
            }
            touching = false
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        val nowNanos = System.nanoTime()
        val dt = if (lastNanos == 0L) 0.016f
        else min(0.05f, (nowNanos - lastNanos) / 1.0e9f)
        lastNanos = nowNanos
        time += dt
        updateState(dt)
        renderScene(canvas)
        postInvalidateOnAnimation()
    }

    private fun updateState(dt: Float) {
        if (touching) {
            speed *= exp(-dt * 5f)
            if (speed > fastDpPerSec) {
                spikeTarget = 1f
                joyTarget = 0f
                size = max(0.85f, size - dt * 0.15f)
            } else {
                spikeTarget = 0f
                joyTarget = 1f
                if (likes) {
                    size = min(1.6f, size + dt * 0.15f)
                }
            }
        } else {
            spikeTarget = 0f
            joyTarget = 0f
            size += (1f - size) * min(1f, dt * 0.15f)
        }

        val spikeRate = if (spikeTarget > spike) 12f else 2.5f
        spike += (spikeTarget - spike) * min(1f, dt * spikeRate)
        joy += (joyTarget - joy) * min(1f, dt * 4f)

        var tgx = sin(time * 0.5f) * 0.4f
        var tgy = cos(time * 0.37f) * 0.3f
        if (touching) {
            val dx = touchX - centerX
            val dy = touchY - centerY
            val m = max(1f, hypot(dx, dy))
            tgx = dx / m
            tgy = dy / m
        }
        lookX += (tgx - lookX) * min(1f, dt * 4f)
        lookY += (tgy - lookY) * min(1f, dt * 4f)

        yaw += dt * (0.45f + 2.6f * spike - 0.2f * joy)
        phase4 += dt * (0.35f + 0.9f * joy + 2.2f * spike)
    }

    private fun mix(a: Int, b: Int, f: Float): Int {
        val r = Color.red(a) + (Color.red(b) - Color.red(a)) * f
        val g = Color.green(a) + (Color.green(b) - Color.green(a)) * f
        val bl = Color.blue(a) + (Color.blue(b) - Color.blue(a)) * f
        return Color.rgb(r.toInt(), g.toInt(), bl.toInt())
    }

    // projection 4D -> 3D -> 2D ; resultat dans pOut (x, y, profondeur)
    private fun proj(x0: Float, y0: Float, z0: Float, w0: Float) {
        val x1 = x0 * c4 - w0 * s4
        val w1 = x0 * s4 + w0 * c4
        val z1 = z0 * cz4 - w1 * sz4
        val w2 = z0 * sz4 + w1 * cz4
        val k4 = 4f / (4f - w2)
        val x2 = x1 * k4
        val y2 = y0 * k4
        val z2 = z1 * k4
        val x3 = x2 * cYaw + z2 * sYaw
        val z3 = -x2 * sYaw + z2 * cYaw
        val y4 = y2 * cPit - z3 * sPit
        val z4 = y2 * sPit + z3 * cPit
        val f = 3.5f / (3.5f - z4)
        pOut[0] = pcx + x3 * f * unit
        pOut[1] = pcy - y4 * f * unit
        pOut[2] = z4
    }

    private fun renderScene(c: Canvas) {
        c.drawColor(Color.rgb(10, 8, 20))

        val rad = baseR * size
        val offX = if (touching) (touchX - centerX) * 0.06f * joy else 0f
        val offY = if (touching) (touchY - centerY) * 0.06f * joy else 0f
        val px = centerX + offX
        val py = centerY + offY
        val fingerAngle = if (touching) atan2(touchY - centerY, touchX - centerX) else 0f
        val breathe = 1f + 0.03f * sin(time * 2f)
        val wob = 0.03f + 0.04f * joy
        val twoPi = 2f * PI.toFloat()

        // ----- corps de la boule -----
        blobPath.reset()
        for (i in 0..pointCount) {
            val a = (i % pointCount) * (twoPi / pointCount)
            var r = rad * breathe * (1f - 0.1f * spike)
            r *= 1f + wob * sin(3f * a + time * 2f) + wob * 0.7f * sin(5f * a - time * 1.7f)
            if (touching) {
                val k = max(0f, cos(a - fingerAngle))
                r += rad * 0.12f * joy * k * k
            }
            val u = (a / twoPi) * spikeCount + time * 0.1f
            val fr = u - floor(u)
            val tri = 1f - abs(2f * fr - 1f)
            r += rad * 0.5f * spike * tri.pow(3)
            val x = px + r * cos(a)
            val y = py + r * sin(a)
            if (i == 0) blobPath.moveTo(x, y) else blobPath.lineTo(x, y)
        }
        blobPath.close()

        val calm = Color.rgb(91, 141, 239)
        val happy = Color.rgb(255, 143, 177)
        val angry = Color.rgb(229, 56, 59)
        bodyPaint.color = mix(mix(calm, happy, joy), angry, spike)
        c.drawPath(blobPath, bodyPaint)
        c.drawCircle(px, py, rad * 0.80f * breathe * (1f - 0.1f * spike), innerPaint)

        // ----- yantra 3D / 4D au centre (pas de visage) -----
        pcx = px
        pcy = py
        unit = rad * 0.74f
        amp4 = 0.35f + 0.25f * joy
        val th4 = phase4
        val ph4 = phase4 * 0.37f
        c4 = cos(th4)
        s4 = sin(th4)
        cz4 = cos(ph4)
        sz4 = sin(ph4)
        val yawAng = yaw + lookX * 0.5f
        val pitAng = 0.45f + 0.2f * sin(time * 0.7f) + lookY * 0.3f
        cYaw = cos(yawAng)
        sYaw = sin(yawAng)
        cPit = cos(pitAng)
        sPit = sin(pitAng)

        // cercle exterieur
        for (i in 0 until 48) {
            val a0 = i * (twoPi / 48f)
            val a1 = (i + 1) * (twoPi / 48f)
            proj(cos(a0), sin(a0), -0.05f, 0f)
            val ax = pOut[0]
            val ay = pOut[1]
            proj(cos(a1), sin(a1), -0.05f, 0f)
            ringSegs[i * 4] = ax
            ringSegs[i * 4 + 1] = ay
            ringSegs[i * 4 + 2] = pOut[0]
            ringSegs[i * 4 + 3] = pOut[1]
        }
        ringPaint.strokeWidth = max(1.5f, rad * 0.012f)
        ringPaint.alpha = 120
        c.drawLines(ringSegs, ringPaint)

        // les 9 triangles
        val glowW = rad * 0.05f * (1f + 0.6f * joy)
        val coreW = max(2f, rad * 0.016f * (1f + 0.4f * joy))
        for (k in 0 until 9) {
            val i = k * 3
            var depth = 0f
            var sx0 = 0f; var sy0 = 0f
            var sx1 = 0f; var sy1 = 0f
            var sx2 = 0f; var sy2 = 0f
            proj(vx[i], vy[i], vz[i], vw[i] * amp4)
            sx0 = pOut[0]; sy0 = pOut[1]; depth += pOut[2]
            proj(vx[i + 1], vy[i + 1], vz[i + 1], vw[i + 1] * amp4)
            sx1 = pOut[0]; sy1 = pOut[1]; depth += pOut[2]
            proj(vx[i + 2], vy[i + 2], vz[i + 2], vw[i + 2] * amp4)
            sx2 = pOut[0]; sy2 = pOut[1]; depth += pOut[2]
            depth /= 3f

            segs[0] = sx0; segs[1] = sy0; segs[2] = sx1; segs[3] = sy1
            segs[4] = sx1; segs[5] = sy1; segs[6] = sx2; segs[7] = sy2
            segs[8] = sx2; segs[9] = sy2; segs[10] = sx0; segs[11] = sy0

            val col = mix(triColor[k], angry, spike * 0.6f)
            val a = (190f + depth * 140f).coerceIn(110f, 255f).toInt()

            glowPaint.color = col
            glowPaint.alpha = (a * 0.28f).toInt()
            glowPaint.strokeWidth = glowW
            c.drawLines(segs, glowPaint)

            corePaint.color = col
            corePaint.alpha = a
            corePaint.strokeWidth = coreW
            c.drawLines(segs, corePaint)
        }

        // bindu (point central)
        proj(0f, 0f, 0.49f, 0f)
        binduPaint.color = Color.rgb(255, 70, 60)
        c.drawCircle(pOut[0], pOut[1], rad * 0.035f * (1f + 0.4f * sin(time * 4f)), binduPaint)
    }
}
