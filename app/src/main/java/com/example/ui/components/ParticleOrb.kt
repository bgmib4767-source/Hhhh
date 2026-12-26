package com.example.ui.components

import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.model.AssistantState
import com.example.ui.theme.AmberCore
import com.example.ui.theme.AmberListening
import com.example.ui.theme.PinkSpeaking
import com.example.ui.theme.PlumCore
import com.example.ui.theme.VioletThinking
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private const val MAX_PARTICLES = 5000
private const val MIN_PARTICLES = 2000
private const val BUCKET_COUNT = 6
private const val TRANSITION_SECONDS = 0.52f
private const val TWO_PI = (PI * 2.0).toFloat()

/**
 * Precomputed particle buffers & physics state. Zero allocations during render frames.
 */
private class ParticleFieldState {
    // Fibonacci sphere (Listening / Idle)
    val sphereX = FloatArray(MAX_PARTICLES)
    val sphereY = FloatArray(MAX_PARTICLES)
    val sphereZ = FloatArray(MAX_PARTICLES)
    val jitterX = FloatArray(MAX_PARTICLES)
    val jitterY = FloatArray(MAX_PARTICLES)
    val jitterZ = FloatArray(MAX_PARTICLES)
    val speckFlag = FloatArray(MAX_PARTICLES)
    val phase = FloatArray(MAX_PARTICLES)

    // Torus-knot mesh ribbon (p=2, q=3) (Thinking)
    val knotU = FloatArray(MAX_PARTICLES)
    val knotV = FloatArray(MAX_PARTICLES)
    val knotStrand = IntArray(MAX_PARTICLES)

    // Liquid blob spherical coords (Speaking)
    val blobNx = FloatArray(MAX_PARTICLES)
    val blobNy = FloatArray(MAX_PARTICLES)
    val blobNz = FloatArray(MAX_PARTICLES)
    val blobShell = FloatArray(MAX_PARTICLES)

    // Glitch transition horizontal tubes (4-5 stacked bands)
    val bandIndex = IntArray(MAX_PARTICLES)
    val bandAngle = FloatArray(MAX_PARTICLES)
    val bandRadOffset = FloatArray(MAX_PARTICLES)

    // Reusable bucket buffers for native drawPoints
    val bucketPts = Array(BUCKET_COUNT) { FloatArray(MAX_PARTICLES * 2) }
    val bucketCounts = IntArray(BUCKET_COUNT)
    val bucketPaints = Array(BUCKET_COUNT) { idx ->
        Paint().apply {
            isAntiAlias = true
            strokeCap = Paint.Cap.ROUND
            strokeWidth = when (idx) {
                0 -> 2.1f
                1 -> 2.6f
                2 -> 3.0f
                3 -> 3.5f
                4 -> 3.9f
                else -> 4.6f
            }
            xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
        }
    }

    // Dynamic animation state
    var simTime = 0f
    var smoothedAudio = 0f
    var fromState = AssistantState.IDLE
    var toState = AssistantState.IDLE
    var transitionProgress = 1f // 1f = settled on toState
    var activeCount = MAX_PARTICLES
    var fpsAccumFrames = 0
    var fpsAccumNanos = 0L
    var lastFps = 60
    var lastFrameNanos = 0L

    // Scratch RGB components (no Color allocations)
    var cr = 0
    var cg = 0
    var cb = 0

    init {
        val goldenAngle = (PI * (3.0 - sqrt(5.0))).toFloat()
        val ribbonRows = 10
        val numRibbons = 2
        var seed = 133791L
        fun nextRand(): Float {
            seed = seed * 6364136223846793005L + 1442695040888963407L
            return ((seed ushr 33).toFloat() / Int.MAX_VALUE.toFloat())
        }

        for (i in 0 until MAX_PARTICLES) {
            // 1. Fibonacci sphere + soft radial distribution for ragged grainy edge
            val t = (i + 0.5f) / MAX_PARTICLES
            val y = 1f - 2f * t
            val radiusAtY = sqrt((1f - y * y).coerceAtLeast(0f))
            val theta = goldenAngle * i
            val shellBias = 0.88f + 0.17f * nextRand()
            sphereX[i] = cos(theta) * radiusAtY * shellBias
            sphereY[i] = y * shellBias
            sphereZ[i] = sin(theta) * radiusAtY * shellBias

            // Per-dot jitter (~5% of radius)
            jitterX[i] = (nextRand() - 0.5f) * 0.11f
            jitterY[i] = (nextRand() - 0.5f) * 0.11f
            jitterZ[i] = (nextRand() - 0.5f) * 0.11f
            speckFlag[i] = if (nextRand() > 0.968f) 1f else 0f
            phase[i] = nextRand() * TWO_PI

            // 2. Torus knot ribbon indices (p=2, q=3) — clean rows of dots visible
            val strand = i % numRibbons
            val perStrand = i / numRibbons
            val row = perStrand % ribbonRows
            val along = perStrand / ribbonRows
            val uCount = (MAX_PARTICLES / (numRibbons * ribbonRows)).coerceAtLeast(1)
            knotStrand[i] = strand
            knotU[i] = (along.toFloat() / uCount.toFloat()) * TWO_PI + strand * (PI.toFloat() * 0.35f)
            knotV[i] = (row.toFloat() / (ribbonRows - 1).toFloat()) * 2f - 1f

            // 3. Speaking liquid blob points (dense shell + faint inner mist)
            val isCore = nextRand() < 0.12f
            blobShell[i] = if (isCore) 0.45f + 0.45f * nextRand() else 0.93f + 0.10f * nextRand()
            blobNx[i] = cos(theta) * radiusAtY
            blobNy[i] = y
            blobNz[i] = sin(theta) * radiusAtY

            // 4. Stacked horizontal glitch tubes (5 bands)
            bandIndex[i] = i % 5
            bandAngle[i] = nextRand() * TWO_PI
            bandRadOffset[i] = (nextRand() - 0.5f) * 0.12f
        }
    }

    fun requestState(newState: AssistantState) {
        if (newState == toState) return
        fromState = toState
        toState = newState
        transitionProgress = 0f
    }

    fun advance(frameNanos: Long, targetAudio: Float, onStats: (Int, Int) -> Unit) {
        val dt = if (lastFrameNanos == 0L) {
            0.016f
        } else {
            ((frameNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
        }
        lastFrameNanos = frameNanos
        simTime += dt

        // Smooth audio level
        val lerpRate = if (targetAudio > smoothedAudio) 14f else 6.5f
        smoothedAudio += (targetAudio - smoothedAudio) * (lerpRate * dt).coerceIn(0f, 1f)

        // Advance transition (~0.52 s ease in-out)
        if (transitionProgress < 1f) {
            transitionProgress = (transitionProgress + dt / TRANSITION_SECONDS).coerceAtMost(1f)
        }

        // FPS adaptation: lower particle count smoothly if below 50 FPS
        fpsAccumFrames++
        fpsAccumNanos += (dt * 1_000_000_000f).toLong()
        if (fpsAccumNanos >= 500_000_000L) {
            val measured = ((fpsAccumFrames * 1_000_000_000L) / fpsAccumNanos).toInt()
            lastFps = measured
            if (measured < 50 && activeCount > MIN_PARTICLES) {
                activeCount = (activeCount - 450).coerceAtLeast(MIN_PARTICLES)
            } else if (measured >= 57 && activeCount < MAX_PARTICLES) {
                activeCount = (activeCount + 250).coerceAtMost(MAX_PARTICLES)
            }
            onStats(lastFps, activeCount)
            fpsAccumFrames = 0
            fpsAccumNanos = 0L
        }
    }

    private fun easeInOut(t: Float): Float {
        return if (t < 0.5f) 4f * t * t * t else 1f - (-2f * t + 2f).let { it * it * it } / 2f
    }

    private fun rgbForState(state: AssistantState, out: IntArray) {
        when (state) {
            AssistantState.IDLE -> {
                out[0] = 175; out[1] = 148; out[2] = 118
            }
            AssistantState.LISTENING -> {
                out[0] = 255; out[1] = 181; out[2] = 71 // #FFB547
            }
            AssistantState.THINKING -> {
                out[0] = 167; out[1] = 139; out[2] = 250 // #A78BFA
            }
            AssistantState.SPEAKING -> {
                out[0] = 244; out[1] = 114; out[2] = 182 // #F472B6
            }
        }
    }

    private val fromRgb = IntArray(3)
    private val toRgb = IntArray(3)

    private fun packArgb(a: Int, r: Int, g: Int, b: Int): Int {
        return ((a.coerceIn(0, 255)) shl 24) or
            ((r.coerceIn(0, 255)) shl 16) or
            ((g.coerceIn(0, 255)) shl 8) or
            (b.coerceIn(0, 255))
    }

    private fun configurePaints(densityScale: Float, easeT: Float, dimFactor: Float) {
        rgbForState(fromState, fromRgb)
        rgbForState(toState, toRgb)
        cr = (fromRgb[0] + (toRgb[0] - fromRgb[0]) * easeT).toInt()
        cg = (fromRgb[1] + (toRgb[1] - fromRgb[1]) * easeT).toInt()
        cb = (fromRgb[2] + (toRgb[2] - fromRgb[2]) * easeT).toInt()

        val ds = densityScale.coerceIn(1f, 3.2f)
        // Bucket 0: deep dim mist
        bucketPaints[0].strokeWidth = 1.15f * ds
        bucketPaints[0].color = packArgb((56 * dimFactor).toInt(), (cr * 0.65f).toInt(), (cg * 0.55f).toInt(), (cb * 0.65f).toInt())
        // Bucket 1: soft mid grain
        bucketPaints[1].strokeWidth = 1.35f * ds
        bucketPaints[1].color = packArgb((108 * dimFactor).toInt(), (cr * 0.88f).toInt(), (cg * 0.82f).toInt(), (cb * 0.88f).toInt())
        // Bucket 2: primary body dot
        bucketPaints[2].strokeWidth = 1.55f * ds
        bucketPaints[2].color = packArgb((165 * dimFactor).toInt(), cr, cg, cb)
        // Bucket 3: bright accent / overlap
        bucketPaints[3].strokeWidth = 1.85f * ds
        bucketPaints[3].color = packArgb((215 * dimFactor).toInt(), (cr + 30), (cg + 26), (cb + 28))
        // Bucket 4: hot rim / crescent highlight
        bucketPaints[4].strokeWidth = 2.05f * ds
        bucketPaints[4].color = packArgb((245 * dimFactor).toInt(), (cr + 70), (cg + 66), (cb + 72))
        // Bucket 5: cool white speckles / intense highlight peaks
        bucketPaints[5].strokeWidth = 2.25f * ds
        bucketPaints[5].color = packArgb((250 * dimFactor).toInt(), 238, 244, 255)
    }

    private fun pushPoint(bucket: Int, x: Float, y: Float) {
        val count = bucketCounts[bucket]
        if (count + 1 < bucketPts[bucket].size) {
            bucketPts[bucket][count] = x
            bucketPts[bucket][count + 1] = y
            bucketCounts[bucket] = count + 2
        }
    }

    // Inline 3D smooth pseudo-noise for Speaking liquid blob (no allocations)
    private fun blobNoise(x: Float, y: Float, z: Float, t: Float): Float {
        val n1 = sin(x * 2.4f + t * 1.1f) * cos(y * 2.1f - t * 0.85f)
        val n2 = sin(z * 2.8f + t * 0.95f) * sin((x + y) * 1.9f - t * 0.65f)
        val n3 = cos((y - z) * 3.1f + t * 1.25f) * sin(x * 1.7f)
        return (n1 + n2 * 0.7f + n3 * 0.45f) * 0.46f
    }

    // Computes state position into 3-float scratch array [x, y, z] + returns bucket 0..5
    private val posA = FloatArray(3)
    private val posB = FloatArray(3)

    private fun computeStatePoint(
        state: AssistantState,
        i: Int,
        t: Float,
        audio: Float,
        out: FloatArray
    ): Int {
        return when (state) {
            AssistantState.IDLE -> {
                val breathe = 0.86f + 0.035f * sin(t * 1.15f)
                val rotY = t * 0.16f
                val cy = cos(rotY); val sy = sin(rotY)
                val j = 0.35f + 0.15f * sin(t * 0.9f + phase[i])
                val x0 = (sphereX[i] + jitterX[i] * j) * breathe
                val y0 = (sphereY[i] + jitterY[i] * j) * breathe
                val z0 = (sphereZ[i] + jitterZ[i] * j) * breathe
                val rx = x0 * cy + z0 * sy
                val rz = -x0 * sy + z0 * cy
                out[0] = rx; out[1] = y0; out[2] = rz
                if (speckFlag[i] > 0.5f && rz > 0.35f) 3 else if (rz > 0.2f) 1 else 0
            }

            AssistantState.LISTENING -> {
                val pulse = 1.0f + audio * 0.20f + 0.025f * sin(t * 2.2f)
                val jitterAmp = 0.92f + audio * 1.55f
                val rotY = t * 0.38f
                val rotX = 0.22f * sin(t * 0.29f)
                val cy = cos(rotY); val sy = sin(rotY)
                val cx = cos(rotX); val sx = sin(rotX)

                // Diagonal ripple stripes drifting across surface
                val diag = sphereX[i] * 3.8f + sphereY[i] * 3.2f - t * 2.4f
                val ripple = sin(diag * 2.2f) * 0.022f

                val x0 = (sphereX[i] + jitterX[i] * jitterAmp) * (pulse + ripple)
                val y0 = (sphereY[i] + jitterY[i] * jitterAmp) * (pulse + ripple)
                val z0 = (sphereZ[i] + jitterZ[i] * jitterAmp) * (pulse + ripple)

                val rx = x0 * cy + z0 * sy
                val rz1 = -x0 * sy + z0 * cy
                val ry = y0 * cx - rz1 * sx
                val rz = y0 * sx + rz1 * cx

                out[0] = rx; out[1] = ry; out[2] = rz

                // Moving bright crescent on rotating side + cool white speckles
                val crescentLight = rx * 0.72f - ry * 0.35f + rz * 0.60f
                val edgeFactor = sqrt((rx * rx + ry * ry).coerceAtMost(1.3f))
                val isSpeckle = speckFlag[i] > 0.5f && rz > -0.15f
                val stripeHighlight = if (sin(diag * 2.2f) > 0.68f) 1 else 0
                when {
                    isSpeckle -> 5
                    crescentLight > 0.80f && edgeFactor > 0.55f -> 4
                    crescentLight > 0.50f || (stripeHighlight == 1 && rz > 0f) -> 3
                    edgeFactor > 0.68f && rz > -0.2f -> 2
                    rz < -0.25f && edgeFactor < 0.62f -> 0 // dark see-through core
                    else -> 1
                }
            }

            AssistantState.THINKING -> {
                // Torus-knot strips (p = 2, q = 3): round loops on left, sharp pointed tips on right
                val flow = t * 0.62f
                val u = knotU[i] + flow
                val v = knotV[i]
                val strand = knotStrand[i]

                // Classic (p=2, q=3) torus knot curve
                val cos3u = cos(3f * u)
                val sin3u = sin(3f * u)
                val cos2u = cos(2f * u)
                val sin2u = sin(2f * u)

                val major = 0.62f + 0.30f * cos3u
                var kx = major * cos2u
                var ky = major * sin2u
                var kz = 0.34f * sin3u

                // Sculpt round loops on left (kx < 0) and sharper pinched tips on right (kx > 0)
                val rightness = (kx / 0.92f).coerceIn(-1f, 1f)
                val taper = (1f - (rightness.coerceAtLeast(0f) * 0.92f)).coerceIn(0.06f, 1f)
                if (kx > 0.1f) {
                    kx *= 1.0f + 0.16f * rightness
                    ky *= (1f - 0.18f * rightness)
                }

                // Ribbon normal offset along v (rows of dots visible across width)
                val twist = u * 1.5f + strand * 1.4f + t * 0.7f
                val ribbonHalfWidth = 0.17f * taper * (1f + 0.08f * sin(t * 2.1f))
                val nx = cos(twist) * cos2u
                val ny = cos(twist) * sin2u
                val nz = sin(twist)

                val x0 = kx + nx * v * ribbonHalfWidth
                val y0 = ky + ny * v * ribbonHalfWidth
                val z0 = kz + nz * v * ribbonHalfWidth

                // Slow 3D rotation
                val rotY = t * 0.44f
                val rotX = 0.38f + 0.18f * sin(t * 0.32f)
                val cy = cos(rotY); val sy = sin(rotY)
                val cx = cos(rotX); val sx = sin(rotX)

                val rx = x0 * cy + z0 * sy
                val rz1 = -x0 * sy + z0 * cy
                val ry = y0 * cx - rz1 * sx
                val rz = y0 * sx + rz1 * cx

                out[0] = rx * 0.98f; out[1] = ry * 0.98f; out[2] = rz * 0.98f

                // Brighter where ribbons overlap (near origin/crossings) and at edges/tips
                val edgeRow = abs(v)
                val crossingGlow = (1f - sqrt(kx * kx + ky * ky).coerceAtMost(1f)).coerceIn(0f, 1f)
                when {
                    taper < 0.22f && rz > -0.1f -> 5
                    crossingGlow > 0.55f || edgeRow > 0.85f -> 4
                    rz > 0.18f -> 3
                    rz > -0.1f -> 2
                    else -> 1
                }
            }

            AssistantState.SPEAKING -> {
                val nx = blobNx[i]
                val ny = blobNy[i]
                val nz = blobNz[i]
                val shell = blobShell[i]

                // Deform outline by slow 3D noise; nearly round when quiet, bulging with louder voice
                val deformStrength = 0.045f + audio * 0.30f
                val n = blobNoise(nx, ny, nz, t * 1.45f)
                val r = shell * (0.94f + n * deformStrength + audio * 0.12f)

                val rotY = t * 0.24f
                val cy = cos(rotY); val sy = sin(rotY)
                val x0 = nx * r; val y0 = ny * r; val z0 = nz * r
                val rx = x0 * cy + z0 * sy
                val rz = -x0 * sy + z0 * cy

                out[0] = rx; out[1] = y0; out[2] = rz

                // Soft darker horizontal band sometimes crosses the middle
                val bandY = sin(t * 0.72f) * 0.42f
                val inDarkBand = abs(y0 - bandY) < 0.11f && sin(t * 0.38f) > -0.1f

                // Thin very bright rim strongest at upper right (rx > 0, y0 < 0)
                val xyDist = sqrt(rx * rx + y0 * y0)
                val isRim = xyDist > 0.81f * (0.94f + audio * 0.10f)
                val upperRight = (rx * 0.7f - y0 * 0.72f) > 0.26f

                when {
                    shell < 0.90f -> 0 // dark plum core
                    inDarkBand && !isRim -> 0
                    isRim && upperRight -> 5
                    isRim && rz > -0.35f -> 4
                    isRim -> 3
                    rz > 0.45f && upperRight -> 2
                    else -> 1
                }
            }
        }
    }

    fun render(canvas: android.graphics.Canvas, width: Float, height: Float, density: Float) {
        val cx = width * 0.5f
        val cy = height * 0.5f
        val radius = width.coerceAtMost(height) * 0.34f
        val t = simTime
        val audio = smoothedAudio
        val easeT = easeInOut(transitionProgress)
        val dimFactor = if (toState == AssistantState.IDLE && transitionProgress >= 1f) 0.58f else 1f

        configurePaints(density, easeT, dimFactor)

        for (b in 0 until BUCKET_COUNT) {
            bucketCounts[b] = 0
        }

        val transitioning = transitionProgress < 1f
        val isGlitchBandMorph = transitioning && (
            (fromState == AssistantState.LISTENING && toState == AssistantState.THINKING) ||
                (fromState == AssistantState.THINKING && toState == AssistantState.SPEAKING)
            )
        val isDissolveMorph = transitioning &&
            fromState == AssistantState.SPEAKING && toState == AssistantState.LISTENING

        // Bell curve peaking mid-transition for glitch bands
        val glitchAmt = if (isGlitchBandMorph) sin(easeT * PI.toFloat()) else 0f
        val dissolveAmt = if (isDissolveMorph) sin(easeT * PI.toFloat()) else 0f

        for (i in 0 until activeCount) {
            val bucketA = computeStatePoint(fromState, i, t, audio, posA)
            val bucketB = if (transitioning) computeStatePoint(toState, i, t, audio, posB) else bucketA

            var x: Float
            var y: Float
            var z: Float
            var bucket: Int

            if (!transitioning) {
                x = posA[0]; y = posA[1]; z = posA[2]
                bucket = bucketA
            } else if (isGlitchBandMorph) {
                // Collapse into 5 stacked horizontal glitch tubes mid-transition
                val bIdx = bandIndex[i]
                val bandY = -0.68f + bIdx * 0.34f + 0.03f * sin(t * 9f + bIdx * 1.7f)
                val slide = sin(t * 14f + bIdx * 2.1f) * 0.14f
                val bandX = cos(bandAngle[i] + t * 2.6f * (if (bIdx % 2 == 0) 1f else -1f)) * (0.92f + bandRadOffset[i]) + slide
                val bandZ = sin(bandAngle[i] + t * 2.6f) * 0.16f

                val baseX = posA[0] + (posB[0] - posA[0]) * easeT
                val baseY = posA[1] + (posB[1] - posA[1]) * easeT
                val baseZ = posA[2] + (posB[2] - posA[2]) * easeT

                x = baseX + (bandX - baseX) * glitchAmt
                y = baseY + (bandY - baseY) * glitchAmt
                z = baseZ + (bandZ - baseZ) * glitchAmt
                bucket = if (glitchAmt > 0.45f) {
                    if (bIdx == 1 || bIdx == 3) 4 else 2
                } else {
                    if (easeT < 0.5f) bucketA else bucketB
                }
            } else if (isDissolveMorph) {
                // Rim dissolves into grain while dimming and returning to amber
                val burst = 1f + dissolveAmt * 0.16f
                x = (posA[0] + (posB[0] - posA[0]) * easeT) * burst + jitterX[i] * dissolveAmt * 1.6f
                y = (posA[1] + (posB[1] - posA[1]) * easeT) * burst + jitterY[i] * dissolveAmt * 1.6f
                z = (posA[2] + (posB[2] - posA[2]) * easeT) * burst
                bucket = if (dissolveAmt > 0.35f) (bucketB - 1).coerceAtLeast(0) else bucketB
            } else {
                x = posA[0] + (posB[0] - posA[0]) * easeT
                y = posA[1] + (posB[1] - posA[1]) * easeT
                z = posA[2] + (posB[2] - posA[2]) * easeT
                bucket = if (easeT < 0.5f) bucketA else bucketB
            }

            // Soft perspective projection
            val persp = 1f / (1f - z * 0.22f)
            val sx = cx + x * radius * persp
            val sy = cy + y * radius * persp

            pushPoint(bucket, sx, sy)
        }

        for (b in 0 until BUCKET_COUNT) {
            val count = bucketCounts[b]
            if (count > 0) {
                canvas.drawPoints(bucketPts[b], 0, count, bucketPaints[b])
            }
        }
    }
}

@Composable
fun ParticleOrb(
    state: AssistantState,
    audioLevel: Float,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    onStats: (fps: Int, particles: Int) -> Unit = { _, _ -> }
) {
    val field = remember { ParticleFieldState() }
    val frameTick = remember { mutableLongStateOf(0L) }
    val currentAudio by rememberUpdatedState(audioLevel)
    val currentOnStats by rememberUpdatedState(onStats)
    val lifecycleOwner = LocalLifecycleOwner.current
    val isVisible = remember { androidx.compose.runtime.mutableStateOf(true) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            isVisible.value = when (event) {
                Lifecycle.Event.ON_RESUME, Lifecycle.Event.ON_START -> true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> false
                else -> isVisible.value
            }
            if (!isVisible.value) {
                field.lastFrameNanos = 0L
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(state) {
        field.requestState(state)
    }

    LaunchedEffect(isVisible.value) {
        if (!isVisible.value) return@LaunchedEffect
        while (true) {
            withFrameNanos { frameNanos ->
                field.advance(frameNanos, currentAudio, currentOnStats)
                frameTick.longValue = frameNanos
            }
        }
    }

    val haloColor = when (state) {
        AssistantState.IDLE -> Color(0x18FFB547)
        AssistantState.LISTENING -> AmberListening.copy(alpha = 0.24f)
        AssistantState.THINKING -> VioletThinking.copy(alpha = 0.24f)
        AssistantState.SPEAKING -> PinkSpeaking.copy(alpha = 0.28f)
    }

    val coreColor = when (state) {
        AssistantState.IDLE -> Color(0x33160E07)
        AssistantState.LISTENING -> AmberCore.copy(alpha = 0.72f)
        AssistantState.THINKING -> Color(0x44160C2E)
        AssistantState.SPEAKING -> PlumCore.copy(alpha = 0.78f)
    }

    val stateDesc = when (state) {
        AssistantState.IDLE -> "JARVIS orb, idle. Tap to speak."
        AssistantState.LISTENING -> "JARVIS orb, listening. Tap to stop."
        AssistantState.THINKING -> "JARVIS orb, thinking. Tap to cancel."
        AssistantState.SPEAKING -> "JARVIS orb, speaking. Tap to interrupt."
    }

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .testTag("particle_orb")
            .semantics { contentDescription = stateDesc }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onTap
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Read frame tick so Canvas invalidates every frame without recomposing Compose tree
            @Suppress("UNUSED_EXPRESSION")
            frameTick.longValue

            val center = androidx.compose.ui.geometry.Offset(size.width * 0.5f, size.height * 0.5f)
            val glowRadius = size.minDimension * 0.48f

            // Soft radial halo behind orb
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(haloColor, Color.Transparent),
                    center = center,
                    radius = glowRadius
                ),
                radius = glowRadius,
                center = center
            )

            // See-through dark core (dark brown for listening, dark plum for speaking)
            val coreRadius = size.minDimension * (0.24f + field.smoothedAudio * 0.04f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(coreColor, Color.Transparent),
                    center = center,
                    radius = coreRadius
                ),
                radius = coreRadius,
                center = center
            )

            // Additive particle system via reused FloatArrays + native drawPoints
            field.render(
                canvas = drawContext.canvas.nativeCanvas,
                width = size.width,
                height = size.height,
                density = density
            )
        }
    }
}
