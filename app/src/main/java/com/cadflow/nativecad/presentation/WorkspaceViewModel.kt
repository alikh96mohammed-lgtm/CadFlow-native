package com.cadflow.nativecad.presentation

import android.app.Application
import android.net.Uri
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cadflow.nativecad.data.vault.LocalVaultRepository
import com.cadflow.nativecad.domain.engine.*
import com.cadflow.nativecad.domain.model.*
import com.cadflow.nativecad.rendering.Camera2DState
import com.cadflow.nativecad.rendering.Orbit3DState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.min

enum class SideSheetType { NONE, LAYERS_BLOCKS, INSPECTOR, SEARCH, VAULT, EXPORT }

data class WorkspaceUiState(
    val document: CadDocument,
    val camera2D: Camera2DState = Camera2DState(),
    val orbit3D: Orbit3DState = Orbit3DState(),
    val is3DMode: Boolean = false,
    val viewMode3D: ViewMode3D = ViewMode3D.SHADED,
    val projection3D: CameraProjection = CameraProjection.PERSPECTIVE,
    val sunlightMode: Boolean = false,
    val showGrid: Boolean = true,
    val activeTool: ActiveTool = ActiveTool.SELECT,
    val activeSnapModes: Set<SnapMode> = setOf(SnapMode.ENDPOINT, SnapMode.MIDPOINT, SnapMode.CENTER, SnapMode.INTERSECTION),
    val measureUnit: MeasureUnit = MeasureUnit.M,
    val selectedEntityId: String? = null,
    val draftPoints: List<Vec2> = emptyList(),
    val lastReadout: String? = null,
    val markups: List<MarkupItem> = emptyList(),
    val diffResult: CadDiffResult? = null,
    val activeSheet: SideSheetType = SideSheetType.NONE,
    val searchQuery: String = "",
    val vaultProjects: List<VaultProject> = emptyList(),
    val isLoading: Boolean = false,
    val statusMessage: String? = null
)

class WorkspaceViewModel(application: Application) : AndroidViewModel(application) {

    private val vaultRepo = LocalVaultRepository(application)
    private var viewportSize = IntSize(1080, 1920)
    private var cachedMesh3D: Mesh3DData? = null

    private val _uiState = MutableStateFlow(
        WorkspaceUiState(
            document = buildSampleEngineeringDoc(),
            vaultProjects = vaultRepo.loadProjects()
        )
    )
    val uiState: StateFlow<WorkspaceUiState> = _uiState.asStateFlow()

    fun onViewportResized(size: IntSize) {
        val first = viewportSize.width == 1080 && viewportSize.height == 1920
        viewportSize = size
        if (first && size.width > 100) zoomToExtents()
    }

    fun updateCamera2D(cam: Camera2DState) = _uiState.update { it.copy(camera2D = cam) }
    fun updateOrbit3D(orbit: Orbit3DState) = _uiState.update { it.copy(orbit3D = orbit) }
    fun toggle3DMode() = _uiState.update { it.copy(is3DMode = !it.is3DMode) }
    fun setViewMode3D(mode: ViewMode3D) = _uiState.update { it.copy(viewMode3D = mode) }
    fun toggleProjection3D() = _uiState.update {
        it.copy(projection3D = if (it.projection3D == CameraProjection.PERSPECTIVE) CameraProjection.ORTHOGRAPHIC else CameraProjection.PERSPECTIVE)
    }
    fun toggleSunlightMode() = _uiState.update { it.copy(sunlightMode = !it.sunlightMode) }
    fun setActiveTool(tool: ActiveTool) = _uiState.update { it.copy(activeTool = tool, draftPoints = emptyList(), lastReadout = null) }
    fun setMeasureUnit(unit: MeasureUnit) = _uiState.update { it.copy(measureUnit = unit) }
    fun openSheet(sheet: SideSheetType) = _uiState.update { it.copy(activeSheet = if (it.activeSheet == sheet) SideSheetType.NONE else sheet) }
    fun updateSearchQuery(q: String) = _uiState.update { it.copy(searchQuery = q) }
    fun clearStatus() = _uiState.update { it.copy(statusMessage = null) }
    fun clearDiff() = _uiState.update { it.copy(diffResult = null) }

    fun toggleSnapMode(mode: SnapMode) = _uiState.update { s ->
        val next = if (mode in s.activeSnapModes) s.activeSnapModes - mode else s.activeSnapModes + mode
        s.copy(activeSnapModes = next)
    }

    fun getOrBuild3DMesh(): Mesh3DData {
        val doc = _uiState.value.document
        cachedMesh3D?.let { if (it.name == doc.fileName) return it }
        return Mesh3DParser.extrudeCadDocument(doc).also { cachedMesh3D = it }
    }

    fun zoomToExtents() {
        val doc = _uiState.value.document
        val bb = CadGeometryEngine.computeSafeBounds(doc)
        val z = min((viewportSize.width * 0.78f) / bb.width, (viewportSize.height * 0.68f) / bb.height)
            .coerceIn(1e-6f, 1e6f)
        _uiState.update { it.copy(camera2D = Camera2DState(bb.center.x, bb.center.y, z)) }
    }

    fun jumpToEntity(entity: CadEntity) {
        val bb = entity.bounds()
        val z = min((viewportSize.width * 0.45f) / bb.width, (viewportSize.height * 0.45f) / bb.height)
            .coerceIn(1e-4f, 1e4f)
        _uiState.update {
            it.copy(
                is3DMode = false,
                selectedEntityId = entity.id,
                camera2D = Camera2DState(bb.center.x, bb.center.y, z),
                activeSheet = SideSheetType.NONE
            )
        }
    }

    fun openFileUri(uri: Uri, asRevisionCompare: Boolean = false) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, statusMessage = null) }
            val result = CadFileLoader.loadFromUri(getApplication(), uri)
            result.onSuccess { loaded ->
                if (asRevisionCompare) {
                    val diff = withContext(Dispatchers.Default) { CadDiffEngine.compare(_uiState.value.document, loaded) }
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            diffResult = diff,
                            statusMessage = "Diff: +${diff.added.size} added, -${diff.removed.size} removed"
                        )
                    }
                } else {
                    cachedMesh3D = loaded.mesh3D
                    val updatedVault = vaultRepo.upsertProject(
                        VaultProject(
                            id = loaded.id,
                            name = loaded.fileName,
                            folder = loaded.format,
                            uriString = uri.toString(),
                            format = loaded.format,
                            pinned = false,
                            lastOpenedMillis = System.currentTimeMillis(),
                            entityCount = loaded.entities.size
                        )
                    )
                    _uiState.update {
                        it.copy(
                            document = loaded,
                            is3DMode = loaded.mesh3D != null,
                            selectedEntityId = null,
                            draftPoints = emptyList(),
                            diffResult = null,
                            vaultProjects = updatedVault,
                            isLoading = false,
                            statusMessage = "Loaded ${loaded.fileName} (${loaded.entities.size} entities)"
                        )
                    }
                    zoomToExtents()
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, statusMessage = err.message ?: "Failed to open file") }
            }
        }
    }

    fun runInstantDemoDiff() {
        val base = _uiState.value.document
        val modified = base.copy(
            fileName = "${base.fileName.substringBeforeLast('.')}_REV2.dxf",
            entities = base.entities.dropLast(1) + CadEntity.Line(
                id = UUID.randomUUID().toString(),
                layer = "A-WALL",
                colorArgb = 0xFF22C55EL,
                start = Vec2(6f, 0f),
                end = Vec2(6f, 5.5f)
            )
        )
        val diff = CadDiffEngine.compare(base, modified)
        _uiState.update {
            it.copy(
                diffResult = diff,
                statusMessage = "Revision Diff active: +${diff.added.size} added, -${diff.removed.size} removed"
            )
        }
    }

    fun onCanvasTap(worldPt: Vec2, snap: SnapResult?) {
        val s = _uiState.value
        val visible = s.document.layers.filter { it.visible }.map { it.name }.toSet()
        when (s.activeTool) {
            ActiveTool.SELECT -> {
                val hit = CadGeometryEngine.hitTestEntity(worldPt, s.document.entities, visible, 24f / s.camera2D.zoom)
                _uiState.update {
                    it.copy(
                        selectedEntityId = hit?.id,
                        activeSheet = if (hit != null) SideSheetType.INSPECTOR else it.activeSheet
                    )
                }
            }
            ActiveTool.MEASURE_DISTANCE -> {
                val pts = if (s.draftPoints.size >= 2) listOf(worldPt) else s.draftPoints + worldPt
                val readout = if (pts.size == 2) "Distance: ${s.measureUnit.formatLength(pts[0].distanceTo(pts[1]))}" else "Pick second point"
                _uiState.update { it.copy(draftPoints = pts, lastReadout = readout) }
            }
            ActiveTool.MEASURE_AREA -> {
                val pts = s.draftPoints + worldPt
                val readout = if (pts.size >= 3) "Area: ${s.measureUnit.formatArea(CadGeometryEngine.polygonArea(pts))}" else "Pick ${3 - pts.size} more point(s)"
                _uiState.update { it.copy(draftPoints = pts, lastReadout = readout) }
            }
            ActiveTool.MEASURE_ANGLE -> {
                val pts = if (s.draftPoints.size >= 3) listOf(worldPt) else s.draftPoints + worldPt
                val readout = if (pts.size == 3) "Angle: %.2f°".format(CadGeometryEngine.angleDegrees(pts[0], pts[1], pts[2])) else "Pick ${3 - pts.size} more point(s)"
                _uiState.update { it.copy(draftPoints = pts, lastReadout = readout) }
            }
            ActiveTool.MARKUP_CALLOUT -> {
                val m = MarkupItem.Callout(
                    id = UUID.randomUUID().toString(),
                    anchor = worldPt,
                    labelPos = Vec2(worldPt.x + 1.2f, worldPt.y + 1.0f),
                    note = "CHK #${s.markups.size + 1}"
                )
                _uiState.update { it.copy(markups = it.markups + m, statusMessage = "Callout added to markup layer") }
            }
            ActiveTool.MARKUP_REVCLOUD -> {
                val pts = s.draftPoints + worldPt
                if (pts.size == 2) {
                    val cloud = MarkupItem.RevCloud(
                        id = UUID.randomUUID().toString(),
                        min = Vec2(min(pts[0].x, pts[1].x), min(pts[0].y, pts[1].y)),
                        max = Vec2(maxOf(pts[0].x, pts[1].x), maxOf(pts[0].y, pts[1].y))
                    )
                    _uiState.update { it.copy(draftPoints = emptyList(), markups = it.markups + cloud, statusMessage = "Revision cloud added") }
                } else {
                    _uiState.update { it.copy(draftPoints = pts, lastReadout = "Pick opposite corner for RevCloud") }
                }
            }
            ActiveTool.MARKUP_PIN -> {
                val pin = MarkupItem.PinNote(UUID.randomUUID().toString(), position = worldPt, title = "Field Pin #${s.markups.size + 1}")
                _uiState.update { it.copy(markups = it.markups + pin, statusMessage = "Field pin placed") }
            }
        }
    }

    fun toggleLayerVisibility(name: String) = _uiState.update { s ->
        cachedMesh3D = null
        s.copy(document = s.document.copy(layers = s.document.layers.map { if (it.name == name) it.copy(visible = !it.visible) else it }))
    }

    fun toggleLayerLock(name: String) = _uiState.update { s ->
        s.copy(document = s.document.copy(layers = s.document.layers.map { if (it.name == name) it.copy(locked = !it.locked) else it }))
    }

    fun isolateLayer(name: String) = _uiState.update { s ->
        cachedMesh3D = null
        s.copy(document = s.document.copy(layers = s.document.layers.map { it.copy(visible = it.name == name) }))
    }

    fun showAllLayers() = _uiState.update { s ->
        cachedMesh3D = null
        s.copy(document = s.document.copy(layers = s.document.layers.map { it.copy(visible = true) }))
    }

    fun toggleVaultPin(id: String) = _uiState.update { it.copy(vaultProjects = vaultRepo.togglePin(id)) }
    fun deleteVaultProject(id: String) = _uiState.update { it.copy(vaultProjects = vaultRepo.deleteProject(id)) }

    suspend fun buildExportBytes(format: String): Pair<String, ByteArray> = withContext(Dispatchers.Default) {
        val s = _uiState.value
        val stem = s.document.fileName.substringBeforeLast('.')
        when (format) {
            "PNG" -> "${stem}_snapshot.png" to CadExporter.exportPngBytes(s.document, s.markups, s.sunlightMode)
            "PDF" -> "${stem}_sheet.pdf" to CadExporter.exportPdfBytes(s.document, s.markups)
            else -> "${stem}_export.dxf" to CadExporter.exportDxfString(s.document, s.markups).toByteArray(Charsets.UTF_8)
        }
    }

    private fun buildSampleEngineeringDoc(): CadDocument {
        val layers = listOf(
            CadLayer("A-WALL", 0xFF38BDF8L, true, false, 2.4f),
            CadLayer("A-DOOR", 0xFFFB923CL, true, false, 1.6f),
            CadLayer("M-EQUIP", 0xFFA78BFAL, true, false, 1.8f),
            CadLayer("A-ANNO", 0xFF4ADE80L, true, false, 1.2f)
        )
        val entities = listOf(
            CadEntity.Polyline("w1", "A-WALL", points = listOf(Vec2(0f, 0f), Vec2(12f, 0f), Vec2(12f, 8f), Vec2(0f, 8f)), closed = true, extrusionHeight = 3.2f),
            CadEntity.Line("w2", "A-WALL", start = Vec2(5f, 0f), end = Vec2(5f, 8f), extrusionHeight = 3.0f),
            CadEntity.Line("w3", "A-WALL", start = Vec2(5f, 4f), end = Vec2(12f, 4f), extrusionHeight = 3.0f),
            CadEntity.Arc("d1", "A-DOOR", center = Vec2(5f, 1.2f), radius = 0.9f, startAngleDeg = 0f, sweepAngleDeg = 90f),
            CadEntity.Circle("eq1", "M-EQUIP", center = Vec2(8.5f, 6f), radius = 1.1f, extrusionHeight = 1.8f),
            CadEntity.Polyline("eq2", "M-EQUIP", points = listOf(Vec2(1.2f, 5.2f), Vec2(3.8f, 5.2f), Vec2(3.8f, 7.0f), Vec2(1.2f, 7.0f)), closed = true, extrusionHeight = 1.2f),
            CadEntity.TextAnnotation("t1", "A-ANNO", position = Vec2(1.1f, 3.6f), text = "DIAGNOSTIC BAY 01", height = 0.42f),
            CadEntity.TextAnnotation("t2", "A-ANNO", position = Vec2(6.4f, 6.0f), text = "ANALYZER UNIT", height = 0.38f),
            CadEntity.TextAnnotation("t3", "A-ANNO", position = Vec2(6.8f, 1.8f), text = "CONTROL ROOM", height = 0.42f)
        )
        return CadDocument(
            id = "workspace_default",
            fileName = "Clinical_Bay_Layout.dxf",
            format = "DXF",
            layers = layers,
            entities = entities,
            metadata = mapOf("Units" to "Meters (m)", "Standard" to "ISO-128", "Renderer" to "120Hz Native / GLES 3.0")
        )
    }
}
