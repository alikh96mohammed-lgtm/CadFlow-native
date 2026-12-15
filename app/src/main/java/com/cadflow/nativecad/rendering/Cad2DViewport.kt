package com.cadflow.nativecad.rendering

import android.graphics.Paint as AndroidPaint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntSize
import com.cadflow.nativecad.domain.engine.CadGeometryEngine
import com.cadflow.nativecad.domain.model.*
import kotlin.math.*

data class Camera2DState(
    val centerX: Float = 6f,
    val centerY: Float = 5f,
    val zoom: Float = 48f // pixels per world unit, supports 1e-6f..1e6f
)

@Composable
fun Cad2DViewport(
    document: CadDocument,
    camera: Camera2DState,
    sunlightMode: Boolean,
    showGrid: Boolean,
    activeTool: ActiveTool,
    snapModes: Set<SnapMode>,
    selectedEntityId: String?,
    draftPoints: List<Vec2>,
    markups: List<MarkupItem>,
    diffResult: CadDiffResult?,
    unit: MeasureUnit,
    onCameraChange: (Camera2DState) -> Unit,
    onViewportSize: (IntSize) -> Unit,
    onTapWorld: (Vec2, SnapResult?) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var canvasSize by remember { mutableStateOf(IntSize(1, 1)) }
    var activeSnap by remember { mutableStateOf<SnapResult?>(null) }
    val visibleLayers = remember(document.layers) { document.layers.filter { it.visible }.map { it.name }.toSet() }
    val layerColors = remember(document.layers) { document.layers.associate { it.name to it.colorArgb } }

    val latestCam by rememberUpdatedState(camera)
    val latestDoc by rememberUpdatedState(document)
    val latestSnapModes by rememberUpdatedState(snapModes)

    fun screenToWorld(pos: Offset, cam: Camera2DState, sz: IntSize): Vec2 = Vec2(
        x = (pos.x - sz.width * 0.5f) / cam.zoom + cam.centerX,
        y = (sz.height * 0.5f - pos.y) / cam.zoom + cam.centerY
    )

    fun worldToScreen(pt: Vec2, cam: Camera2DState, sz: IntSize): Offset = Offset(
        x = (pt.x - cam.centerX) * cam.zoom + sz.width * 0.5f,
        y = sz.height * 0.5f - (pt.y - cam.centerY) * cam.zoom
    )

    val bgColor = if (sunlightMode) Color(0xFFFDFEFE) else Color(0xFF0B0E14)
    val gridMinor = if (sunlightMode) Color(0x180F172A) else Color(0x1494A3B8)
    val gridMajor = if (sunlightMode) Color(0x300F172A) else Color(0x2A94A3B8)

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .background(bgColor)
            .onSizeChanged {
                canvasSize = it
                onViewportSize(it)
            }
            .pointerInput(Unit) {
                detectTransformGestures { centroid, pan, zoomChange, _ ->
                    val cam = latestCam
                    val newZoom = (cam.zoom * zoomChange).coerceIn(1e-6f, 1e6f)
                    val worldBefore = screenToWorld(centroid, cam, canvasSize)
                    val newCx = worldBefore.x - (centroid.x + pan.x - canvasSize.width * 0.5f) / newZoom
                    val newCy = worldBefore.y + (centroid.y + pan.y - canvasSize.height * 0.5f) / newZoom
                    onCameraChange(Camera2DState(newCx, newCy, newZoom))
                }
            }
            .pointerInput(activeTool, visibleLayers) {
                detectTapGestures { tapOffset ->
                    val cam = latestCam
                    val rawWorld = screenToWorld(tapOffset, cam, canvasSize)
                    val apertureWorld = 28f / cam.zoom
                    val snap = CadGeometryEngine.findBestSnap(
                        pointerWorld = rawWorld,
                        entities = latestDoc.entities,
                        visibleLayers = visibleLayers,
                        activeModes = latestSnapModes,
                        apertureWorld = apertureWorld
                    )
                    activeSnap = snap
                    if (snap != null) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    onTapWorld(snap?.point ?: rawWorld, snap)
                }
            }
    ) {
        val sz = IntSize(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1))
        val tl = screenToWorld(Offset(-40f, -40f), camera, sz)
        val br = screenToWorld(Offset(size.width + 40f, size.height + 40f), camera, sz)
        val viewportBox = BoundingBox2D(min(tl.x, br.x), min(tl.y, br.y), max(tl.x, br.x), max(tl.y, br.y))

        if (showGrid) {
            drawAdaptiveGrid(camera, sz, viewportBox, gridMinor, gridMajor)
        }

        // Revision Diff Mode vs Standard Mode with O(1) Frustum Culling
        if (diffResult != null) {
            diffResult.unchanged.forEach { e ->
                if (e.bounds().intersects(viewportBox)) drawCadEntity(e, Color(0x6664748B), camera, sz, false)
            }
            diffResult.removed.forEach { e ->
                if (e.bounds().intersects(viewportBox)) drawCadEntity(e, Color(0xFFEF4444), camera, sz, false, 2.5f)
            }
            diffResult.added.forEach { e ->
                if (e.bounds().intersects(viewportBox)) drawCadEntity(e, Color(0xFF22C55E), camera, sz, false, 2.8f)
            }
        } else {
            for (e in document.entities) {
                if (e.layer !in visibleLayers) continue
                if (!e.bounds().intersects(viewportBox)) continue
                val isSelected = e.id == selectedEntityId
                val rawHex = e.colorArgb ?: layerColors[e.layer] ?: 0xFFF1F5F9L
                val col = adaptColorForSunlight(Color(rawHex), sunlightMode)
                drawCadEntity(e, if (isSelected) Color(0xFF38BDF8) else col, camera, sz, isSelected)
            }
        }

        // Non-destructive Engineering Markup Layer
        for (m in markups) {
            val col = Color(m.colorArgb)
            when (m) {
                is MarkupItem.Callout -> {
                    val a = worldToScreen(m.anchor, camera, sz)
                    val b = worldToScreen(m.labelPos, camera, sz)
                    drawLine(col, a, b, strokeWidth = 3f)
                    drawCircle(col, 6f, a)
                    drawContext.canvas.nativeCanvas.drawText(
                        m.note, b.x + 8f, b.y - 6f,
                        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                            color = m.colorArgb.toInt(); textSize = 30f; isFakeBoldText = true
                        }
                    )
                }
                is MarkupItem.RevCloud -> {
                    val p1 = worldToScreen(Vec2(m.min.x, m.max.y), camera, sz)
                    val p2 = worldToScreen(Vec2(m.max.x, m.min.y), camera, sz)
                    drawRect(
                        color = col,
                        topLeft = Offset(min(p1.x, p2.x), min(p1.y, p2.y)),
                        size = Size(abs(p2.x - p1.x), abs(p2.y - p1.y)),
                        style = Stroke(width = 3.2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 8f)))
                    )
                }
                is MarkupItem.PinNote -> {
                    val p = worldToScreen(m.position, camera, sz)
                    drawCircle(col, 14f, p)
                    drawCircle(Color.White, 5f, p)
                }
            }
        }

        // Active Measurement / Draft Points Overlay
        if (draftPoints.isNotEmpty()) {
            val pts = draftPoints.map { worldToScreen(it, camera, sz) }
            val measCol = if (sunlightMode) Color(0xFF0284C7) else Color(0xFF2DD4BF)
            for (i in 0 until pts.lastIndex) {
                drawLine(measCol, pts[i], pts[i + 1], strokeWidth = 3.5f)
            }
            pts.forEach { drawCircle(measCol, 7f, it) }
            if (activeTool == ActiveTool.MEASURE_DISTANCE && draftPoints.size >= 2) {
                val dist = draftPoints[0].distanceTo(draftPoints[1])
                val mid = Offset((pts[0].x + pts[1].x) * 0.5f, (pts[0].y + pts[1].y) * 0.5f - 16f)
                drawContext.canvas.nativeCanvas.drawText(
                    unit.formatLength(dist), mid.x, mid.y,
                    AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                        color = if (sunlightMode) 0xFF0369A1.toInt() else 0xFF2DD4BF.toInt()
                        textSize = 34f; isFakeBoldText = true
                    }
                )
            }
        }

        // Active OSNAP Reticle Indicator
        activeSnap?.let { snap ->
            val sp = worldToScreen(snap.point, camera, sz)
            val snapCol = Color(0xFFFACC15)
            drawRect(snapCol, topLeft = Offset(sp.x - 10f, sp.y - 10f), size = Size(20f, 20f), style = Stroke(2.8f))
        }
    }
}

private fun adaptColorForSunlight(c: Color, sunlight: Boolean): Color {
    if (!sunlight) {
        return if (c.red < 0.08f && c.green < 0.08f && c.blue < 0.08f) Color(0xFFF1F5F9) else c
    }
    return if (c.red > 0.85f && c.green > 0.85f && c.blue > 0.85f) Color(0xFF0F172A) else c
}

private fun DrawScope.drawAdaptiveGrid(
    camera: Camera2DState,
    sz: IntSize,
    vp: BoundingBox2D,
    minor: Color,
    major: Color
) {
    val raw = 56f / camera.zoom.coerceAtLeast(1e-6f)
    if (!raw.isFinite() || raw <= 0f) return
    val mag = 10f.pow(floor(log10(raw)))
    val norm = raw / mag
    val step = if (norm < 2f) mag else if (norm < 5f) mag * 2f else mag * 5f
    val maxLines = 120

    val xStart = floor(vp.minX / step) * step
    val xEnd = ceil(vp.maxX / step) * step
    if ((xEnd - xStart) / step <= maxLines) {
        var x = xStart; var c = 0
        while (x <= xEnd && c++ < maxLines) {
            val sx = (x - camera.centerX) * camera.zoom + sz.width * 0.5f
            val isMaj = abs((x / step).roundToInt() % 5) == 0
            drawLine(if (isMaj) major else minor, Offset(sx, 0f), Offset(sx, size.height), strokeWidth = 1f)
            x += step
        }
    }
    val yStart = floor(vp.minY / step) * step
    val yEnd = ceil(vp.maxY / step) * step
    if ((yEnd - yStart) / step <= maxLines) {
        var y = yStart; var c = 0
        while (y <= yEnd && c++ < maxLines) {
            val sy = sz.height * 0.5f - (y - camera.centerY) * camera.zoom
            val isMaj = abs((y / step).roundToInt() % 5) == 0
            drawLine(if (isMaj) major else minor, Offset(0f, sy), Offset(size.width, sy), strokeWidth = 1f)
            y += step
        }
    }
}

private fun DrawScope.drawCadEntity(
    e: CadEntity,
    color: Color,
    camera: Camera2DState,
    sz: IntSize,
    isSelected: Boolean,
    weightOverride: Float? = null
) {
    fun w2s(p: Vec2) = Offset(
        x = (p.x - camera.centerX) * camera.zoom + sz.width * 0.5f,
        y = sz.height * 0.5f - (p.y - camera.centerY) * camera.zoom
    )
    val sw = weightOverride ?: if (isSelected) max(3.6f, e.lineWeight + 1.8f) else max(1.6f, e.lineWeight)
    val dash = if (isSelected) PathEffect.dashPathEffect(floatArrayOf(12f, 6f)) else null

    when (e) {
        is CadEntity.Line -> drawLine(color, w2s(e.start), w2s(e.end), strokeWidth = sw, cap = StrokeCap.Round, pathEffect = dash)
        is CadEntity.Polyline -> {
            for (i in 0 until e.points.lastIndex) {
                drawLine(color, w2s(e.points[i]), w2s(e.points[i + 1]), strokeWidth = sw, cap = StrokeCap.Round, pathEffect = dash)
            }
            if (e.closed && e.points.size >= 3) {
                drawLine(color, w2s(e.points.last()), w2s(e.points.first()), strokeWidth = sw, cap = StrokeCap.Round, pathEffect = dash)
            }
        }
        is CadEntity.Circle -> {
            val c = w2s(e.center)
            val r = max(1f, e.radius * camera.zoom)
            drawCircle(color, r, c, style = Stroke(width = sw, pathEffect = dash))
        }
        is CadEntity.Arc -> {
            val c = w2s(e.center)
            val r = max(1f, e.radius * camera.zoom)
            drawArc(
                color = color,
                startAngle = -e.startAngleDeg,
                sweepAngle = -e.sweepAngleDeg,
                useCenter = false,
                topLeft = Offset(c.x - r, c.y - r),
                size = Size(r * 2f, r * 2f),
                style = Stroke(width = sw, pathEffect = dash)
            )
        }
        is CadEntity.TextAnnotation -> {
            val pxSize = (e.height * camera.zoom).coerceIn(10f, 54f)
            if (pxSize >= 9f) {
                val p = w2s(e.position)
                drawContext.canvas.nativeCanvas.drawText(
                    e.text, p.x, p.y,
                    AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                        this.color = (color.alpha * 255).toInt() shl 24 or
                            ((color.red * 255).toInt() shl 16) or
                            ((color.green * 255).toInt() shl 8) or
                            (color.blue * 255).toInt()
                        textSize = pxSize
                    }
                )
            }
        }
        is CadEntity.BlockInsert -> {
            val p = w2s(e.insertionPoint)
            drawRect(color, Offset(p.x - 8f, p.y - 8f), Size(16f, 16f), style = Stroke(sw))
        }
    }
}
