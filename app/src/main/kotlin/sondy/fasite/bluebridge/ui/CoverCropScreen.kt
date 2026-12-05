package sondy.fasite.bluebridge.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import sondy.fasite.bluebridge.designsystem.*

/**
 * Clean, interactive 2:3 (0.70 aspect ratio) book cover crop & frame selection screen.
 * Supports pinch-to-zoom and drag-to-pan with bounded frame clamping so the cover never shows blank edges.
 */
@Composable
fun CoverCropScreen(
    sourceUri: Uri?,
    onDecodeBitmap: suspend (Uri) -> Bitmap,
    onCancel: () -> Unit,
    onConfirmCrop: (Bitmap, Float, Float, Float, Float) -> Unit,
) {
    val type = SondyTheme.typography
    var bitmap by remember(sourceUri) { mutableStateOf<Bitmap?>(null) }
    var loadError by remember(sourceUri) { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    LaunchedEffect(sourceUri) {
        if (sourceUri == null) {
            loadError = "未选择图片"
            return@LaunchedEffect
        }
        bitmap = null
        loadError = null
        runCatching { onDecodeBitmap(sourceUri) }
            .onSuccess { bmp -> bitmap = bmp }
            .onFailure { err -> loadError = err.message ?: "无法读取所选图片，请重新选择" }
    }

    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var userScale by remember(sourceUri) { mutableFloatStateOf(1f) }
    var offsetX by remember(sourceUri) { mutableFloatStateOf(0f) }
    var offsetY by remember(sourceUri) { mutableFloatStateOf(0f) }

    // Cover aspect ratio matches SondyBookCover (0.70f)
    val cropAspect = 0.70f

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF100E0C))
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // Top minimal dark bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            TextButton(onClick = onCancel, enabled = !saving) {
                Text("取消", color = Color(0xD9F4F0E7), fontSize = 14.5.sp)
            }
            Text(
                text = "框选封面",
                fontFamily = type.serifFamily,
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium,
                color = Color(0xFFF4F0E7),
            )
            TextButton(
                onClick = {
                    userScale = 1f
                    offsetX = 0f
                    offsetY = 0f
                },
                enabled = !saving && bitmap != null,
            ) {
                Text("重置", color = Color(0xB8F4F0E7), fontSize = 14.sp)
            }
        }

        // Interactive Crop Viewport
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds()
                .onSizeChanged { viewportSize = it },
            contentAlignment = Alignment.Center,
        ) {
            val bmp = bitmap
            when {
                loadError != null -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(24.dp),
                    ) {
                        Text(loadError!!, style = type.sub, color = Color(0xFFD9B8A8))
                        SondyButton(text = "返回重试", style = ButtonStyle.SOFT, onClick = onCancel)
                    }
                }
                bmp == null -> {
                    CircularProgressIndicator(color = Color(0xFFD98B6A), strokeWidth = 2.dp)
                }
                else -> {
                    val vpW = viewportSize.width.toFloat().coerceAtLeast(1f)
                    val vpH = viewportSize.height.toFloat().coerceAtLeast(1f)
                    val maxCropW = vpW * 0.76f
                    val maxCropH = vpH * 0.74f
                    val cropW = minOf(maxCropW, maxCropH * cropAspect)
                    val cropH = cropW / cropAspect

                    val imgAspect = bmp.width.toFloat() / bmp.height.toFloat().coerceAtLeast(1f)
                    // Base size so image completely covers the crop frame at userScale == 1f
                    val baseImgW: Float
                    val baseImgH: Float
                    if (imgAspect > cropAspect) {
                        baseImgH = cropH
                        baseImgW = cropH * imgAspect
                    } else {
                        baseImgW = cropW
                        baseImgH = cropW / imgAspect
                    }

                    val displayedW = baseImgW * userScale
                    val displayedH = baseImgH * userScale
                    val maxPanX = ((displayedW - cropW) / 2f).coerceAtLeast(0f)
                    val maxPanY = ((displayedH - cropH) / 2f).coerceAtLeast(0f)

                    // Clamp offsets cleanly whenever scale or viewport changes
                    val clampedX = offsetX.coerceIn(-maxPanX, maxPanX)
                    val clampedY = offsetY.coerceIn(-maxPanY, maxPanY)

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(bmp, cropW, cropH) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    val nextScale = (userScale * zoom).coerceIn(1f, 4f)
                                    val nextDispW = baseImgW * nextScale
                                    val nextDispH = baseImgH * nextScale
                                    val nextMaxX = ((nextDispW - cropW) / 2f).coerceAtLeast(0f)
                                    val nextMaxY = ((nextDispH - cropH) / 2f).coerceAtLeast(0f)
                                    userScale = nextScale
                                    offsetX = (offsetX + pan.x).coerceIn(-nextMaxX, nextMaxX)
                                    offsetY = (offsetY + pan.y).coerceIn(-nextMaxY, nextMaxY)
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        val density = androidx.compose.ui.platform.LocalDensity.current
                        val baseWDp = with(density) { baseImgW.toDp() }
                        val baseHDp = with(density) { baseImgH.toDp() }

                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "封面预览",
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier
                                .size(baseWDp, baseHDp)
                                .graphicsLayer {
                                    scaleX = userScale
                                    scaleY = userScale
                                    translationX = clampedX
                                    translationY = clampedY
                                },
                        )

                        // Dimmed mask + crisp 2:3 book cover frame + subtle rule-of-thirds grid
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val left = (size.width - cropW) / 2f
                            val top = (size.height - cropH) / 2f
                            val cornerPx = 8.dp.toPx()
                            val cutout = Path().apply {
                                addRoundRect(
                                    RoundRect(
                                        rect = Rect(left, top, left + cropW, top + cropH),
                                        cornerRadius = CornerRadius(cornerPx, cornerPx),
                                    ),
                                )
                            }
                            clipPath(cutout, clipOp = ClipOp.Difference) {
                                drawRect(Color(0xB80A0908))
                            }

                            // Subtle rule-of-thirds guide lines
                            val gridColor = Color.White.copy(alpha = 0.20f)
                            for (i in 1..2) {
                                val gx = left + cropW * (i / 3f)
                                val gy = top + cropH * (i / 3f)
                                drawLine(gridColor, Offset(gx, top), Offset(gx, top + cropH), strokeWidth = 0.75.dp.toPx())
                                drawLine(gridColor, Offset(left, gy), Offset(left + cropW, gy), strokeWidth = 0.75.dp.toPx())
                            }

                            // Crisp frame border
                            drawRoundRect(
                                color = Color(0xE6F4F0E7),
                                topLeft = Offset(left, top),
                                size = Size(cropW, cropH),
                                cornerRadius = CornerRadius(cornerPx, cornerPx),
                                style = Stroke(width = 1.5.dp.toPx()),
                            )
                        }
                    }
                }
            }
        }

        // Bottom confirm bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "双指缩放并拖动图片，调整至合适封面构图",
                style = type.caption,
                color = Color(0x99F4F0E7),
            )
            SondyButton(
                text = if (saving) "正在保存…" else "使用此封面",
                style = ButtonStyle.ACCENT,
                loading = saving,
                enabled = bitmap != null && !saving,
                height = 50.dp,
                onClick = {
                    val bmp = bitmap ?: return@SondyButton
                    val vpW = viewportSize.width.toFloat().coerceAtLeast(1f)
                    val vpH = viewportSize.height.toFloat().coerceAtLeast(1f)
                    val maxCropW = vpW * 0.76f
                    val maxCropH = vpH * 0.74f
                    val cropW = minOf(maxCropW, maxCropH * cropAspect)
                    val cropH = cropW / cropAspect
                    val imgAspect = bmp.width.toFloat() / bmp.height.toFloat().coerceAtLeast(1f)
                    val baseImgW = if (imgAspect > cropAspect) cropH * imgAspect else cropW
                    val baseImgH = if (imgAspect > cropAspect) cropH else cropW / imgAspect
                    val dispW = baseImgW * userScale
                    val dispH = baseImgH * userScale
                    val maxPanX = ((dispW - cropW) / 2f).coerceAtLeast(0f)
                    val maxPanY = ((dispH - cropH) / 2f).coerceAtLeast(0f)
                    val cx = offsetX.coerceIn(-maxPanX, maxPanX)
                    val cy = offsetY.coerceIn(-maxPanY, maxPanY)

                    // Convert crop frame rectangle in displayed image coordinates to normalized [0..1]
                    val leftFrac = ((dispW - cropW) / 2f - cx) / dispW
                    val topFrac = ((dispH - cropH) / 2f - cy) / dispH
                    val widthFrac = cropW / dispW
                    val heightFrac = cropH / dispH

                    saving = true
                    onConfirmCrop(bmp, leftFrac, topFrac, widthFrac, heightFrac)
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
