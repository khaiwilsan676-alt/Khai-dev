package com.hurry.voicechat

import android.graphics.PixelFormat
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.view.Surface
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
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
                        .padding(top = 104.dp, bottom = 12.dp)
                ) {
                    // Left SVIP1 Title (same style as reference image)
                    Text(
                        text = "SVIP1",
                        style = TextStyle(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xFFFFF1D0),
                                    Color(0xFFE7BA73),
                                    Color(0xFFC58E43)
                                )
                            ),
                            fontSize = 33.sp,
                            fontWeight = FontWeight.Bold,
                            fontStyle = FontStyle.Italic,
                            fontFamily = FontFamily.Serif,
                            letterSpacing = 0.5.sp
                        ),
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 24.dp, bottom = 18.dp)
                    )

                    // Video ekdam RIGHT SIDE me + Zero-Blur Green Screen Removal
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 0.dp)
                            .width(195.dp)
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
                    withStyle(SpanStyle(color = Color(0xFFD5DCE8))) {
                        append("Unlock SVIP1  Required ")
                    }
                    withStyle(
                        SpanStyle(
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold
                        )
                    ) {
                        append("500,000")
                    }
                    withStyle(SpanStyle(color = Color(0xFFD5DCE8))) {
                        append(" Points")
                    }
                },
                fontSize = 14.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp)
            )

            Spacer(modifier = Modifier.height(14.dp))

            // 3. SVIP IDENTITY HEADER (Golden Laurel Branches + Title)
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
                    color = Color(0xFFF6E1B5),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.3.sp
                )
                Spacer(modifier = Modifier.width(10.dp))
                GoldenLaurelBranch(isRightSide = true)
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 4. SVIP IDENTITY EMPTY CARDS (Same 3-column grid as reference image, empty for now)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Main Row of 3 Empty Cards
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

                // Second Row of 3 Empty Cards (peeking above bottom bar just like screenshot)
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

        // 5. BOTTOM STICKY CARD (Same to Same as Image)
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

@Composable
private fun EmptySvipIdentityCard(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF101D3B),
                        Color(0xFF0C162E)
                    )
                )
            )
            .border(
                width = 1.dp,
                color = Color(0xFF233763).copy(alpha = 0.55f),
                shape = RoundedCornerShape(12.dp)
            )
    )
}

@Composable
private fun SvipBottomRechargeCard(
    userName: String,
    statusText: String,
    avatarUrl: String?,
    onRechargeClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cardShape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)

    Box(
        modifier = modifier
            .clip(cardShape)
            .background(
                Brush.horizontalGradient(
                    colors = listOf(
                        Color(0xFF2668C4),
                        Color(0xFF1C4E99),
                        Color(0xFF112957)
                    )
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color(0xFF6CB2FF).copy(alpha = 0.55f),
                        Color(0xFF2D599E).copy(alpha = 0.35f)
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
            // Left Avatar + Name + Status
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF16233B))
                        .border(1.5.dp, Color.White.copy(alpha = 0.75f), CircleShape),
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
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Serif
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = statusText,
                        color = Color(0xFFD2E2FA),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Normal
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            // Right Golden Pill Recharge Button
            Box(
                modifier = Modifier
                    .height(38.dp)
                    .clip(RoundedCornerShape(50))
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xFFF6D794),
                                Color(0xFFE7BC68)
                            )
                        )
                    )
                    .clickable { onRechargeClick() }
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Recharge",
                    color = Color(0xFF2B1E08),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun GoldenLaurelBranch(isRightSide: Boolean) {
    val leafGold = Color(0xFFCFA356)
    Canvas(modifier = Modifier.size(width = 24.dp, height = 18.dp)) {
        val dir = if (isRightSide) -1f else 1f
        val startX = if (isRightSide) size.width * 0.85f else size.width * 0.15f

        // Curved stem
        val stem = Path().apply {
            moveTo(startX, size.height * 0.15f)
            quadraticTo(
                startX + dir * size.width * 0.15f,
                size.height * 0.65f,
                startX + dir * size.width * 0.65f,
                size.height * 0.88f
            )
        }
        drawPath(
            path = stem,
            color = leafGold,
            style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round)
        )

        // Small wheat/laurel leaves along stem
        val leafOffsets = listOf(
            Offset(startX + dir * size.width * 0.12f, size.height * 0.25f) to -35f * dir,
            Offset(startX + dir * size.width * 0.22f, size.height * 0.50f) to -45f * dir,
            Offset(startX + dir * size.width * 0.42f, size.height * 0.72f) to -55f * dir
        )
        leafOffsets.forEach { (pos, angle) ->
            rotate(degrees = angle, pivot = pos) {
                drawOval(
                    color = leafGold,
                    topLeft = Offset(pos.x - 2.2.dp.toPx(), pos.y - 4.2.dp.toPx()),
                    size = Size(4.4.dp.toPx(), 8.4.dp.toPx())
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
    val activeTabGold = Color(0xFFFBE2B8)
    val indicatorGold = Color(0xFFF0B975)
    val inactiveTabColor = Color(0xFFD6DAE2).copy(alpha = 0.80f)
    val buttonBg = Color(0xFF141821).copy(alpha = 0.72f)
    val buttonBorder = Color.White.copy(alpha = 0.16f)

    Column(modifier = modifier) {
        // Row 1: Back box | SVIP Title | ? box + Sliders icon
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp)
                .height(42.dp)
        ) {
            // Left Back Button (<)
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(buttonBg)
                    .border(1.dp, buttonBorder, RoundedCornerShape(10.dp))
                    .clickable { onBack() },
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(16.dp)) {
                    val path = Path().apply {
                        moveTo(size.width * 0.65f, size.height * 0.12f)
                        lineTo(size.width * 0.25f, size.height * 0.50f)
                        lineTo(size.width * 0.65f, size.height * 0.88f)
                    }
                    drawPath(
                        path = path,
                        color = iconGold,
                        style = Stroke(
                            width = 2.2.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }
            }

            // Center SVIP Title
            Text(
                text = "SVIP",
                color = Color.White,
                fontSize = 21.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.5.sp,
                modifier = Modifier.align(Alignment.Center)
            )

            // Right Buttons (? box + Sliders icon)
            Row(
                modifier = Modifier.align(Alignment.CenterEnd),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(buttonBg)
                        .border(1.dp, buttonBorder, RoundedCornerShape(10.dp))
                        .clickable { onHelpClick() },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "?",
                        color = iconGold,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onFilterClick() },
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.size(24.dp)) {
                        val strokeW = 2.3.dp.toPx()
                        val knobHalfH = 3.2.dp.toPx()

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

        Spacer(modifier = Modifier.height(8.dp))

        // Row 2: SVIP1 - SVIP6 Horizontal Tabs
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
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
                        fontSize = 16.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    if (isSelected) {
                        Box(
                            modifier = Modifier
                                .width(18.dp)
                                .height(3.5.dp)
                                .clip(RoundedCornerShape(50))
                                .background(indicatorGold)
                        )
                    } else {
                        Spacer(modifier = Modifier.height(3.5.dp))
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
                    onAspectRatioReady = onAspectRatioReady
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
    private val onAspectRatioReady: (Float) -> Unit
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
                    if (!isReleased) {
                        player.start()
                    }
                }
                prepareAsync()
            }
            mediaPlayer = mp
        } catch (_: Exception) {
        }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
    }

    override fun onDrawFrame(gl: GL10?) {
        synchronized(this) {
            if (frameAvailable) {
                surfaceTexture?.updateTexImage()
                surfaceTexture?.getTransformMatrix(stMatrix)
                frameAvailable = false
            }
        }

        GLES20.glClearColor(0f, 0f, 0f, 0f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

        if (program == 0) return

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
