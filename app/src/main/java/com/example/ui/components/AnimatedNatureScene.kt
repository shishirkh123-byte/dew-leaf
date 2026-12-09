package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.example.R
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Crystal-clear, zero-seam AGSL live river & foliage shader:
 * - No fract() resets or double-exposure crossfades (pure infinite continuous wave harmonics).
 * - Color-key + spatial valley segmentation preserves every rock, root, grass blade, and trunk 100% sharp.
 * - Directional downstream wave refraction + sparkling Fresnel crests flow smoothly without end.
 */
private const val NATURE_LIVE_AGSL = """
    uniform shader contents;
    uniform float2 iResolution;
    uniform float iTime;
    uniform float isNight;

    // Smooth color-key water detector so rocks, moss, grass, and tree roots are NEVER warped or cut.
    float detectWaterColor(half3 rgb, float2 uv) {
        float r = float(rgb.r);
        float g = float(rgb.g);
        float b = float(rgb.b);
        float luma = r * 0.299 + g * 0.587 + b * 0.114;

        // Water is predominantly cool cyan/blue relative to warm green/brown grass & mossy rocks
        float blueOverRed = smoothstep(-0.02, 0.075, b - r);
        float blueOverGreen = smoothstep(-0.05, 0.050, b - g * 0.94);
        float coolWater = blueOverRed * blueOverGreen * smoothstep(0.08, 0.22, luma);

        // Golden sun / silver moon glare on the water inside the open river channel (rejects green grass)
        float notGreenFoliage = 1.0 - smoothstep(0.06, 0.18, g - max(r, b));
        float inOpenChannel = smoothstep(0.40, 0.56, uv.x + (uv.y - 0.54) * 0.36);
        float riverGlare = smoothstep(0.52, 0.76, luma) * smoothstep(-0.26, -0.04, b - r) * notGreenFoliage * inOpenChannel;

        return clamp(max(coolWater, riverGlare), 0.0, 1.0);
    }

    // Smooth spatial envelope covering the entire river valley including the distant upper bend.
    float detectRiverValley(float2 uv) {
        float horizonY = mix(0.520, 0.555, isNight);
        float topEdge = smoothstep(horizonY, horizonY + 0.025, uv.y);
        float leftLimit = mix(0.46, 0.24, smoothstep(0.52, 0.92, uv.y));
        float leftEdge = smoothstep(leftLimit - 0.08, leftLimit + 0.04, uv.x);
        float bottomEdge = mix(
            1.0 - smoothstep(0.95, 1.0, uv.y) * (1.0 - smoothstep(0.32, 0.55, uv.x)),
            1.0 - smoothstep(0.88, 0.98, uv.y),
            isNight
        );
        return topEdge * leftEdge * bottomEdge;
    }

    // Continuous multi-harmonic downstream wave gradient in true 3D perspective (never resets).
    float2 riverWaveGrad(float2 uv, float t) {
        float dz = max(uv.y - 0.46, 0.045);
        float pY = -1.0 / dz;
        float pX = (uv.x - mix(0.68, 0.72, isNight)) / dz;

        float a = pY * 4.2 - t * 3.0 + sin(pX * 3.1 + t * 0.85) * 1.1;
        float b = pY * 7.4 - t * 4.3 + cos(pX * 5.2 - t * 1.15) * 0.9;
        float c = (pX * 3.6 + pY * 9.8) - t * 5.4;
        float d = (pX * -3.2 + pY * 11.2) - t * 4.7;

        float gx = cos(a) * 0.35 + sin(b) * 0.25 + cos(c) * 0.22 - cos(d) * 0.18;
        float gy = sin(a) * 0.40 + cos(b) * 0.30 + sin(c) * 0.18 + sin(d) * 0.12;
        return float2(gx, gy);
    }

    half4 main(float2 fragCoord) {
        float2 safeRes = max(iResolution, float2(1.0));
        float2 uv = fragCoord / safeRes;

        half4 baseCol = contents.eval(clamp(fragCoord, float2(0.0), safeRes - float2(1.0)));

        // 1. Subtle high-canopy leaf breeze strictly in outer upper-right foliage (trunk locked solid)
        float canopyMask = (1.0 - smoothstep(0.12, 0.34, uv.y)) * smoothstep(0.28, 0.50, uv.x);
        if (canopyMask > 0.01 && uv.y < 0.36) {
            float2 leafShift = float2(
                sin(iTime * 1.15 + uv.y * 8.0 + uv.x * 5.5) * 1.35,
                cos(iTime * 0.85 + uv.x * 6.0) * 0.60
            ) * canopyMask;
            return contents.eval(clamp(fragCoord + leafShift, float2(0.0), safeRes - float2(1.0)));
        }

        // 2. River mask = valley envelope * pixel color water detector
        float valley = detectRiverValley(uv);
        if (valley < 0.01) {
            return baseCol;
        }

        float colorWater = detectWaterColor(baseCol.rgb, uv);
        float waterMask = valley * colorWater;
        if (waterMask < 0.01) {
            return baseCol;
        }

        // 3. Crystal-clear continuous liquid refraction (capped micro-displacement + rock edge safety)
        float persp = mix(0.45, 1.15, smoothstep(0.52, 0.96, uv.y));
        float dz = max(uv.y - 0.46, 0.045);
        float pY = -1.0 / dz;
        float2 grad = riverWaveGrad(uv, iTime);

        float2 offsetPx = float2(grad.x * 2.6, grad.y * 1.6) * persp * waterMask;
        float2 sampleCoord = clamp(fragCoord + offsetPx, float2(0.0), safeRes - float2(1.0));
        half4 refracted = contents.eval(sampleCoord);

        // Verify refracted sample is ALSO water so non-water rocks/moss never bleed across shorelines
        float sampleIsWater = detectWaterColor(refracted.rgb, sampleCoord / safeRes);
        half4 crystalWater = mix(baseCol, refracted, half(sampleIsWater * waterMask));

        // 4. Continuous downstream shimmer & sparkling wave crests (no cuts, infinite perspective flow)
        float flowBand1 = sin(pY * 8.5 - iTime * 3.8 + grad.x * 1.5);
        float flowBand2 = sin(pY * 14.0 - iTime * 5.1 - grad.y * 1.3);
        float crest = smoothstep(0.32, 0.98, (flowBand1 * 0.55 + flowBand2 * 0.45) * 0.5 + 0.5);
        float microSparkle = pow(max(0.0, grad.x * 0.5 + grad.y * 0.5), 3.0);

        float reflectCenter = mix(0.67, 0.72, isNight);
        float reflectCorridor = exp(-pow((uv.x - reflectCenter) / 0.22, 2.0));
        float ambientCurrent = 0.34 + 0.66 * reflectCorridor;

        half3 glintTint = mix(half3(1.0, 0.96, 0.80), half3(0.75, 0.91, 1.0), half(isNight));
        float shimmerAmount = (crest * 0.070 + microSparkle * 0.14 * reflectCorridor) * ambientCurrent * waterMask;
        crystalWater.rgb += glintTint * half(shimmerAmount);

        return crystalWater;
    }
"""

private data class PhotoFallingLeaf(
    var xRatio: Float,
    var yRatio: Float,
    val spawnXRatio: Float,
    val spawnYRatio: Float,
    val sizeDp: Float,
    val fallSpeed: Float,
    val windDriftX: Float,
    val flutterAmpPx: Float,
    val flutterFreq: Float,
    val phase: Float,
    var rotationDeg: Float,
    val rotationSpeed: Float,
    val tumbleFreq: Float,
    val depthAlpha: Float,
    val tintSeed: Int
)

private data class Firefly(
    val baseXRatio: Float,
    val baseYRatio: Float,
    val wanderRadiusXRatio: Float,
    val wanderRadiusYRatio: Float,
    val speedX: Float,
    val speedY: Float,
    val movePhase: Float,
    val pulseFreq: Float,
    val pulsePhase: Float,
    val radiusDp: Float
)

@Composable
fun AnimatedNatureScene(
    isNight: Boolean,
    animate: Boolean = true,
    modifier: Modifier = Modifier
) {
    var timeSec by remember { mutableFloatStateOf(0f) }
    val leafBitmap = ImageBitmap.imageResource(id = R.drawable.img_leaf_alpha)
    val fireflyGlowBitmap = remember { createSoftBokehBitmap() }

    val fallingLeaves = remember {
        val rng = Random(2026)
        List(18) { i ->
            val spawnX = 0.08f + rng.nextFloat() * 0.62f
            val spawnY = 0.02f + rng.nextFloat() * 0.22f
            val depth = 0.58f + rng.nextFloat() * 0.42f
            PhotoFallingLeaf(
                xRatio = (spawnX + rng.nextFloat() * 0.20f).coerceAtMost(0.94f),
                yRatio = spawnY + (i / 18f) * 0.78f,
                spawnXRatio = spawnX,
                spawnYRatio = spawnY,
                sizeDp = (15f + rng.nextFloat() * 14f) * depth,
                fallSpeed = (0.022f + rng.nextFloat() * 0.022f) * depth,
                windDriftX = 0.006f + rng.nextFloat() * 0.012f,
                flutterAmpPx = 12f + rng.nextFloat() * 20f,
                flutterFreq = 1.05f + rng.nextFloat() * 0.9f,
                phase = rng.nextFloat() * (2f * PI.toFloat()),
                rotationDeg = rng.nextFloat() * 360f,
                rotationSpeed = (rng.nextFloat() - 0.5f) * 60f,
                tumbleFreq = 1.3f + rng.nextFloat() * 1.4f,
                depthAlpha = 0.62f + depth * 0.34f,
                tintSeed = i % 3
            )
        }
    }

    val fireflies = remember {
        val rng = Random(786)
        List(11) {
            Firefly(
                baseXRatio = 0.08f + rng.nextFloat() * 0.84f,
                baseYRatio = 0.45f + rng.nextFloat() * 0.42f,
                wanderRadiusXRatio = 0.045f + rng.nextFloat() * 0.065f,
                wanderRadiusYRatio = 0.03f + rng.nextFloat() * 0.045f,
                speedX = 0.35f + rng.nextFloat() * 0.45f,
                speedY = 0.45f + rng.nextFloat() * 0.55f,
                movePhase = rng.nextFloat() * 6.28f,
                pulseFreq = 1.1f + rng.nextFloat() * 1.4f,
                pulsePhase = rng.nextFloat() * 6.28f,
                radiusDp = 2.0f + rng.nextFloat() * 1.5f
            )
        }
    }

    // Pause ticker automatically while browsing a webpage so WebView gets 100% of 144Hz GPU/CPU
    LaunchedEffect(animate) {
        if (!animate) return@LaunchedEffect
        var lastNanos = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
            lastNanos = now
            timeSec += dt

            for (idx in fallingLeaves.indices) {
                val leaf = fallingLeaves[idx]
                leaf.yRatio += leaf.fallSpeed * dt
                leaf.xRatio += leaf.windDriftX * dt
                leaf.rotationDeg += leaf.rotationSpeed * dt
                if (leaf.yRatio > 0.94f || leaf.xRatio > 1.04f) {
                    leaf.yRatio = leaf.spawnYRatio
                    leaf.xRatio = leaf.spawnXRatio
                }
            }
        }
    }

    val runtimeShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(NATURE_LIVE_AGSL) }.getOrNull()
        } else null
    }

    val sunTintFilter = remember(isNight) {
        val tint = if (isNight) Color(0xFF93C5FD) else Color(0xFFFEF08A)
        ColorFilter.tint(tint, BlendMode.SrcIn)
    }
    val leafTintFilters = remember(isNight) {
        val alpha = if (isNight) 0.42f else 0.22f
        val colors = if (isNight) {
            listOf(Color(0xFF6EE7B7), Color(0xFF93C5FD), Color(0xFFA7F3D0))
        } else {
            listOf(Color(0xFFFFE082), Color(0xFFD9F99D), Color(0xFFFCD34D))
        }
        colors.map { ColorFilter.tint(it.copy(alpha = alpha), BlendMode.SrcAtop) }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(if (isNight) Color(0xFF040812) else Color(0xFF8EC5E8))
    ) {
        // 1. Rock-solid stationary landscape with crystal-clear, color-masked infinite flowing water AGSL shader
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (animate && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && runtimeShader != null) {
                        renderEffect = buildShaderEffect(
                            shader = runtimeShader,
                            width = size.width,
                            height = size.height,
                            timeSec = timeSec,
                            isNight = isNight
                        )
                    } else {
                        renderEffect = null
                    }
                }
        ) {
            Crossfade(
                targetState = isNight,
                animationSpec = tween(durationMillis = 600),
                label = "natureBackdropCrossfade"
            ) { nightMode ->
                Image(
                    painter = painterResource(
                        id = if (nightMode) {
                            R.drawable.img_nature_night_1796718588818
                        } else {
                            R.drawable.img_nature_day_v2_1796719606634
                        }
                    ),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // 2. Zero-allocation 144Hz atmospheric overlay: sun/moon bloom, soft bokeh fireflies (night), photorealistic oak leaves
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (!animate) return@Canvas
            drawSunbeamShimmer(isNight, timeSec, fireflyGlowBitmap, sunTintFilter)
            if (isNight) {
                drawNightFireflies(timeSec, fireflies, fireflyGlowBitmap)
            }
            drawPhotoFallingLeaves(timeSec, fallingLeaves, leafBitmap, leafTintFilters)
        }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun buildShaderEffect(
    shader: RuntimeShader,
    width: Float,
    height: Float,
    timeSec: Float,
    isNight: Boolean
): androidx.compose.ui.graphics.RenderEffect {
    shader.setFloatUniform("iResolution", width.coerceAtLeast(1f), height.coerceAtLeast(1f))
    shader.setFloatUniform("iTime", timeSec)
    shader.setFloatUniform("isNight", if (isNight) 1f else 0f)
    return RenderEffect.createRuntimeShaderEffect(shader, "contents").asComposeRenderEffect()
}

private fun createSoftBokehBitmap(): ImageBitmap {
    val size = 64
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bitmap)
    val center = size / 2f
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(
            center,
            center,
            center,
            intArrayOf(
                0xFFFFFFFF.toInt(),
                0xDDFEF08A.toInt(),
                0x66A3E635.toInt(),
                0x00000000
            ),
            floatArrayOf(0f, 0.22f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
    }
    canvas.drawCircle(center, center, center, paint)
    return bitmap.asImageBitmap()
}

private fun DrawScope.drawSunbeamShimmer(
    isNight: Boolean,
    timeSec: Float,
    glowBitmap: ImageBitmap,
    sunTintFilter: ColorFilter
) {
    val w = size.width
    val h = size.height
    val cx = if (isNight) w * 0.77f else w * 0.63f
    val cy = if (isNight) h * 0.38f else h * 0.43f
    val pulse = 0.78f + 0.22f * sin(timeSec * 0.65f)
    val diameter = (minOf(w, h) * 0.78f).roundToInt().coerceAtLeast(16)
    val half = diameter / 2

    drawImage(
        image = glowBitmap,
        srcOffset = IntOffset.Zero,
        srcSize = IntSize(glowBitmap.width, glowBitmap.height),
        dstOffset = IntOffset(cx.roundToInt() - half, cy.roundToInt() - half),
        dstSize = IntSize(diameter, diameter),
        alpha = (if (isNight) 0.14f else 0.22f) * pulse,
        colorFilter = sunTintFilter
    )
}

private fun DrawScope.drawNightFireflies(
    timeSec: Float,
    fireflies: List<Firefly>,
    glowBitmap: ImageBitmap
) {
    val w = size.width
    val h = size.height

    for (i in fireflies.indices) {
        val f = fireflies[i]
        val rawPulse = (sin(timeSec * f.pulseFreq + f.pulsePhase) + 1f) * 0.5f
        val glow = rawPulse * rawPulse * rawPulse
        if (glow > 0.03f) {
            val cx = w * (f.baseXRatio + sin(timeSec * f.speedX + f.movePhase) * f.wanderRadiusXRatio)
            val cy = h * (f.baseYRatio + cos(timeSec * f.speedY + f.movePhase * 1.3f) * f.wanderRadiusYRatio)
            val haloDiameter = (f.radiusDp * density * (7.5f + glow * 3.5f)).roundToInt().coerceAtLeast(12)
            val half = haloDiameter / 2

            drawImage(
                image = glowBitmap,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(glowBitmap.width, glowBitmap.height),
                dstOffset = IntOffset(cx.roundToInt() - half, cy.roundToInt() - half),
                dstSize = IntSize(haloDiameter, haloDiameter),
                alpha = (0.85f * glow).coerceIn(0f, 1f)
            )
        }
    }
}

private fun DrawScope.drawPhotoFallingLeaves(
    timeSec: Float,
    leaves: List<PhotoFallingLeaf>,
    leafBitmap: ImageBitmap,
    leafTintFilters: List<ColorFilter>
) {
    val w = size.width
    val h = size.height

    for (i in leaves.indices) {
        val leaf = leaves[i]
        val flutterPx = sin(timeSec * leaf.flutterFreq + leaf.phase) * leaf.flutterAmpPx
        val cx = w * leaf.xRatio + flutterPx
        val cy = h * leaf.yRatio

        val tumbleFactor = 0.30f + 0.70f * abs(cos(timeSec * leaf.tumbleFreq + leaf.phase))
        val drawW = (leaf.sizeDp * density).roundToInt().coerceAtLeast(12)
        val drawH = (leaf.sizeDp * density * tumbleFactor).roundToInt().coerceAtLeast(6)

        withTransform({
            rotate(degrees = leaf.rotationDeg, pivot = Offset(cx, cy))
        }) {
            drawImage(
                image = leafBitmap,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(leafBitmap.width, leafBitmap.height),
                dstOffset = IntOffset((cx - drawW / 2f).roundToInt(), (cy - drawH / 2f).roundToInt()),
                dstSize = IntSize(drawW, drawH),
                alpha = leaf.depthAlpha,
                colorFilter = leafTintFilters[leaf.tintSeed % leafTintFilters.size]
            )
        }
    }
}
