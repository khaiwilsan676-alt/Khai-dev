package com.hurry.voicechat

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class RoomAvatarCropDragMode {
    NONE, MOVE, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT, IMAGE_PAN
}

private fun roomComputeAvatarBaseScale(boxW: Float, boxH: Float, imgW: Float, imgH: Float): Float {
    val pad = 32f
    val availW = (boxW - pad).coerceAtLeast(1f)
    val availH = (boxH - pad).coerceAtLeast(1f)
    return min(availW / imgW.coerceAtLeast(1f), availH / imgH.coerceAtLeast(1f))
}

private fun roomDecodeOrientedAvatarBitmap(context: Context, uri: Uri, maxDim: Int = 2048): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

    var sample = 1
    while (bounds.outWidth / (sample * 2) >= maxDim || bounds.outHeight / (sample * 2) >= maxDim) {
        sample *= 2
    }
    val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
    val decoded = context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, decodeOpts)
    } ?: return@runCatching null

    val orientation = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                android.media.ExifInterface(stream).getAttributeInt(
                    android.media.ExifInterface.TAG_ORIENTATION,
                    android.media.ExifInterface.ORIENTATION_NORMAL
                )
            }
        }.getOrDefault(android.media.ExifInterface.ORIENTATION_NORMAL)
    } else {
        android.media.ExifInterface.ORIENTATION_NORMAL
    }

    val matrix = android.graphics.Matrix()
    when (orientation) {
        android.media.ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        android.media.ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        android.media.ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        android.media.ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
        android.media.ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        android.media.ExifInterface.ORIENTATION_TRANSPOSE -> {
            matrix.postRotate(90f)
            matrix.postScale(-1f, 1f)
        }
        android.media.ExifInterface.ORIENTATION_TRANSVERSE -> {
            matrix.postRotate(270f)
            matrix.postScale(-1f, 1f)
        }
        else -> return@runCatching decoded
    }
    val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
    if (rotated !== decoded) decoded.recycle()
    rotated
}.getOrNull()

private fun roomCropSquareAvatarToDataUri(
    bitmap: Bitmap,
    boxW: Float,
    boxH: Float,
    scale: Float,
    imageOffset: Offset,
    cropLeft: Float,
    cropTop: Float,
    cropSize: Float
): String? = runCatching {
    val imgW = bitmap.width.toFloat()
    val imgH = bitmap.height.toFloat()
    val baseScale = roomComputeAvatarBaseScale(boxW, boxH, imgW, imgH)
    val renderW = imgW * baseScale * scale
    val renderH = imgH * baseScale * scale
    val imgLeft = boxW / 2f - renderW / 2f + imageOffset.x
    val imgTop = boxH / 2f - renderH / 2f + imageOffset.y

    val pxPerScreenX = imgW / renderW.coerceAtLeast(1f)
    val pxPerScreenY = imgH / renderH.coerceAtLeast(1f)

    val srcX = ((cropLeft - imgLeft) * pxPerScreenX).roundToInt().coerceIn(0, (bitmap.width - 1).coerceAtLeast(0))
    val srcY = ((cropTop - imgTop) * pxPerScreenY).roundToInt().coerceIn(0, (bitmap.height - 1).coerceAtLeast(0))
    val maxSideW = (bitmap.width - srcX).coerceAtLeast(1)
    val maxSideH = (bitmap.height - srcY).coerceAtLeast(1)
    val targetSide = (cropSize * ((pxPerScreenX + pxPerScreenY) / 2f)).roundToInt()
        .coerceIn(1, min(maxSideW, maxSideH))

    val cropped = Bitmap.createBitmap(bitmap, srcX, srcY, targetSide, targetSide)
    val finalBmp = if (cropped.width > 1024) {
        Bitmap.createScaledBitmap(cropped, 1024, 1024, true)
    } else {
        cropped
    }
    val out = ByteArrayOutputStream()
    finalBmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
    if (finalBmp !== cropped) finalBmp.recycle()
    if (cropped !== bitmap) cropped.recycle()
    "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
}.getOrNull()

@Composable
fun RoomAvatarCropDialog(uriToCrop: String?, onCancel: () -> Unit, onSave: (String) -> Unit) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var cropSaving by remember(uriToCrop) { mutableStateOf(false) }
    // Avatar Crop Dialog: black background, status-bar-safe top controls, and interactive square crop.
    if (uriToCrop != null) {
        Dialog(
            onDismissRequest = { if (!cropSaving) onCancel() },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            val density = LocalDensity.current
            val statusBarInsetTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            val statusBarTopPadding = remember(statusBarInsetTop, context) {
                if (statusBarInsetTop > 0.dp) {
                    statusBarInsetTop
                } else {
                    val resId = context.resources.getIdentifier("status_bar_height", "dimen", "android")
                    val px = if (resId > 0) context.resources.getDimensionPixelSize(resId) else 0
                    if (px > 0) with(density) { px.toDp() } else 28.dp
                }
            }

            var cropBitmap by remember(uriToCrop) { mutableStateOf<Bitmap?>(null) }
            var scale by remember(uriToCrop) { mutableFloatStateOf(1f) }
            var imageOffset by remember(uriToCrop) { mutableStateOf(Offset.Zero) }
            var cropLeft by remember(uriToCrop) { mutableFloatStateOf(0f) }
            var cropTop by remember(uriToCrop) { mutableFloatStateOf(0f) }
            var cropSize by remember(uriToCrop) { mutableFloatStateOf(0f) }
            var cropInitialized by remember(uriToCrop) { mutableStateOf(false) }
            var viewportW by remember(uriToCrop) { mutableFloatStateOf(0f) }
            var viewportH by remember(uriToCrop) { mutableFloatStateOf(0f) }

            LaunchedEffect(uriToCrop) {
                val raw = uriToCrop ?: return@LaunchedEffect
                cropBitmap = withContext(Dispatchers.IO) {
                    roomDecodeOrientedAvatarBitmap(context, Uri.parse(raw))
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .windowInsetsPadding(WindowInsets.navigationBars)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            top = statusBarTopPadding + 8.dp,
                            bottom = 8.dp,
                            start = 16.dp,
                            end = 16.dp
                        ),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Cancel",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.clickable(enabled = !cropSaving) { onCancel() }.padding(8.dp)
                    )
                    Box(
                        modifier = Modifier.clickable(enabled = !cropSaving) {
                            val sourceUri = uriToCrop
                            if (sourceUri != null) {
                                cropSaving = true
                                coroutineScope.launch {
                                    try {
                                        val cropped = withContext(Dispatchers.IO) {
                                            val bmp = cropBitmap
                                            if (bmp != null && viewportW > 0f && viewportH > 0f && cropSize > 1f) {
                                                roomCropSquareAvatarToDataUri(bmp, viewportW, viewportH, scale, imageOffset, cropLeft, cropTop, cropSize)
                                            } else ProfilePersistence.imageDataUri(context, Uri.parse(sourceUri))
                                        } ?: error("Could not read this image. Please choose it again.")
                                        onSave(cropped)
                                    } catch (error: Throwable) {
                                        android.widget.Toast.makeText(context, error.message ?: "Image crop failed", android.widget.Toast.LENGTH_LONG).show()
                                    } finally { cropSaving = false }
                                }
                            }
                        }.padding(8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Save", color = Color(0xFF1DC4E9), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .background(Color.Black)
                        .clipToBounds()
                ) {
                    val boxW = constraints.maxWidth.toFloat()
                    val boxH = constraints.maxHeight.toFloat()

                    LaunchedEffect(boxW, boxH) {
                        viewportW = boxW
                        viewportH = boxH
                    }

                    val bmp = cropBitmap
                    if (bmp != null && boxW > 0f && boxH > 0f) {
                        val imgW = bmp.width.toFloat()
                        val imgH = bmp.height.toFloat()
                        val baseScale = roomComputeAvatarBaseScale(boxW, boxH, imgW, imgH)
                        val baseW = imgW * baseScale
                        val baseH = imgH * baseScale
                        val minCropSize = min(min(baseW, baseH), with(density) { 80.dp.toPx() })

                        LaunchedEffect(uriToCrop, bmp, boxW, boxH) {
                            if (!cropInitialized || cropSize <= 0f) {
                                val initSide = (min(baseW, baseH) * 0.85f).coerceAtLeast(minCropSize)
                                cropSize = initSide
                                cropLeft = (boxW - initSide) / 2f
                                cropTop = (boxH - initSide) / 2f
                                cropInitialized = true
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(uriToCrop, bmp, boxW, boxH) {
                                    val touchHandleRadius = with(density) { 34.dp.toPx() }
                                    awaitEachGesture {
                                        val firstDown = awaitFirstDown(requireUnconsumed = false)
                                        val p = firstDown.position

                                        val corners = listOf(
                                            RoomAvatarCropDragMode.TOP_LEFT to Offset(cropLeft, cropTop),
                                            RoomAvatarCropDragMode.TOP_RIGHT to Offset(cropLeft + cropSize, cropTop),
                                            RoomAvatarCropDragMode.BOTTOM_LEFT to Offset(cropLeft, cropTop + cropSize),
                                            RoomAvatarCropDragMode.BOTTOM_RIGHT to Offset(cropLeft + cropSize, cropTop + cropSize)
                                        )
                                        val closestCorner = corners
                                            .map { (mode, pt) ->
                                                mode to hypot((p.x - pt.x).toDouble(), (p.y - pt.y).toDouble()).toFloat()
                                            }
                                            .filter { it.second <= touchHandleRadius }
                                            .minByOrNull { it.second }

                                        var dragMode = when {
                                            closestCorner != null -> closestCorner.first
                                            p.x in cropLeft..(cropLeft + cropSize) && p.y in cropTop..(cropTop + cropSize) -> RoomAvatarCropDragMode.MOVE
                                            else -> RoomAvatarCropDragMode.IMAGE_PAN
                                        }

                                        var anchorX = 0f
                                        var anchorY = 0f
                                        when (dragMode) {
                                            RoomAvatarCropDragMode.TOP_LEFT -> {
                                                anchorX = cropLeft + cropSize
                                                anchorY = cropTop + cropSize
                                            }
                                            RoomAvatarCropDragMode.TOP_RIGHT -> {
                                                anchorX = cropLeft
                                                anchorY = cropTop + cropSize
                                            }
                                            RoomAvatarCropDragMode.BOTTOM_LEFT -> {
                                                anchorX = cropLeft + cropSize
                                                anchorY = cropTop
                                            }
                                            RoomAvatarCropDragMode.BOTTOM_RIGHT -> {
                                                anchorX = cropLeft
                                                anchorY = cropTop
                                            }
                                            else -> Unit
                                        }

                                        do {
                                            val event = awaitPointerEvent()
                                            val activePointers = event.changes.filter { it.pressed }
                                            if (activePointers.size >= 2) {
                                                val zoomChange = event.calculateZoom()
                                                val panChange = event.calculatePan()
                                                if (zoomChange != 1f || panChange != Offset.Zero) {
                                                    val nextScale = (scale * zoomChange).coerceIn(1f, 5f)
                                                    val nextW = baseW * nextScale
                                                    val nextH = baseH * nextScale
                                                    val maxOffX = max(0f, (nextW - baseW) / 2f)
                                                    val maxOffY = max(0f, (nextH - baseH) / 2f)
                                                    scale = nextScale
                                                    imageOffset = Offset(
                                                        (imageOffset.x + panChange.x).coerceIn(-maxOffX, maxOffX),
                                                        (imageOffset.y + panChange.y).coerceIn(-maxOffY, maxOffY)
                                                    )
                                                    val curLeft = (boxW / 2f - nextW / 2f + imageOffset.x).coerceAtLeast(0f)
                                                    val curTop = (boxH / 2f - nextH / 2f + imageOffset.y).coerceAtLeast(0f)
                                                    val curRight = (boxW / 2f + nextW / 2f + imageOffset.x).coerceAtMost(boxW)
                                                    val curBottom = (boxH / 2f + nextH / 2f + imageOffset.y).coerceAtMost(boxH)
                                                    val maxSide = min(curRight - curLeft, curBottom - curTop).coerceAtLeast(1f)
                                                    val clampedSize = cropSize.coerceIn(min(minCropSize, maxSide), maxSide)
                                                    cropSize = clampedSize
                                                    cropLeft = cropLeft.coerceIn(curLeft, (curRight - clampedSize).coerceAtLeast(curLeft))
                                                    cropTop = cropTop.coerceIn(curTop, (curBottom - clampedSize).coerceAtLeast(curTop))
                                                }
                                                activePointers.forEach { it.consume() }
                                                dragMode = RoomAvatarCropDragMode.NONE
                                            } else if (activePointers.size == 1 && dragMode != RoomAvatarCropDragMode.NONE) {
                                                val change = activePointers.first()
                                                val dragDelta = change.positionChange()
                                                val curW = baseW * scale
                                                val curH = baseH * scale
                                                val visLeft = (boxW / 2f - curW / 2f + imageOffset.x).coerceAtLeast(0f)
                                                val visTop = (boxH / 2f - curH / 2f + imageOffset.y).coerceAtLeast(0f)
                                                val visRight = (boxW / 2f + curW / 2f + imageOffset.x).coerceAtMost(boxW)
                                                val visBottom = (boxH / 2f + curH / 2f + imageOffset.y).coerceAtMost(boxH)
                                                val pos = change.position

                                                when (dragMode) {
                                                    RoomAvatarCropDragMode.MOVE -> {
                                                        cropLeft = (cropLeft + dragDelta.x).coerceIn(visLeft, (visRight - cropSize).coerceAtLeast(visLeft))
                                                        cropTop = (cropTop + dragDelta.y).coerceIn(visTop, (visBottom - cropSize).coerceAtLeast(visTop))
                                                    }
                                                    RoomAvatarCropDragMode.TOP_LEFT -> {
                                                        val maxAllowed = min(anchorX - visLeft, anchorY - visTop).coerceAtLeast(minCropSize)
                                                        val desired = ((anchorX - pos.x) + (anchorY - pos.y)) / 2f
                                                        val nextSize = desired.coerceIn(min(minCropSize, maxAllowed), maxAllowed)
                                                        cropSize = nextSize
                                                        cropLeft = anchorX - nextSize
                                                        cropTop = anchorY - nextSize
                                                    }
                                                    RoomAvatarCropDragMode.TOP_RIGHT -> {
                                                        val maxAllowed = min(visRight - anchorX, anchorY - visTop).coerceAtLeast(minCropSize)
                                                        val desired = ((pos.x - anchorX) + (anchorY - pos.y)) / 2f
                                                        val nextSize = desired.coerceIn(min(minCropSize, maxAllowed), maxAllowed)
                                                        cropSize = nextSize
                                                        cropLeft = anchorX
                                                        cropTop = anchorY - nextSize
                                                    }
                                                    RoomAvatarCropDragMode.BOTTOM_LEFT -> {
                                                        val maxAllowed = min(anchorX - visLeft, visBottom - anchorY).coerceAtLeast(minCropSize)
                                                        val desired = ((anchorX - pos.x) + (pos.y - anchorY)) / 2f
                                                        val nextSize = desired.coerceIn(min(minCropSize, maxAllowed), maxAllowed)
                                                        cropSize = nextSize
                                                        cropLeft = anchorX - nextSize
                                                        cropTop = anchorY
                                                    }
                                                    RoomAvatarCropDragMode.BOTTOM_RIGHT -> {
                                                        val maxAllowed = min(visRight - anchorX, visBottom - anchorY).coerceAtLeast(minCropSize)
                                                        val desired = ((pos.x - anchorX) + (pos.y - anchorY)) / 2f
                                                        val nextSize = desired.coerceIn(min(minCropSize, maxAllowed), maxAllowed)
                                                        cropSize = nextSize
                                                        cropLeft = anchorX
                                                        cropTop = anchorY
                                                    }
                                                    RoomAvatarCropDragMode.IMAGE_PAN -> {
                                                        val maxOffX = max(0f, (curW - baseW) / 2f)
                                                        val maxOffY = max(0f, (curH - baseH) / 2f)
                                                        imageOffset = Offset(
                                                            (imageOffset.x + dragDelta.x).coerceIn(-maxOffX, maxOffX),
                                                            (imageOffset.y + dragDelta.y).coerceIn(-maxOffY, maxOffY)
                                                        )
                                                        val nLeft = (boxW / 2f - curW / 2f + imageOffset.x).coerceAtLeast(0f)
                                                        val nTop = (boxH / 2f - curH / 2f + imageOffset.y).coerceAtLeast(0f)
                                                        val nRight = (boxW / 2f + curW / 2f + imageOffset.x).coerceAtMost(boxW)
                                                        val nBottom = (boxH / 2f + curH / 2f + imageOffset.y).coerceAtMost(boxH)
                                                        cropLeft = cropLeft.coerceIn(nLeft, (nRight - cropSize).coerceAtLeast(nLeft))
                                                        cropTop = cropTop.coerceIn(nTop, (nBottom - cropSize).coerceAtLeast(nTop))
                                                    }
                                                    RoomAvatarCropDragMode.NONE -> Unit
                                                }
                                                if (dragDelta != Offset.Zero) change.consume()
                                            }
                                        } while (event.changes.any { it.pressed })
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Image to Crop",
                                contentScale = ContentScale.FillBounds,
                                modifier = Modifier
                                    .size(
                                        width = with(density) { baseW.toDp() },
                                        height = with(density) { baseH.toDp() }
                                    )
                                    .graphicsLayer(
                                        scaleX = scale,
                                        scaleY = scale,
                                        translationX = imageOffset.x,
                                        translationY = imageOffset.y
                                    )
                            )

                            if (cropSize > 0f) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val scrimColor = Color.Black.copy(alpha = 0.65f)
                                    val left = cropLeft
                                    val top = cropTop
                                    val right = cropLeft + cropSize
                                    val bottom = cropTop + cropSize

                                    drawRect(
                                        color = scrimColor,
                                        topLeft = Offset(0f, 0f),
                                        size = androidx.compose.ui.geometry.Size(size.width, top.coerceAtLeast(0f))
                                    )
                                    drawRect(
                                        color = scrimColor,
                                        topLeft = Offset(0f, bottom),
                                        size = androidx.compose.ui.geometry.Size(size.width, (size.height - bottom).coerceAtLeast(0f))
                                    )
                                    drawRect(
                                        color = scrimColor,
                                        topLeft = Offset(0f, top),
                                        size = androidx.compose.ui.geometry.Size(left.coerceAtLeast(0f), cropSize)
                                    )
                                    drawRect(
                                        color = scrimColor,
                                        topLeft = Offset(right, top),
                                        size = androidx.compose.ui.geometry.Size((size.width - right).coerceAtLeast(0f), cropSize)
                                    )

                                    drawRect(
                                        color = Color.White,
                                        topLeft = Offset(left, top),
                                        size = androidx.compose.ui.geometry.Size(cropSize, cropSize),
                                        style = Stroke(width = 1.5.dp.toPx())
                                    )

                                    val gridColor = Color.White.copy(alpha = 0.45f)
                                    val gridStroke = 1.dp.toPx()
                                    val third = cropSize / 3f
                                    drawLine(gridColor, Offset(left + third, top), Offset(left + third, bottom), strokeWidth = gridStroke)
                                    drawLine(gridColor, Offset(left + third * 2f, top), Offset(left + third * 2f, bottom), strokeWidth = gridStroke)
                                    drawLine(gridColor, Offset(left, top + third), Offset(right, top + third), strokeWidth = gridStroke)
                                    drawLine(gridColor, Offset(left, top + third * 2f), Offset(right, top + third * 2f), strokeWidth = gridStroke)

                                    val handleLen = (cropSize * 0.14f).coerceIn(18.dp.toPx(), 28.dp.toPx())
                                    val handleStroke = 3.5.dp.toPx()
                                    drawLine(Color.White, Offset(left, top), Offset(left + handleLen, top), strokeWidth = handleStroke, cap = StrokeCap.Square)
                                    drawLine(Color.White, Offset(left, top), Offset(left, top + handleLen), strokeWidth = handleStroke, cap = StrokeCap.Square)

                                    drawLine(Color.White, Offset(right, top), Offset(right - handleLen, top), strokeWidth = handleStroke, cap = StrokeCap.Square)
                                    drawLine(Color.White, Offset(right, top), Offset(right, top + handleLen), strokeWidth = handleStroke, cap = StrokeCap.Square)

                                    drawLine(Color.White, Offset(left, bottom), Offset(left + handleLen, bottom), strokeWidth = handleStroke, cap = StrokeCap.Square)
                                    drawLine(Color.White, Offset(left, bottom), Offset(left, bottom - handleLen), strokeWidth = handleStroke, cap = StrokeCap.Square)

                                    drawLine(Color.White, Offset(right, bottom), Offset(right - handleLen, bottom), strokeWidth = handleStroke, cap = StrokeCap.Square)
                                    drawLine(Color.White, Offset(right, bottom), Offset(right, bottom - handleLen), strokeWidth = handleStroke, cap = StrokeCap.Square)
                                }
                            }
                        }
                    } else {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = Color.White)
                        }
                    }
                }
            }
        }
    }
}
