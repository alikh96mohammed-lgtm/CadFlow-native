package com.cadflow.nativecad.domain.model

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

data class Vec2(val x: Float, val y: Float) {
    fun distanceTo(other: Vec2): Float = hypot(other.x - x, other.y - y)
    fun midpoint(other: Vec2): Vec2 = Vec2((x + other.x) * 0.5f, (y + other.y) * 0.5f)
}

data class Vec3(val x: Float, val y: Float, val z: Float)

data class BoundingBox2D(
    val minX: Float,
    val minY: Float,
    val maxX: Float,
    val maxY: Float
) {
    val width: Float get() = max(1e-4f, maxX - minX)
    val height: Float get() = max(1e-4f, maxY - minY)
    val center: Vec2 get() = Vec2((minX + maxX) * 0.5f, (minY + maxY) * 0.5f)

    fun intersects(other: BoundingBox2D): Boolean =
        maxX >= other.minX && minX <= other.maxX && maxY >= other.minY && minY <= other.maxY

    fun contains(p: Vec2, pad: Float = 0f): Boolean =
        p.x in (minX - pad)..(maxX + pad) && p.y in (minY - pad)..(maxY + pad)
}

data class CadLayer(
    val name: String,
    val colorArgb: Long = 0xFFF1F5F9,
    val visible: Boolean = true,
    val locked: Boolean = false,
    val lineWeight: Float = 1.6f
)

data class CadBlock(
    val name: String,
    val basePoint: Vec2 = Vec2(0f, 0f),
    val entities: List<CadEntity> = emptyList()
)

sealed class CadEntity {
    abstract val id: String
    abstract val layer: String
    abstract val colorArgb: Long? // null => BYLAYER
    abstract val lineWeight: Float
    abstract val elevationZ: Float
    abstract val extrusionHeight: Float
    abstract fun bounds(): BoundingBox2D
    abstract fun typeLabel(): String

    data class Line(
        override val id: String,
        override val layer: String,
        override val colorArgb: Long? = null,
        override val lineWeight: Float = 1.6f,
        override val elevationZ: Float = 0f,
        override val extrusionHeight: Float = 2.8f,
        val start: Vec2,
        val end: Vec2
    ) : CadEntity() {
        override fun bounds() = BoundingBox2D(
            min(start.x, end.x), min(start.y, end.y),
            max(start.x, end.x), max(start.y, end.y)
        )
        override fun typeLabel() = "LINE"
        fun length(): Float = start.distanceTo(end)
    }

    data class Polyline(
        override val id: String,
        override val layer: String,
        override val colorArgb: Long? = null,
        override val lineWeight: Float = 1.6f,
        override val elevationZ: Float = 0f,
        override val extrusionHeight: Float = 2.8f,
        val points: List<Vec2>,
        val closed: Boolean = false
    ) : CadEntity() {
        override fun bounds(): BoundingBox2D {
            var minX = Float.POSITIVE_INFINITY
            var minY = Float.POSITIVE_INFINITY
            var maxX = Float.NEGATIVE_INFINITY
            var maxY = Float.NEGATIVE_INFINITY
            for (p in points) {
                if (p.x < minX) minX = p.x
                if (p.y < minY) minY = p.y
                if (p.x > maxX) maxX = p.x
                if (p.y > maxY) maxY = p.y
            }
            return if (minX.isFinite()) BoundingBox2D(minX, minY, maxX, maxY)
            else BoundingBox2D(0f, 0f, 1f, 1f)
        }
        override fun typeLabel() = if (closed) "LWPOLYLINE (Closed)" else "LWPOLYLINE"
        fun perimeter(): Float {
            if (points.size < 2) return 0f
            var total = 0f
            for (i in 0 until points.lastIndex) total += points[i].distanceTo(points[i + 1])
            if (closed) total += points.last().distanceTo(points.first())
            return total
        }
        fun area(): Float {
            if (!closed || points.size < 3) return 0f
            var sum = 0f
            for (i in points.indices) {
                val p1 = points[i]
                val p2 = points[(i + 1) % points.size]
                sum += (p1.x * p2.y - p2.x * p1.y)
            }
            return abs(sum) * 0.5f
        }
    }

    data class Circle(
        override val id: String,
        override val layer: String,
        override val colorArgb: Long? = null,
        override val lineWeight: Float = 1.6f,
        override val elevationZ: Float = 0f,
        override val extrusionHeight: Float = 2.8f,
        val center: Vec2,
        val radius: Float
    ) : CadEntity() {
        override fun bounds() = BoundingBox2D(
            center.x - radius, center.y - radius,
            center.x + radius, center.y + radius
        )
        override fun typeLabel() = "CIRCLE"
    }

    data class Arc(
        override val id: String,
        override val layer: String,
        override val colorArgb: Long? = null,
        override val lineWeight: Float = 1.6f,
        override val elevationZ: Float = 0f,
        override val extrusionHeight: Float = 0f,
        val center: Vec2,
        val radius: Float,
        val startAngleDeg: Float,
        val sweepAngleDeg: Float
    ) : CadEntity() {
        override fun bounds() = BoundingBox2D(
            center.x - radius, center.y - radius,
            center.x + radius, center.y + radius
        )
        override fun typeLabel() = "ARC"
    }

    data class TextAnnotation(
        override val id: String,
        override val layer: String,
        override val colorArgb: Long? = null,
        override val lineWeight: Float = 1.2f,
        override val elevationZ: Float = 0f,
        override val extrusionHeight: Float = 0f,
        val position: Vec2,
        val text: String,
        val height: Float = 0.45f
    ) : CadEntity() {
        override fun bounds(): BoundingBox2D {
            val w = max(height, text.length * height * 0.55f)
            return BoundingBox2D(position.x, position.y - height * 0.3f, position.x + w, position.y + height)
        }
        override fun typeLabel() = "MTEXT"
    }

    data class BlockInsert(
        override val id: String,
        override val layer: String,
        override val colorArgb: Long? = null,
        override val lineWeight: Float = 1.4f,
        override val elevationZ: Float = 0f,
        override val extrusionHeight: Float = 0f,
        val blockName: String,
        val insertionPoint: Vec2,
        val scaleX: Float = 1f,
        val scaleY: Float = 1f,
        val rotationDeg: Float = 0f,
        val attributes: Map<String, String> = emptyMap()
    ) : CadEntity() {
        override fun bounds() = BoundingBox2D(
            insertionPoint.x - 0.5f, insertionPoint.y - 0.5f,
            insertionPoint.x + 0.5f, insertionPoint.y + 0.5f
        )
        override fun typeLabel() = "INSERT ($blockName)"
    }
}

data class Mesh3DData(
    val name: String,
    val vertices: FloatArray, // interleaved x, y, z per triangle vertex
    val normals: FloatArray,  // interleaved nx, ny, nz per triangle vertex
    val triangleCount: Int,
    val center: Vec3,
    val radius: Float
)

data class CadDocument(
    val id: String,
    val fileName: String,
    val format: String,
    val layers: List<CadLayer>,
    val blocks: List<CadBlock> = emptyList(),
    val entities: List<CadEntity>,
    val mesh3D: Mesh3DData? = null,
    val metadata: Map<String, String> = emptyMap()
)

enum class DiffStatus { ADDED, REMOVED, MODIFIED, UNCHANGED }

data class CadDiffResult(
    val baseName: String,
    val compareName: String,
    val added: List<CadEntity>,
    val removed: List<CadEntity>,
    val unchanged: List<CadEntity>
)

sealed class MarkupItem {
    abstract val id: String
    abstract val colorArgb: Long

    data class Callout(
        override val id: String,
        override val colorArgb: Long = 0xFFEF4444,
        val anchor: Vec2,
        val labelPos: Vec2,
        val note: String
    ) : MarkupItem()

    data class RevCloud(
        override val id: String,
        override val colorArgb: Long = 0xFFF97316,
        val min: Vec2,
        val max: Vec2
    ) : MarkupItem()

    data class PinNote(
        override val id: String,
        override val colorArgb: Long = 0xFF2DD4BF,
        val position: Vec2,
        val title: String
    ) : MarkupItem()
}

enum class SnapMode(val label: String) {
    ENDPOINT("Endpoint"),
    MIDPOINT("Midpoint"),
    CENTER("Center"),
    INTERSECTION("Intersection"),
    NODE("Node"),
    NEAREST("Nearest")
}

data class SnapResult(val point: Vec2, val mode: SnapMode)

enum class MeasureUnit(val symbol: String, val fromMeters: Float, val decimals: Int) {
    MM("mm", 1000f, 0),
    CM("cm", 100f, 1),
    M("m", 1f, 3),
    IN("in", 39.3701f, 2),
    FT("ft", 3.28084f, 2);

    fun formatLength(meters: Float): String = "%.${decimals}f %s".format(meters * fromMeters, symbol)
    fun formatArea(sqMeters: Float): String = "%.${decimals}f %s²".format(sqMeters * fromMeters * fromMeters, symbol)
}

enum class ActiveTool(val label: String) {
    SELECT("Select"),
    MEASURE_DISTANCE("Distance"),
    MEASURE_AREA("Area"),
    MEASURE_ANGLE("Angle"),
    MARKUP_CALLOUT("Callout"),
    MARKUP_REVCLOUD("RevCloud"),
    MARKUP_PIN("Field Pin")
}

enum class ViewMode3D(val label: String) {
    SHADED("Shaded"),
    WIREFRAME("Wireframe"),
    XRAY("X-Ray")
}

enum class CameraProjection(val label: String) {
    PERSPECTIVE("Persp"),
    ORTHOGRAPHIC("Ortho")
}

data class VaultProject(
    val id: String,
    val name: String,
    val folder: String,
    val uriString: String?,
    val format: String,
    val pinned: Boolean,
    val lastOpenedMillis: Long,
    val entityCount: Int
)
