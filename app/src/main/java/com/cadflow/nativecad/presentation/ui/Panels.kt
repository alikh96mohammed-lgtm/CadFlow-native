package com.cadflow.nativecad.presentation.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cadflow.nativecad.domain.model.*
import com.cadflow.nativecad.presentation.SideSheetType
import com.cadflow.nativecad.presentation.WorkspaceUiState
import com.cadflow.nativecad.presentation.WorkspaceViewModel

@Composable
fun WorkspaceSidePanelContent(
    state: WorkspaceUiState,
    viewModel: WorkspaceViewModel,
    onRequestCompareFile: () -> Unit,
    onRequestExportFile: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = when (state.activeSheet) {
                    SideSheetType.LAYERS_BLOCKS -> "Smart Layer & Block Manager"
                    SideSheetType.INSPECTOR -> "Smart Inspector & OSNAP"
                    SideSheetType.SEARCH -> "Search & Jump to Entity"
                    SideSheetType.VAULT -> "Offline Local Vault"
                    SideSheetType.EXPORT -> "Instant Team Export & Diff"
                    SideSheetType.NONE -> ""
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            IconButton(onClick = { viewModel.openSheet(SideSheetType.NONE) }) {
                Icon(Icons.Rounded.Close, contentDescription = "Close")
            }
        }
        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

        when (state.activeSheet) {
            SideSheetType.LAYERS_BLOCKS -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                    FilledTonalButton(onClick = viewModel::showAllLayers) { Text("All On") }
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(state.document.layers) { layer ->
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainer
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(Modifier.size(12.dp).background(Color(layer.colorArgb), CircleShape))
                                Spacer(Modifier.width(10.dp))
                                Text(layer.name, modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
                                IconButton(onClick = { viewModel.isolateLayer(layer.name) }) {
                                    Icon(Icons.Rounded.FilterCenterFocus, contentDescription = "Isolate", modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { viewModel.toggleLayerLock(layer.name) }) {
                                    Icon(if (layer.locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen, null, modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { viewModel.toggleLayerVisibility(layer.name) }) {
                                    Icon(if (layer.visible) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff, null, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }

            SideSheetType.INSPECTOR -> {
                val sel = state.document.entities.firstOrNull { it.id == state.selectedEntityId }
                if (sel != null) {
                    Text("Selected: ${sel.typeLabel()}", fontWeight = FontWeight.Bold)
                    Text("Layer: ${sel.layer}", style = MaterialTheme.typography.bodySmall)
                    if (sel is CadEntity.Line) Text("Length: ${state.measureUnit.formatLength(sel.length())}", color = MaterialTheme.colorScheme.primary)
                    if (sel is CadEntity.Polyline) {
                        Text("Perimeter: ${state.measureUnit.formatLength(sel.perimeter())}", color = MaterialTheme.colorScheme.primary)
                        if (sel.closed) Text("Area: ${state.measureUnit.formatArea(sel.area())}", color = MaterialTheme.colorScheme.primary)
                    }
                    if (sel is CadEntity.Circle) Text("Radius: ${state.measureUnit.formatLength(sel.radius)}", color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(10.dp))
                } else {
                    Text("Tap any CAD entity to inspect properties.", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(10.dp))
                }

                Text("Measurement Units", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                    MeasureUnit.entries.forEach { u ->
                        FilterChip(selected = state.measureUnit == u, onClick = { viewModel.setMeasureUnit(u) }, label = { Text(u.symbol, fontSize = 11.sp) })
                    }
                }

                Text("Object Snap (OSNAP)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Column {
                    SnapMode.entries.chunked(3).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { mode ->
                                FilterChip(
                                    selected = mode in state.activeSnapModes,
                                    onClick = { viewModel.toggleSnapMode(mode) },
                                    label = { Text(mode.label, fontSize = 11.sp) }
                                )
                            }
                        }
                    }
                }
            }

            SideSheetType.SEARCH -> {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = viewModel::updateSearchQuery,
                    placeholder = { Text("Search text, layers, or blocks...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                val q = state.searchQuery.trim().lowercase()
                val matches = state.document.entities.filter { e ->
                    q.isEmpty() ||
                        e.layer.lowercase().contains(q) ||
                        (e is CadEntity.TextAnnotation && e.text.lowercase().contains(q)) ||
                        (e is CadEntity.BlockInsert && e.blockName.lowercase().contains(q))
                }.take(40)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(matches) { ent ->
                        val title = when (ent) {
                            is CadEntity.TextAnnotation -> ent.text
                            is CadEntity.BlockInsert -> "Block: ${ent.blockName}"
                            else -> "${ent.typeLabel()} (${ent.layer})"
                        }
                        ListItem(
                            headlineContent = { Text(title, maxLines = 1) },
                            supportingContent = { Text("Layer: ${ent.layer}") },
                            trailingIcon = { Icon(Icons.Rounded.MyLocation, null) },
                            modifier = Modifier.clickable { viewModel.jumpToEntity(ent) }
                        )
                    }
                }
            }

            SideSheetType.VAULT -> {
                if (state.vaultProjects.isEmpty()) {
                    Text("No local vault files yet. Open any DXF/OBJ/STL file via SAF to index it offline.", style = MaterialTheme.typography.bodySmall)
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(state.vaultProjects) { proj ->
                            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(proj.name, fontWeight = FontWeight.SemiBold)
                                        Text("${proj.folder} • ${proj.entityCount} entities", style = MaterialTheme.typography.labelSmall)
                                    }
                                    IconButton(onClick = { viewModel.toggleVaultPin(proj.id) }) {
                                        Icon(if (proj.pinned) Icons.Rounded.PushPin else Icons.Rounded.OutlinedFlag, null)
                                    }
                                    IconButton(onClick = { viewModel.deleteVaultProject(proj.id) }) {
                                        Icon(Icons.Rounded.DeleteOutline, null)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            SideSheetType.EXPORT -> {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onRequestExportFile("PDF") }, modifier = Modifier.fillMaxWidth()) {
                        Text("Export A4 Print Sheet (PDF)")
                    }
                    Button(onClick = { onRequestExportFile("PNG") }, modifier = Modifier.fillMaxWidth()) {
                        Text("Export High-Res Snapshot (PNG)")
                    }
                    FilledTonalButton(onClick = { onRequestExportFile("DXF") }, modifier = Modifier.fillMaxWidth()) {
                        Text("Export CAD + Markup Layer (DXF)")
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    OutlinedButton(onClick = onRequestCompareFile, modifier = Modifier.fillMaxWidth()) {
                        Text("Compare With Revised Drawing (SAF)")
                    }
                }
            }
            SideSheetType.NONE -> Unit
        }
    }
}
