package com.cadflow.nativecad

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.cadflow.nativecad.presentation.WorkspaceViewModel
import com.cadflow.nativecad.presentation.theme.CadFlowTheme
import com.cadflow.nativecad.presentation.ui.CadWorkspaceScreen
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val viewModel: WorkspaceViewModel by viewModels()
    private var pendingImportAsDiff = false
    private var pendingExportBytes: ByteArray = ByteArray(0)

    private val openDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let {
            runCatching {
                contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            viewModel.openFileUri(it, asRevisionCompare = pendingImportAsDiff)
        }
    }

    private val createDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("*/*")
    ) { uri: Uri? ->
        uri?.let { target ->
            contentResolver.openOutputStream(target)?.use { it.write(pendingExportBytes) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // True Edge-to-Edge with transparent system bars
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }

        // Negotiate 120Hz highest available display refresh rate on flagship devices
        requestMaxRefreshRate()

        if (intent?.action == Intent.ACTION_VIEW) {
            intent.data?.let { viewModel.openFileUri(it) }
        }

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            CadFlowTheme(sunlightMode = uiState.sunlightMode) {
                CadWorkspaceScreen(
                    viewModel = viewModel,
                    onRequestImportFile = { asDiff ->
                        pendingImportAsDiff = asDiff
                        openDocumentLauncher.launch(arrayOf("*/*"))
                    },
                    onRequestExportFile = { format ->
                        lifecycleScope.launch {
                            val (fileName, bytes) = viewModel.buildExportBytes(format)
                            pendingExportBytes = bytes
                            createDocumentLauncher.launch(fileName)
                        }
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_VIEW) {
            intent.data?.let { viewModel.openFileUri(it) }
        }
    }

    private fun requestMaxRefreshRate() {
        val currentDisplay = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) display else null
        val bestMode = currentDisplay?.supportedModes?.maxByOrNull { it.refreshRate } ?: return
        val lp = window.attributes
        lp.preferredDisplayModeId = bestMode.modeId
        window.attributes = lp
    }
}
