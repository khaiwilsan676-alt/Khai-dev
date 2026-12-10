package com.hurry.voicechat

import android.graphics.Paint as AndroidPaint
import android.graphics.PixelFormat
import android.graphics.RuntimeShader
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.Build
import android.view.Surface
import android.view.View
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil3.compose.AsyncImage
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.sin

private const val SVIP1_RAW_BASE =
    "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/"

@Composable
fun SVIP1Page(
    onBack: () -> Unit = {},
    onHelpClick: () -> Unit = {},
    onFilterClick: () -> Unit = {},
    onRechargeClick: () -> Unit = {},
    userName: String = "Shubh",
    svipStatusText: String = "You don't have SVIP yet",
    userAvatarUrl: String? = null,
    initialTabIndex: Int = 0,
    onTabSelected: (Int) -> Unit = {}
) {
    var selectedTab by remember { mutableIntStateOf(initialTabIndex) }
    var videoAspectRatio by remember { mutableFloatStateOf(0.95f) }
    val svipTabs = remember { listOf("SVIP1", "SVIP2", "SVIP3", "SVIP4", "SVIP5", "SVIP6") }

    val pageBg = Color(0xFF050E20)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(pageBg)
    ) {
        val heroHeight = (maxHeight * 0.47f).coerceIn(340.dp, 430.dp)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(pageBg)
        ) {
            // 1. TOP HERO STAGE (Background + 5% bottom mix + Header + Left SVIP1 + Right Video)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(heroHeight)
            ) {
                // Base artwork
                AsyncImage(
                    model = SVIP1_RAW_BASE + "file_00000000ead481fa95bb49d73d3834f5.png",
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )

                // Top subtle dim + Bottom smooth 5%-20% mix into dark navy body background
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.00f to Color.Black.copy(alpha = 0.40f),
                                0.25f to Color.Black.copy(alpha = 0.14f),
                                0.72f to Color.Transparent,
                                0.88f to pageBg.copy(alpha = 0.55f),
                                0.95f to pageBg.copy(alpha = 0.90f),
                                1.00f to pageBg
                            )
                        )
                )

                // Top Header (Back, SVIP, ?, Sliders, SVIP1..SVIP6 tabs)
                SvipTopHeader(
                    tabs = svipTabs,
                    selectedIndex = selectedTab,
                    onBack = onBack,
                    onHelpClick = onHelpClick,
                    onFilterClick = onFilterClick,
                    onTabClick = { index ->
                        selectedTab = index
                        onTabSelected(index)
                    },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .statusBarsPadding()
                )

                // Hero Content Row: Left "SVIP1" Gold Serif Text + Right Side Video
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .padding(top = 84.dp, bottom = 12.dp)
                ) {
                    // Left SVIP1 Title
                    Text(
                        text = "SVIP1",
                        style = TextStyle(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xFFFFF5DC),
                                    Color(0xFFF3D18E),
                                    Color(0xFFC58E43),
                                    Color(0xFFE7C27B)
                                )
                            ),
                            fontSize = 27.sp,
                            fontWeight = FontWeight.Bold,
                            fontStyle = FontStyle.Italic,
                            fontFamily = FontFamily.Serif,
                            letterSpacing = 0.6.sp,
                            shadow = Shadow(
                                color = Color.Black.copy(alpha = 0.55f),
                                offset = Offset(0f, 3f),
                                blurRadius = 6f
                            )
                        ),
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 24.dp, bottom = 14.dp)
                    )

                    // Right Side Video (Transparent while loading / blank on error, never black)
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .offset(x = (-24).dp, y = (-10).dp)
                            .width(163.dp)
                            .aspectRatio(videoAspectRatio.coerceIn(0.65f, 1.5f))
                    ) {
                        ChromaKeySvipVideoPlayer(
                            videoUrl = SVIP1_RAW_BASE + "gemini_generated_video_05474da8~2.mp4",
                            modifier = Modifier.fillMaxSize(),
                            onAspectRatioReady = { ratio ->
                                videoAspectRatio = ratio
                            }
                        )
                    }
                }
            }

            // 2. UNLOCK REQUIREMENT LINE
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = Color(0xFFDCE2EC))) {
                        append("Unlock SVIP1 requires ")
                    }
                    withStyle(
                        SpanStyle(
                            color = Color(0xFFD9B57A),
                            fontWeight = FontWeight.Medium
                        )
                    ) {
                        append("500,000")
                    }
                    withStyle(SpanStyle(color = Color(0xFFDCE2EC))) {
                        append(" more points")
                    }
                },
                fontSize = 13.5.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp)
            )

            Spacer(modifier = Modifier.height(14.dp))

            // 3. SVIP IDENTITY HEADER
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                GoldenLaurelBranch(isRightSide = false)
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "SVIP Identity",
                    color = Color(0xFFD8B273),
                    fontSize = 16.5.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.3.sp
                )
                Spacer(modifier = Modifier.width(10.dp))
                GoldenLaurelBranch(isRightSide = true)
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 4. SVIP IDENTITY EMPTY CARDS
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    repeat(3) {
                        EmptySvipIdentityCard(
                            modifier = Modifier
                                .weight(1f)
                                .height(142.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    repeat(3) {
                        EmptySvipIdentityCard(
                            modifier = Modifier
                                .weight(1f)
                                .height(142.dp)
                        )
                    }
                }
            }
        }

        // 4.5 FULL-SCREEN REALISTIC BLUE FIRE EDGE & CORNER AURA OVERLAY
        BlueScreenEdgeFireOverlay(
            modifier = Modifier.fillMaxSize()
        )

        // 5. BOTTOM STICKY CARD
        SvipBottomRechargeCard(
            userName = userName,
            statusText = svipStatusText,
            avatarUrl = userAvatarUrl,
            onRechargeClick = onRechargeClick,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
        )
    }
}

/**
 * Realistic Raging Smoky & Wispy Blue Fire Border & Corner Aura:
 * - Uses hardware-accelerated AGSL RuntimeShader (2-stage domain-warped billowing smoke + ridged fire tendrils + crackling hot core + sparks) on Android 13+
 * - Includes organic multi-layered smoky plume & ragged flame fallback for older Android versions
 * - Touch pass-through (zero click interference) & 100% transparent center
 */
@Composable
private fun BlueScreenEdgeFireOverlay(modifier: Modifier = Modifier) {
    val timeState = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        var startNanos = -1L
        while (true) {
            withFrameNanos { frameNanos ->
                if (startNanos < 0L) startNanos = frameNanos
                timeState.floatValue = ((frameNanos - startNanos) / 1_000_000_000f) % 10000f
            }
        }
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        AgslBlueFireOverlay(
            timeState = timeState,
            modifier = modifier
        )
    } else {
        CanvasFallbackBlueFireOverlay(
            timeState = timeState,
            modifier = modifier
        )
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun AgslBlueFireOverlay(
    timeState: FloatState,
    modifier: Modifier = Modifier
) {
    val shader = remember { RuntimeShader(BLUE_FIRE_AGSL_SHADER) }
    val nativePaint = remember {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            isDither = true
        }
    }

    Canvas(modifier = modifier) {
        val t = timeState.floatValue
        if (size.width <= 0f || size.height <= 0f) return@Canvas

        shader.setFloatUniform("iResolution", size.width, size.height)
        shader.setFloatUniform("iTime", t)
        nativePaint.shader = shader

        drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawRect(0f, 0f, size.width, size.height, nativePaint)
        }
    }
}

@Composable
private fun CanvasFallbackBlueFireOverlay(
    timeState: FloatState,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val t = timeState.floatValue
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val maxFlameReach = (w * 0.145f).coerceIn(38.dp.toPx(), 64.dp.toPx())

        // 1. Billowing smoky blue fire puffs along Left & Right edges (breaks up straight border)
        val sidePuffs = 26
        for (i in 0 until sidePuffs) {
            val phaseL = ((i / sidePuffs.toFloat()) - t * 0.18f % 1f + 1f) % 1f
            val yL = phaseL * h
            val surgeL = (sin(i * 2.3f + t * 4.5f) * 0.5f + 0.5f)
            val radL = maxFlameReach * (0.42f + 0.55f * surgeL * surgeL)
            val cxL = radL * (0.18f + 0.28f * surgeL)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF4CE0FF).copy(alpha = 0.42f),
                        Color(0xFF0E68FF).copy(alpha = 0.24f),
                        Color.Transparent
                    ),
                    center = Offset(cxL, yL),
                    radius = radL
                ),
                radius = radL,
                center = Offset(cxL, yL)
            )

            val phaseR = ((i / sidePuffs.toFloat() + 0.37f) - t * 0.20f % 1f + 1f) % 1f
            val yR = phaseR * h
            val surgeR = (cos(i * 2.7f + t * 4.8f) * 0.5f + 0.5f)
            val radR = maxFlameReach * (0.42f + 0.55f * surgeR * surgeR)
            val cxR = w - radR * (0.18f + 0.28f * surgeR)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF4CE0FF).copy(alpha = 0.42f),
                        Color(0xFF0E68FF).copy(alpha = 0.24f),
                        Color.Transparent
                    ),
                    center = Offset(cxR, yR),
                    radius = radR
                ),
                radius = radR,
                center = Offset(cxR, yR)
            )
        }

        // 2. Billowing smoky blue puffs across Top edge & Top Corners
        val topPuffs = 14
        for (i in 0..topPuffs) {
            val frac = i / topPuffs.toFloat()
            val x = frac * w + sin(t * 2.4f + i * 1.9f) * 10.dp.toPx()
            val cornerBoost = if (frac < 0.16f || frac > 0.84f) 1.35f else 1f
            val surge = (sin(i * 3.1f - t * 4.2f) * 0.5f + 0.5f)
            val rad = maxFlameReach * (0.38f + 0.52f * surge * surge) * cornerBoost
            val cy = rad * (0.16f + 0.24f * surge)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF5CE6FF).copy(alpha = 0.46f),
                        Color(0xFF0E68FF).copy(alpha = 0.26f),
                        Color.Transparent
                    ),
                    center = Offset(x, cy),
                    radius = rad
                ),
                radius = rad,
                center = Offset(x, cy)
            )
        }

        // 3. Sharp ragged curling flame tongues + crackling white-cyan hot filaments
        val segments = 68

        fun buildSideFlamePath(isRight: Boolean, reachScale: Float, timeMul: Float, seed: Float): Path {
            return Path().apply {
                moveTo(if (isRight) w else 0f, 0f)
                for (i in 0..segments) {
                    val frac = i / segments.toFloat()
                    val y = frac * h
                    val n1 = sin(frac * 29f + t * 5.8f * timeMul + seed)
                    val n2 = cos(frac * 57f + t * 9.1f * timeMul + seed * 1.7f)
                    val n3 = sin(frac * 13f + t * 3.2f * timeMul - seed * 0.8f)
                    val combined = ((n1 * 0.46f + n2 * 0.34f + n3 * 0.20f) * 0.5f + 0.5f)
                    val spiky = combined * combined * (0.45f + 0.85f * combined)
                    val topCornerBoost = if (frac < 0.10f) 1.35f else 1f
                    val inset = maxFlameReach * reachScale * (0.14f + 0.96f * spiky) * topCornerBoost
                    val x = if (isRight) w - inset else inset
                    lineTo(x, y)
                }
                lineTo(if (isRight) w else 0f, h)
                close()
            }
        }

        // Outer turbulent electric blue flame tongues
        drawPath(
            path = buildSideFlamePath(false, 0.92f, 1.0f, 0.3f),
            brush = Brush.horizontalGradient(
                0.00f to Color(0xFF66EEFF).copy(alpha = 0.72f),
                0.38f to Color(0xFF147BFF).copy(alpha = 0.52f),
                0.76f to Color(0xFF0A3CC8).copy(alpha = 0.24f),
                1.00f to Color.Transparent,
                startX = 0f,
                endX = maxFlameReach * 1.15f
            )
        )
        drawPath(
            path = buildSideFlamePath(true, 0.92f, 1.05f, 2.4f),
            brush = Brush.horizontalGradient(
                0.00f to Color.Transparent,
                0.24f to Color(0xFF0A3CC8).copy(alpha = 0.24f),
                0.62f to Color(0xFF147BFF).copy(alpha = 0.52f),
                1.00f to Color(0xFF66EEFF).copy(alpha = 0.72f),
                startX = w - maxFlameReach * 1.15f,
                endX = w
            )
        )

        // Inner blazing ice-white/cyan ragged core tongues
        drawPath(
            path = buildSideFlamePath(false, 0.44f, 1.35f, 4.1f),
            brush = Brush.horizontalGradient(
                0.00f to Color(0xFFF2FDFF).copy(alpha = 0.92f),
                0.45f to Color(0xFF4BE4FF).copy(alpha = 0.72f),
                1.00f to Color.Transparent,
                startX = 0f,
                endX = maxFlameReach * 0.58f
            )
        )
        drawPath(
            path = buildSideFlamePath(true, 0.44f, 1.40f, 6.3f),
            brush = Brush.horizontalGradient(
                0.00f to Color.Transparent,
                0.55f to Color(0xFF4BE4FF).copy(alpha = 0.72f),
                1.00f to Color(0xFFF2FDFF).copy(alpha = 0.92f),
                startX = w - maxFlameReach * 0.58f,
                endX = w
            )
        )

        // Top ragged flames
        val topSegs = 42
        val topOuter = Path().apply {
            moveTo(0f, 0f)
            for (i in 0..topSegs) {
                val frac = i / topSegs.toFloat()
                val x = frac * w
                val n1 = sin(frac * 22f - t * 5.2f)
                val n2 = cos(frac * 46f + t * 8.4f)
                val n3 = sin(frac * 11f + t * 2.9f)
                val combined = ((n1 * 0.45f + n2 * 0.35f + n3 * 0.20f) * 0.5f + 0.5f)
                val spiky = combined * combined * (0.45f + 0.85f * combined)
                val cornerFlare = if (frac < 0.14f || frac > 0.86f) 1.38f else 1f
                val y = maxFlameReach * 0.82f * (0.14f + 0.92f * spiky) * cornerFlare
                lineTo(x, y)
            }
            lineTo(w, 0f)
            close()
        }
        drawPath(
            path = topOuter,
            brush = Brush.verticalGradient(
                0.00f to Color(0xFFF2FDFF).copy(alpha = 0.86f),
                0.32f to Color(0xFF4CE2FF).copy(alpha = 0.65f),
                0.70f to Color(0xFF1064FF).copy(alpha = 0.32f),
                1.00f to Color.Transparent,
                startY = 0f,
                endY = maxFlameReach * 1.15f
            )
        )

        // 4. Floating glowing blue-white embers & wispy sparks
        for (i in 0 until 32) {
            val isRight = i % 2 == 0
            val phase = ((i * 0.137f) + t * (0.16f + (i % 5) * 0.03f)) % 1f
            val y = h * (1f - phase)
            val drift = sin(t * 4.5f + i * 2.1f) * 9.dp.toPx()
            val inset = (6.dp.toPx() + (i % 9) * 4.2.dp.toPx()) + drift
            val x = if (isRight) w - inset else inset
            val sparkAlpha = (0.30f + 0.65f * (sin(t * 9f + i * 2.7f) * 0.5f + 0.5f))
            drawCircle(
                color = Color(0xFFB4F6FF).copy(alpha = sparkAlpha),
                radius = (1.2f + (i % 3) * 0.7f).dp.toPx(),
                center = Offset(x, y)
            )
        }
    }
}

private const val BLUE_FIRE_AGSL_SHADER = """
    uniform float2 iResolution;
    uniform float iTime;

    float hash21(float2 p) {
        p = fract(p * float2(127.1, 311.7));
        p += dot(p, p + 34.53);
        return fract(p.x * p.y);
    }

    float noise(float2 p) {
        float2 i = floor(p);
        float2 f = fract(p);
        float2 u = f * f * (3.0 - 2.0 * f);
        float a = hash21(i);
        float b = hash21(i + float2(1.0, 0.0));
        float c = hash21(i + float2(0.0, 1.0));
        float d = hash21(i + float2(1.0, 1.0));
        return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
    }

    float2 rot(float2 p) {
        return float2(p.x * 0.80 - p.y * 0.60, p.x * 0.60 + p.y * 0.80);
    }

    // Billowy smoky flame FBM
    float fbm(float2 p) {
        float v = 0.0;
        float a = 0.52;
        for (int i = 0; i < 4; i++) {
            v += a * noise(p);
            p = rot(p) * 2.06 + float2(19.3, 11.7);
            a *= 0.50;
        }
        return v;
    }

    // Sharp curling fire tendrils & plasma wisps (Ridged Multifractal)
    float ridgedFbm(float2 p) {
        float v = 0.0;
        float a = 0.56;
        for (int i = 0; i < 4; i++) {
            float n = 1.0 - abs(noise(p) * 2.0 - 1.0);
            n = n * n;
            v += a * n;
            p = rot(p) * 2.14 + float2(27.1, 15.9);
            a *= 0.50;
        }
        return v;
    }

    float smin(float a, float b, float k) {
        float h = clamp(0.5 + 0.5 * (b - a) / k, 0.0, 1.0);
        return mix(b, a, h) - k * h * (1.0 - h);
    }

    half4 main(float2 fragCoord) {
        float minDim = max(1.0, min(iResolution.x, iResolution.y));
        float2 p = fragCoord / minDim;

        float dLeft  = fragCoord.x / minDim;
        float dRight = (iResolution.x - fragCoord.x) / minDim;
        float dTop   = fragCoord.y / minDim;

        // Top + Left + Right raging fire wrap (clean bottom edge for Recharge card)
        float dSides = min(dLeft, dRight);
        float dEdge = max(0.0, smin(dSides, dTop, 0.068));

        // Skip interior pixels completely so center stays 100% crisp & fast
        if (dEdge > 0.28) {
            return half4(0.0, 0.0, 0.0, 0.0);
        }

        float t = iTime;

        // Natural upward rising fire on left/right sides + billowing downward tongues from top rim
        float sideWeight = smoothstep(0.25, 0.0, dSides);
        float topWeight  = smoothstep(0.22, 0.0, dTop);

        float inwardX = (dLeft < dRight ? -1.0 : 1.0) * sideWeight;
        float inwardY = -1.0 * topWeight;

        float2 flowSlow = float2(
            inwardX * 0.48 * t,
            (1.55 * sideWeight + inwardY * 0.45) * t
        );
        float2 flowFast = float2(
            inwardX * 0.92 * t,
            (2.85 * sideWeight + inwardY * 0.82) * t
        );

        // Two-stage domain warping creates real curling fire eddies & smoky wisps (zero straight lines)
        float2 warp1 = float2(
            fbm(p * 4.4 + flowSlow),
            fbm(p * 4.4 + float2(5.2, 1.7) + flowSlow * 0.85)
        );
        float2 warp2 = float2(
            fbm(p * 7.6 + (warp1 - 0.5) * 2.2 + flowFast * 0.55),
            fbm(p * 7.6 + float2(3.1, 6.4) + (warp1 - 0.5) * 2.2 + flowFast * 0.55)
        );

        // Macro variation so big fire plumes bulge inward while gaps pull back sharply
        float macroBreak = fbm(p * 2.9 + (warp1 - 0.5) * 0.9 + flowSlow * 0.6);

        // Thick billowing fire clouds + sharp curling flame wisps
        float billow = fbm(p * 6.8 + (warp2 - 0.5) * 2.6 + flowFast * 0.70);
        float tendrils = ridgedFbm(p * 9.8 + (warp2 - 0.5) * 3.1 + flowFast);
        float fineCurls = ridgedFbm(p * 17.5 + (warp1 - 0.5) * 2.8 + flowFast * 1.35);

        // Fuller roaring flames at top-left & top-right corners
        float cornerFlare = smoothstep(0.22, 0.0, max(dSides, dTop)) * 0.24;

        // 2D turbulent density minus distance from edge -> ragged, curling organic flame silhouette
        float turbulence = billow * 0.54 + tendrils * 0.62 + (macroBreak - 0.44) * 0.56 + cornerFlare;
        float rawFire = turbulence - dEdge * 7.1;

        // 1. Soft billowing smoky blue halo curling off the fire tips
        float smokeAura = smoothstep(-0.20, 0.36, rawFire + (billow - 0.45) * 0.38)
            * smoothstep(0.27, 0.01, dEdge);

        // 2. Main roaring turbulent flame body with jagged licking tongues
        float flameBody = smoothstep(0.05, 0.54, rawFire + tendrils * 0.24);

        // 3. Sharp glowing wispy tendrils curling inward from the flame body
        float wispyCurls = smoothstep(0.36, 0.80, tendrils * 0.65 + fineCurls * 0.45)
            * smoothstep(0.20, 0.012, dEdge)
            * smoothstep(-0.08, 0.22, rawFire);

        // 4. Uneven crackling white-hot fire core along the outer rim (twists & jets inward, never flat)
        float coreField = (tendrils * 0.68 + fineCurls * 0.34 + billow * 0.28 + cornerFlare * 0.40) - dEdge * 14.8;
        float hotFilaments = smoothstep(0.20, 0.68, coreField);

        // 5. Detached glowing blue-white embers / sparks rising along the edges
        float2 sparkGrid = p * 27.0 + float2(inwardX * t * 1.45, t * 4.9);
        float sparkId = hash21(floor(sparkGrid));
        float2 sparkUv = fract(sparkGrid) - 0.5;
        float sparkDot = smoothstep(0.21, 0.02, length(sparkUv)) * step(0.912, sparkId);
        float sparkBand = smoothstep(0.20, 0.02, dEdge) * smoothstep(0.004, 0.02, dEdge);
        float sparks = sparkDot * sparkBand * (0.45 + 0.55 * sin(t * 11.5 + sparkId * 47.0));

        float flicker = 0.92 + 0.08 * sin(t * 14.0 + p.y * 10.5 + p.x * 6.5);

        float heat = clamp(
            (smokeAura * 0.34 + flameBody * 0.64 + wispyCurls * 0.42 + hotFilaments * 0.78 + sparks * 0.95) * flicker,
            0.0,
            1.45
        );

        // Raging Blue Fire palette (deep cobalt smoke -> electric royal blue -> neon cyan wisps -> incandescent white-cyan core)
        float3 deepCobalt   = float3(0.02, 0.16, 0.80);
        float3 electricBlue = float3(0.07, 0.52, 1.00);
        float3 neonCyan     = float3(0.36, 0.91, 1.00);
        float3 iceWhiteHot  = float3(0.95, 0.99, 1.00);

        float3 col = mix(deepCobalt, electricBlue, smoothstep(0.06, 0.40, heat));
        col = mix(col, neonCyan, smoothstep(0.36, 0.76, heat));
        col = mix(col, iceWhiteHot, smoothstep(0.74, 1.16, heat));

        float alpha = clamp(
            (smokeAura * 0.58 + flameBody * 0.80 + wispyCurls * 0.46 + hotFilaments * 0.68 + sparks * 0.88) * flicker,
            0.0,
            0.98
        );

        // Premultiplied alpha required by Android RuntimeShader
        return half4(col * alpha, alpha);
    }
"""

@Composable
private fun EmptySvipIdentityCard(modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    0.00f to Color(0xFF0A285E),
                    0.35f to Color(0xFF0A275C),
                    0.70f to Color(0xFF061B44),
                    1.00f to Color(0xFF041028)
                )
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radiusPx = 8.dp.toPx()
            val cornerRadius = CornerRadius(radiusPx, radiusPx)

            // Soft upper-center royal blue glow (same glossy depth as reference card)
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF15438F).copy(alpha = 0.44f),
                        Color(0xFF0D2E6B).copy(alpha = 0.18f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.50f, size.height * 0.30f),
                    radius = size.maxDimension * 0.72f
                )
            )

            // Subtle top sheen + bottom deep vignette
            drawRect(
                brush = Brush.verticalGradient(
                    0.00f to Color(0xFF5D8AD4).copy(alpha = 0.11f),
                    0.12f to Color.Transparent,
                    0.78f to Color.Transparent,
                    1.00f to Color(0xFF020918).copy(alpha = 0.42f)
                )
            )

            // Subtle side shadow vignette for recessed card feel
            drawRect(
                brush = Brush.horizontalGradient(
                    0.00f to Color(0xFF030D21).copy(alpha = 0.24f),
                    0.14f to Color.Transparent,
                    0.86f to Color.Transparent,
                    1.00f to Color(0xFF030D21).copy(alpha = 0.24f)
                )
            )

            // Inner faint glass rim
            val innerInset = 1.1.dp.toPx()
            drawRoundRect(
                brush = Brush.verticalGradient(
                    0.00f to Color(0xFF8CB4F2).copy(alpha = 0.16f),
                    0.35f to Color.Transparent,
                    1.00f to Color(0xFF4C72AD).copy(alpha = 0.08f)
                ),
                topLeft = Offset(innerInset, innerInset),
                size = Size(size.width - innerInset * 2f, size.height - innerInset * 2f),
                cornerRadius = CornerRadius(
                    (radiusPx - innerInset).coerceAtLeast(0f),
                    (radiusPx - innerInset).coerceAtLeast(0f)
                ),
                style = Stroke(width = 0.7.dp.toPx())
            )

            // Crisp metallic steel-blue outer hairline border
            val borderW = 0.95.dp.toPx()
            val halfW = borderW / 2f
            drawRoundRect(
                brush = Brush.verticalGradient(
                    0.00f to Color(0xFF5B7AA8).copy(alpha = 0.76f),
                    0.35f to Color(0xFF3E5C8B).copy(alpha = 0.62f),
                    0.75f to Color(0xFF34507C).copy(alpha = 0.62f),
                    1.00f to Color(0xFF4B6896).copy(alpha = 0.72f)
                ),
                topLeft = Offset(halfW, halfW),
                size = Size(size.width - borderW, size.height - borderW),
                cornerRadius = cornerRadius,
                style = Stroke(width = borderW)
            )
        }
    }
}

@Composable
private fun SvipGlassIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(8.5.dp)

    Box(
        modifier = modifier
            .size(31.dp)
            .clip(shape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radiusPx = 8.5.dp.toPx()
            val cornerRadius = CornerRadius(radiusPx, radiusPx)

            // Dark matte obsidian glass fill
            drawRoundRect(
                brush = Brush.verticalGradient(
                    0.00f to Color(0xFF171A24).copy(alpha = 0.92f),
                    0.50f to Color(0xFF141720).copy(alpha = 0.94f),
                    1.00f to Color(0xFF11131B).copy(alpha = 0.95f)
                ),
                cornerRadius = cornerRadius
            )

            // Subtle outer bevel dark-slate rim
            val outerW = 1.2.dp.toPx()
            drawRoundRect(
                brush = Brush.verticalGradient(
                    0.00f to Color(0xFF2C344A).copy(alpha = 0.62f),
                    0.55f to Color(0xFF3D4760).copy(alpha = 0.65f),
                    1.00f to Color(0xFF4B5570).copy(alpha = 0.72f)
                ),
                topLeft = Offset(outerW / 2f, outerW / 2f),
                size = Size(size.width - outerW, size.height - outerW),
                cornerRadius = cornerRadius,
                style = Stroke(width = outerW)
            )

            // Signature bright metallic silver-grey left & right side edge sheen (like 2nd image)
            val rimW = 1.05.dp.toPx()
            val rimHalf = rimW / 2f
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    0.00f to Color(0xFF9EA8BC).copy(alpha = 0.80f),
                    0.16f to Color(0xFF566076).copy(alpha = 0.36f),
                    0.50f to Color(0xFF3B4459).copy(alpha = 0.24f),
                    0.84f to Color(0xFF566076).copy(alpha = 0.36f),
                    1.00f to Color(0xFF9EA8BC).copy(alpha = 0.80f)
                ),
                topLeft = Offset(rimHalf, rimHalf),
                size = Size(size.width - rimW, size.height - rimW),
                cornerRadius = cornerRadius,
                style = Stroke(width = rimW)
            )

            // Soft top dark shade so top edge stays recessed like the reference icon
            drawRoundRect(
                brush = Brush.verticalGradient(
                    0.00f to Color(0xFF0A0D16).copy(alpha = 0.42f),
                    0.26f to Color.Transparent,
                    0.78f to Color.Transparent,
                    1.00f to Color(0xFF7B859C).copy(alpha = 0.14f)
                ),
                cornerRadius = cornerRadius
            )
        }

        content()
    }
}

@Composable
private fun SvipBottomRechargeCard(
    userName: String,
    statusText: String,
    avatarUrl: String?,
    onRechargeClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cardShape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)

    Box(
        modifier = modifier
            .clip(cardShape)
            .background(
                Brush.horizontalGradient(
                    0.00f to Color(0xFF143C7E),
                    0.35f to Color(0xFF1D62B8),
                    0.55f to Color(0xFF216DC9),
                    0.82f to Color(0xFF164894),
                    1.00f to Color(0xFF10326D)
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF63ABFF).copy(alpha = 0.72f),
                        Color(0xFF235296).copy(alpha = 0.25f)
                    )
                ),
                shape = cardShape
            )
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF16233B))
                        .border(0.6.dp, Color.White.copy(alpha = 0.28f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (!avatarUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = avatarUrl,
                            contentDescription = userName,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Text(
                            text = userName.take(1).uppercase(),
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column {
                    Text(
                        text = userName,
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Serif
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = statusText,
                        color = Color(0xFFBDD6F7),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Normal
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Box(
                modifier = Modifier
                    .height(40.dp)
                    .clip(RoundedCornerShape(50))
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xFFFFDF5D),
                                Color(0xFFF6C844)
                            )
                        )
                    )
                    .clickable { onRechargeClick() }
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Recharge",
                    color = Color(0xFF5A3E06),
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun GoldenLaurelBranch(isRightSide: Boolean) {
    val leafGold = Color(0xFFD3AC6B)
    val leafHighlight = Color(0xFFEBD09E)
    Canvas(modifier = Modifier.size(width = 28.dp, height = 22.dp)) {
        val dir = if (isRightSide) -1f else 1f
        val startX = if (isRightSide) size.width * 0.85f else size.width * 0.15f

        val stem = Path().apply {
            moveTo(startX, size.height * 0.10f)
            quadraticTo(
                startX + dir * size.width * 0.12f,
                size.height * 0.65f,
                startX + dir * size.width * 0.72f,
                size.height * 0.90f
            )
        }
        drawPath(
            path = stem,
            color = leafGold,
            style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round)
        )

        val outerLeaves = listOf(
            Offset(startX + dir * size.width * 0.04f, size.height * 0.24f) to -22f * dir,
            Offset(startX + dir * size.width * 0.10f, size.height * 0.48f) to -36f * dir,
            Offset(startX + dir * size.width * 0.24f, size.height * 0.70f) to -52f * dir,
            Offset(startX + dir * size.width * 0.46f, size.height * 0.86f) to -68f * dir
        )
        outerLeaves.forEach { (pos, angle) ->
            rotate(degrees = angle, pivot = pos) {
                drawOval(
                    color = leafGold,
                    topLeft = Offset(pos.x - 1.8.dp.toPx(), pos.y - 3.6.dp.toPx()),
                    size = Size(3.6.dp.toPx(), 7.2.dp.toPx())
                )
            }
        }

        val innerLeaves = listOf(
            Offset(startX + dir * size.width * 0.18f, size.height * 0.22f) to 18f * dir,
            Offset(startX + dir * size.width * 0.26f, size.height * 0.44f) to 6f * dir,
            Offset(startX + dir * size.width * 0.42f, size.height * 0.64f) to -12f * dir
        )
        innerLeaves.forEach { (pos, angle) ->
            rotate(degrees = angle, pivot = pos) {
                drawOval(
                    color = leafHighlight,
                    topLeft = Offset(pos.x - 1.6.dp.toPx(), pos.y - 3.2.dp.toPx()),
                    size = Size(3.2.dp.toPx(), 6.4.dp.toPx())
                )
            }
        }
    }
}

@Composable
private fun SvipTopHeader(
    tabs: List<String>,
    selectedIndex: Int,
    onBack: () -> Unit,
    onHelpClick: () -> Unit,
    onFilterClick: () -> Unit,
    onTabClick: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val iconGold = Color(0xFFF3E2C3)
    val iconCreamCore = Color(0xFFFFF5DF)
    val iconCreamGlow = Color(0xFFFFE2AC)
    val activeTabGold = Color(0xFFFBE2B8)
    val indicatorGold = Color(0xFFF0B975)
    val inactiveTabColor = Color(0xFFD6DAE2).copy(alpha = 0.82f)

    Column(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .height(34.dp)
        ) {
            SvipGlassIconButton(
                onClick = onBack,
                modifier = Modifier.align(Alignment.CenterStart)
            ) {
                Canvas(modifier = Modifier.size(13.5.dp)) {
                    val path = Path().apply {
                        moveTo(size.width * 0.66f, size.height * 0.12f)
                        lineTo(size.width * 0.26f, size.height * 0.50f)
                        lineTo(size.width * 0.66f, size.height * 0.88f)
                    }
                    // Soft warm glow behind chevron
                    drawPath(
                        path = path,
                        color = iconCreamGlow.copy(alpha = 0.30f),
                        style = Stroke(
                            width = 4.2.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                    // Crisp warm cream chevron core
                    drawPath(
                        path = path,
                        color = iconCreamCore,
                        style = Stroke(
                            width = 2.15.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }
            }

            Text(
                text = "SVIP",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.4.sp,
                modifier = Modifier.align(Alignment.Center)
            )

            Row(
                modifier = Modifier.align(Alignment.CenterEnd),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SvipGlassIconButton(onClick = onHelpClick) {
                    Text(
                        text = "?",
                        style = TextStyle(
                            color = iconCreamCore,
                            fontSize = 16.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            shadow = Shadow(
                                color = iconCreamGlow.copy(alpha = 0.55f),
                                offset = Offset.Zero,
                                blurRadius = 7f
                            )
                        )
                    )
                }

                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onFilterClick() },
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.size(19.dp)) {
                        val strokeW = 1.9.dp.toPx()
                        val knobHalfH = 2.6.dp.toPx()

                        val y1 = size.height * 0.20f
                        val y2 = size.height * 0.50f
                        val y3 = size.height * 0.80f

                        val k1 = size.width * 0.68f
                        drawLine(iconGold, Offset(0f, y1), Offset(size.width, y1), strokeW, StrokeCap.Round)
                        drawLine(iconGold, Offset(k1, y1 - knobHalfH), Offset(k1, y1 + knobHalfH), strokeW, StrokeCap.Round)

                        val k2 = size.width * 0.34f
                        drawLine(iconGold, Offset(0f, y2), Offset(size.width, y2), strokeW, StrokeCap.Round)
                        drawLine(iconGold, Offset(k2, y2 - knobHalfH), Offset(k2, y2 + knobHalfH), strokeW, StrokeCap.Round)

                        val k3 = size.width * 0.62f
                        drawLine(iconGold, Offset(0f, y3), Offset(size.width, y3), strokeW, StrokeCap.Round)
                        drawLine(iconGold, Offset(k3, y3 - knobHalfH), Offset(k3, y3 + knobHalfH), strokeW, StrokeCap.Round)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.Top
        ) {
            tabs.forEachIndexed { index, title ->
                val isSelected = index == selectedIndex
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onTabClick(index) }
                ) {
                    Text(
                        text = title,
                        color = if (isSelected) activeTabGold else inactiveTabColor,
                        fontSize = 13.5.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    if (isSelected) {
                        Box(
                            modifier = Modifier
                                .width(14.dp)
                                .height(3.dp)
                                .clip(RoundedCornerShape(50))
                                .background(indicatorGold)
                        )
                    } else {
                        Spacer(modifier = Modifier.height(3.dp))
                    }
                }
            }
        }
    }
}

/**
 * Real-time OpenGL ES 2.0 Chroma Key Video Player:
 * - Looping & muted
 * - Green screen background cleanly removed with ZERO blur
 * - Clears to 100% transparent while loading and hides cleanly on error (NEVER black)
 */
@Composable
private fun ChromaKeySvipVideoPlayer(
    videoUrl: String,
    modifier: Modifier = Modifier,
    onAspectRatioReady: (Float) -> Unit = {}
) {
    val rendererHolder = remember(videoUrl) { mutableStateOf<SvipChromaKeyGlRenderer?>(null) }

    DisposableEffect(videoUrl) {
        onDispose {
            rendererHolder.value?.release()
            rendererHolder.value = null
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            GLSurfaceView(context).apply {
                setEGLContextClientVersion(2)
                setEGLConfigChooser(8, 8, 8, 8, 16, 0)
                holder.setFormat(PixelFormat.TRANSLUCENT)
                setZOrderOnTop(true)

                val renderer = SvipChromaKeyGlRenderer(
                    videoUrl = videoUrl,
                    glSurfaceView = this,
                    onAspectRatioReady = onAspectRatioReady,
                    onVideoError = {
                        post {
                            visibility = View.GONE
                        }
                    }
                )
                rendererHolder.value = renderer
                setRenderer(renderer)
                renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
            }
        }
    )
}

private class SvipChromaKeyGlRenderer(
    private val videoUrl: String,
    private val glSurfaceView: GLSurfaceView,
    private val onAspectRatioReady: (Float) -> Unit,
    private val onVideoError: () -> Unit
) : GLSurfaceView.Renderer, SurfaceTexture.OnFrameAvailableListener {

    private var program = 0
    private var textureId = 0
    private var aPositionHandle = 0
    private var aTexCoordHandle = 0
    private var uTexMatrixHandle = 0
    private var uTextureHandle = 0

    private var surfaceTexture: SurfaceTexture? = null
    private var surface: Surface? = null
    private var mediaPlayer: MediaPlayer? = null

    private val stMatrix = FloatArray(16)
    @Volatile
    private var frameAvailable = false
    @Volatile
    private var hasValidFrame = false
    @Volatile
    private var hasError = false
    @Volatile
    private var isReleased = false

    private val vertexData = floatArrayOf(
        -1f, -1f, 0f, 0f,
         1f, -1f, 1f, 0f,
        -1f,  1f, 0f, 1f,
         1f,  1f, 1f, 1f
    )

    private val vertexBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(vertexData.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(vertexData)
            position(0)
        }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0f, 0f, 0f, 0f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        GLES20.glDisable(GLES20.GL_BLEND)
        Matrix.setIdentityM(stMatrix, 0)

        program = createProgram(VERTEX_SHADER, FRAGMENT_SHADER)
        aPositionHandle = GLES20.glGetAttribLocation(program, "aPosition")
        aTexCoordHandle = GLES20.glGetAttribLocation(program, "aTexCoord")
        uTexMatrixHandle = GLES20.glGetUniformLocation(program, "uTexMatrix")
        uTextureHandle = GLES20.glGetUniformLocation(program, "uTexture")

        val textures = IntArray(1)
        GLES20.glGenTextures(1, textures, 0)
        textureId = textures[0]

        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        setupMediaPlayer()
        glSurfaceView.requestRender()
    }

    private fun setupMediaPlayer() {
        if (isReleased) return
        try {
            val st = SurfaceTexture(textureId).also {
                it.setOnFrameAvailableListener(this)
            }
            val surf = Surface(st)
            surfaceTexture = st
            surface = surf

            val mp = MediaPlayer().apply {
                setDataSource(videoUrl)
                setSurface(surf)
                isLooping = true
                setVolume(0f, 0f)
                setOnVideoSizeChangedListener { _, width, height ->
                    if (width > 0 && height > 0) {
                        val ratio = width.toFloat() / height.toFloat()
                        glSurfaceView.post { onAspectRatioReady(ratio) }
                    }
                }
                setOnPreparedListener { player ->
                    if (!isReleased && !hasError) {
                        player.start()
                    }
                }
                setOnErrorListener { _, _, _ ->
                    hasError = true
                    glSurfaceView.requestRender()
                    onVideoError()
                    true
                }
                prepareAsync()
            }
            mediaPlayer = mp
        } catch (_: Exception) {
            hasError = true
            glSurfaceView.requestRender()
            onVideoError()
        }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        glSurfaceView.requestRender()
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClearColor(0f, 0f, 0f, 0f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

        if (hasError || isReleased || program == 0) return

        synchronized(this) {
            if (frameAvailable) {
                surfaceTexture?.updateTexImage()
                surfaceTexture?.getTransformMatrix(stMatrix)
                frameAvailable = false
                hasValidFrame = true
            }
        }

        // Stay 100% transparent until the first real decoded video frame arrives
        if (!hasValidFrame) return

        GLES20.glUseProgram(program)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId)
        GLES20.glUniform1i(uTextureHandle, 0)
        GLES20.glUniformMatrix4fv(uTexMatrixHandle, 1, false, stMatrix, 0)

        vertexBuffer.position(0)
        GLES20.glVertexAttribPointer(aPositionHandle, 2, GLES20.GL_FLOAT, false, 16, vertexBuffer)
        GLES20.glEnableVertexAttribArray(aPositionHandle)

        vertexBuffer.position(2)
        GLES20.glVertexAttribPointer(aTexCoordHandle, 2, GLES20.GL_FLOAT, false, 16, vertexBuffer)
        GLES20.glEnableVertexAttribArray(aTexCoordHandle)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        GLES20.glDisableVertexAttribArray(aPositionHandle)
        GLES20.glDisableVertexAttribArray(aTexCoordHandle)
    }

    override fun onFrameAvailable(surfaceTexture: SurfaceTexture?) {
        synchronized(this) {
            frameAvailable = true
        }
        glSurfaceView.requestRender()
    }

    fun release() {
        isReleased = true
        try { mediaPlayer?.stop() } catch (_: Exception) {}
        try { mediaPlayer?.release() } catch (_: Exception) {}
        mediaPlayer = null
        try { surface?.release() } catch (_: Exception) {}
        surface = null
        try { surfaceTexture?.release() } catch (_: Exception) {}
        surfaceTexture = null
    }

    private fun createProgram(vertexSource: String, fragmentSource: String): Int {
        val vertexShader = loadShader(GLES20.GL_VERTEX_SHADER, vertexSource)
        val fragmentShader = loadShader(GLES20.GL_FRAGMENT_SHADER, fragmentSource)
        return GLES20.glCreateProgram().also { prog ->
            GLES20.glAttachShader(prog, vertexShader)
            GLES20.glAttachShader(prog, fragmentShader)
            GLES20.glLinkProgram(prog)
        }
    }

    private fun loadShader(type: Int, source: String): Int {
        return GLES20.glCreateShader(type).also { shader ->
            GLES20.glShaderSource(shader, source)
            GLES20.glCompileShader(shader)
        }
    }

    companion object {
        private const val VERTEX_SHADER = """
            attribute vec4 aPosition;
            attribute vec2 aTexCoord;
            uniform mat4 uTexMatrix;
            varying vec2 vTexCoord;
            void main() {
                gl_Position = aPosition;
                vTexCoord = (uTexMatrix * vec4(aTexCoord, 0.0, 1.0)).xy;
            }
        """

        private const val FRAGMENT_SHADER = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            uniform samplerExternalOES uTexture;
            varying vec2 vTexCoord;
            void main() {
                vec4 color = texture2D(uTexture, vTexCoord);
                float maxRB = max(color.r, color.b);
                float greenExcess = color.g - maxRB;

                float isGreenBright = step(0.18, color.g);
                float alpha = 1.0 - (smoothstep(0.08, 0.16, greenExcess) * isGreenBright);

                if (alpha < 0.05) {
                    discard;
                }

                float spillAmount = smoothstep(0.02, 0.10, greenExcess);
                float despilledG = min(color.g, maxRB + 0.02);
                vec3 cleanRgb = mix(color.rgb, vec3(color.r, despilledG, color.b), spillAmount);

                gl_FragColor = vec4(cleanRgb * alpha, alpha);
            }
        """
    }
}
