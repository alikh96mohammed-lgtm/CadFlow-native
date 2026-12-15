package com.cadflow.nativecad.presentation.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cadflow.nativecad.domain.model.*
import com.cadflow.nativecad.presentation.SideSheetType
import com.cadflow.nativecad.presentation.WorkspaceViewModel
import com.cadflow.nativecad.rendering.Cad2DViewport
import com.cadflow.nativecad.rendering.Cad3DGlSurface

@Composable
fun CadWorkspaceScreen(
    viewModel: WorkspaceViewModel,
    onRequestImportFile: (asDiff: Boolean) -> Unit,
    onRequestExportFile: (format: String) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        val isExpandedLayout = maxWidth >= 700.dp

        Row(modifier = Modifier.fillMaxSize()) {
            // Main Full-Bleed Hardware-Accelerated Viewport (2D 120Hz Canvas OR 3D OpenGL ES 3.0)
            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                if (state.is3DMode) {
                    val mesh = remember(state.document, state.document.layers) { viewModel.getOrBuild3DMesh() }
                    Cad3DGlSurface(
                        mesh = mesh,
                        orbit = state.orbit3D,
                        viewMode = state.viewMode3D,
                        projection = state.projection3D,
                        sunlightMode = state.sunlightMode,
                        onOrbitChange = viewModel::updateOrbit3D
                    )
                } else {
                    Cad2DViewport(
                        document = state.document,
                        camera = state.camera2D,
                        sunlightMode = state.sunlightMode,
                        showGrid = state.showGrid,
                        activeTool = state.activeTool,
                        snapModes = state.activeSnapModes,
                        selectedEntityId = state.selectedEntityId,
                        draftPoints = state.draftPoints,
                        markups = state.markups,
                        diffResult = state.diffResult,
                        unit = state.measureUnit,
                        onCameraChange = viewModel::updateCamera2D,
                        onViewportSize = viewModel::onViewportResized,
                        onTapWorld = viewModel::onCanvasTap
                    )
                }

                // Floating Top Engineering Chrome (Edge-to-Edge Safe)
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.90f),
                    tonalElevation = 4.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(start = 6.dp)) {
                            Text(
                                text = state.document.fileName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${state.document.format} • ${state.document.entities.size} entities • ${state.measureUnit.symbol}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { onRequestImportFile(false) }) {
                            Icon(Icons.Rounded.FileOpen, contentDescription = "Open File")
                        }
                        IconButton(onClick = viewModel::zoomToExtents) {
                            Icon(Icons.Rounded.CenterFocusStrong, contentDescription = "Zoom Fit")
                        }
                        IconButton(onClick = viewModel::toggle3DMode) {
                            Icon(
                                if (state.is3DMode) Icons.Rounded.GridOn else Icons.Rounded.ViewInAr,
                                contentDescription = "Toggle 2D/3D",
                                tint = if (state.is3DMode) MaterialTheme.colorScheme.primary else LocalContentColor.current
                            )
                        }
                        IconButton(onClick = viewModel::toggleSunlightMode) {
                            Icon(
                                if (state.sunlightMode) Icons.Rounded.WbSunny else Icons.Rounded.DarkMode,
                                contentDescription = "Field / Sunlight Mode",
                                tint = if (state.sunlightMode) Color(0xFFD97706) else LocalContentColor.current
                            )
                        }
                        IconButton(onClick = { viewModel.openSheet(SideSheetType.SEARCH) }) {
                            Icon(Icons.Rounded.Search, contentDescription = "Search")
                        }
                        IconButton(onClick = { viewModel.openSheet(SideSheetType.EXPORT) }) {
                            Icon(Icons.Rounded.IosShare, contentDescription = "Export")
                        }
                    }
                }

                // Live Readout / Revision Diff / Status Pill
                val bannerText = state.lastReadout ?: state.statusMessage
                AnimatedVisibility(
                    visible = bannerText != null || state.diffResult != null,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = 72.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = bannerText ?: "Diff Active (+${state.diffResult?.added?.size} / -${state.diffResult?.removed?.size})",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (state.diffResult != null) {
                                TextButton(
                                    onClick = viewModel::clearDiff,
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                ) {
                                    Text("Exit Diff", fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }

                // 3D Controls Strip (View Mode + Projection + Section Cut Slider)
                if (state.is3DMode) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(bottom = 84.dp, start = 12.dp, end = 12.dp),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                ViewMode3D.entries.forEach { vm ->
                                    FilterChip(
                                        selected = state.viewMode3D == vm,
                                        onClick = { viewModel.setViewMode3D(vm) },
                                        label = { Text(vm.label, fontSize = 11.sp) }
                                    )
                                }
                                FilterChip(
                                    selected = state.projection3D == CameraProjection.ORTHOGRAPHIC,
                                    onClick = viewModel::toggleProjection3D,
                                    label = { Text(state.projection3D.label, fontSize = 11.sp) }
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Section Z", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(64.dp))
                                Slider(
                                    value = state.orbit3D.sectionCutRatio,
                                    onValueChange = { viewModel.updateOrbit3D(state.orbit3D.copy(sectionCutRatio = it)) },
                                    valueRange = 0.05f..1.0f,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                // Precision Bottom Tool Dock (Edge-to-Edge Safe)
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 10.dp, vertical = 10.dp)
                        .fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f),
                    tonalElevation = 6.dp
                ) {
                    Row(
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ActiveTool.entries.forEach { tool ->
                            FilterChip(
                                selected = state.activeTool == tool,
                                onClick = { viewModel.setActiveTool(tool) },
                                label = { Text(tool.label, fontSize = 12.sp) }
                            )
                        }
                        AssistChip(
                            onClick = { viewModel.openSheet(SideSheetType.LAYERS_BLOCKS) },
                            label = { Text("Layers (${state.document.layers.size})", fontSize = 12.sp) },
                            leadingIcon = { Icon(Icons.Rounded.Layers, null, Modifier.size(16.dp)) }
                        )
                        AssistChip(
                            onClick = { viewModel.openSheet(SideSheetType.INSPECTOR) },
                            label = { Text("Inspector", fontSize = 12.sp) },
                            leadingIcon = { Icon(Icons.Rounded.Tune, null, Modifier.size(16.dp)) }
                        )
                        AssistChip(
                            onClick = { viewModel.runInstantDemoDiff() },
                            label = { Text("Diff", fontSize = 12.sp) },
                            leadingIcon = { Icon(Icons.Rounded.Compare, null, Modifier.size(16.dp)) }
                        )
                        AssistChip(
                            onClick = { viewModel.openSheet(SideSheetType.VAULT) },
                            label = { Text("Vault", fontSize = 12.sp) },
                            leadingIcon = { Icon(Icons.Rounded.Folder, null, Modifier.size(16.dp)) }
                        )
                    }
                }

                if (state.isLoading) {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }

                // Compact Phone Sheet Overlay
                if (!isExpandedLayout && state.activeSheet != SideSheetType.NONE) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .heightIn(max = 420.dp)
                            .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        tonalElevation = 10.dp
                    ) {
                        WorkspaceSidePanelContent(
                            state = state,
                            viewModel = viewModel,
                            onRequestCompareFile = { onRequestImportFile(true) },
                            onRequestExportFile = onRequestExportFile
                        )
                    }
                }
            }

            // Adaptive Tablet / Foldable Persistent Side Panel
            if (isExpandedLayout && state.activeSheet != SideSheetType.NONE) {
                Surface(
                    modifier = Modifier
                        .width(340.dp)
                        .fillMaxHeight(),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 4.dp
                ) {
                    WorkspaceSidePanelContent(
                        state = state,
                        viewModel = viewModel,
                        onRequestCompareFile = { onRequestImportFile(true) },
                        onRequestExportFile = onRequestExportFile
                    )
                }
            }
        }
    }
}
