package com.infogiant.notemanager

import android.app.Activity
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.infogiant.notemanager.data.local.DocumentEntity
import com.infogiant.notemanager.data.local.NoteEntity
import com.infogiant.notemanager.scanner.SmartDocumentScanner
import com.infogiant.notemanager.ui.WorkspaceViewModel
import com.infogiant.notemanager.ui.editor.RichNoteEditorScreen
import com.infogiant.notemanager.ui.pdf.PdfToolId
import com.infogiant.notemanager.ui.pdf.PdfToolsHubScreen
import com.infogiant.notemanager.ui.settings.SettingsScreen
import com.infogiant.notemanager.ui.splash.SplashScreen
import com.infogiant.notemanager.ui.theme.NoteManagerTheme
import com.infogiant.notemanager.ui.workspace.WorkspaceScreen
import kotlinx.coroutines.delay

enum class AppRoute {
    SPLASH, WORKSPACE, EDITOR, PDF_TOOLS, SETTINGS
}

class MainActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val vm: WorkspaceViewModel = viewModel()
            DisposableEffect(vm) {
                lifecycle.addObserver(vm.biometricManager)
                onDispose { lifecycle.removeObserver(vm.biometricManager) }
            }

            val selectedColor by vm.selectedTheme.collectAsState()
            val darkMode by vm.darkMode.collectAsState()
            val biometricEnabled by vm.biometricEnabled.collectAsState()
            val autoLockBg by vm.autoLockOnBackground.collectAsState()
            val statusBanner by vm.statusBanner.collectAsState()

            var currentRoute by remember { mutableStateOf(AppRoute.SPLASH) }
            var editingNote by remember { mutableStateOf<NoteEntity?>(null) }
            var selectedPdfTool by remember { mutableStateOf<PdfToolId?>(null) }
            var selectedPdfDoc by remember { mutableStateOf<DocumentEntity?>(null) }
            var pendingScanTargetNoteId by remember { mutableStateOf<String?>(null) }

            val snackbarHostState = remember { SnackbarHostState() }

            LaunchedEffect(statusBanner) {
                statusBanner?.let {
                    snackbarHostState.showSnackbar(it)
                    vm.clearBanner()
                }
            }

            // Single clean Splash Screen (1.1s) — no double Android 12 splash!
            LaunchedEffect(Unit) {
                delay(1100)
                if (currentRoute == AppRoute.SPLASH) {
                    currentRoute = AppRoute.WORKSPACE
                }
            }

            val scannerLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartIntentSenderForResult()
            ) { result ->
                if (result.resultCode == Activity.RESULT_OK) {
                    val scanResult = GmsDocumentScanningResult.fromActivityResultIntent(result.data)
                    val pdfUri = scanResult?.pdf?.uri
                    val pageUris = scanResult?.pages?.map { it.imageUri }.orEmpty()
                    vm.handleScanResult(pdfUri, pageUris, pendingScanTargetNoteId)
                    pendingScanTargetNoteId = null
                }
            }

            fun launchMlKitScanner(targetNoteId: String? = null) {
                pendingScanTargetNoteId = targetNoteId
                val client = SmartDocumentScanner.buildNaturalToneScannerClient()
                client.getStartScanIntent(this@MainActivity)
                    .addOnSuccessListener { intentSender ->
                        scannerLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
                    }
                    .addOnFailureListener { e ->
                        vm.showBanner("Scanner unavailable: ${e.localizedMessage}")
                    }
            }

            NoteManagerTheme(
                selectedTheme = selectedColor,
                darkTheme = darkMode
            ) {
                if (currentRoute == AppRoute.SPLASH) {
                    SplashScreen()
                } else {
                    Scaffold(
                        snackbarHost = { SnackbarHost(snackbarHostState) }
                    ) { innerPadding ->
                        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                            when (currentRoute) {
                                AppRoute.WORKSPACE -> {
                                    WorkspaceScreen(
                                        vm = vm,
                                        onOpenNote = { note, unlocked ->
                                            if (note.isLocked && !unlocked && biometricEnabled) {
                                                vm.biometricManager.authenticate(
                                                    activity = this@MainActivity,
                                                    title = "Unlock ${note.title}",
                                                    onSuccess = {
                                                        vm.unlockNoteForSession(note.id)
                                                        editingNote = note
                                                        currentRoute = AppRoute.EDITOR
                                                    },
                                                    onError = { msg -> vm.showBanner(msg) }
                                                )
                                            } else {
                                                editingNote = note
                                                currentRoute = AppRoute.EDITOR
                                            }
                                        },
                                        onCreateNote = {
                                            editingNote = null
                                            currentRoute = AppRoute.EDITOR
                                        },
                                        onOpenPdf = { doc, tool ->
                                            selectedPdfDoc = doc
                                            selectedPdfTool = tool
                                            currentRoute = AppRoute.PDF_TOOLS
                                        },
                                        onOpenPdfToolsHub = {
                                            selectedPdfTool = null
                                            currentRoute = AppRoute.PDF_TOOLS
                                        },
                                        onLaunchScanner = { launchMlKitScanner(null) },
                                        onOpenSettings = { currentRoute = AppRoute.SETTINGS }
                                    )
                                }

                                AppRoute.EDITOR -> {
                                    RichNoteEditorScreen(
                                        vm = vm,
                                        existingNote = editingNote,
                                        activity = this@MainActivity,
                                        onBack = { currentRoute = AppRoute.WORKSPACE },
                                        onScanInsideNote = { savedId ->
                                            launchMlKitScanner(savedId)
                                        },
                                        onOpenAttachedPdf = { doc ->
                                            selectedPdfDoc = doc
                                            selectedPdfTool = PdfToolId.READER
                                            currentRoute = AppRoute.PDF_TOOLS
                                        }
                                    )
                                }

                                AppRoute.PDF_TOOLS -> {
                                    PdfToolsHubScreen(
                                        vm = vm,
                                        initialTool = selectedPdfTool,
                                        initialDoc = selectedPdfDoc,
                                        onBack = {
                                            selectedPdfTool = null
                                            currentRoute = AppRoute.WORKSPACE
                                        },
                                        onLaunchScanner = { launchMlKitScanner(null) },
                                        onOpenClippedNote = { note ->
                                            editingNote = note
                                            currentRoute = AppRoute.EDITOR
                                        }
                                    )
                                }

                                AppRoute.SETTINGS -> {
                                    SettingsScreen(
                                        biometricEnabled = biometricEnabled,
                                        onBiometricChanged = { vm.setBiometricEnabled(it) },
                                        autoLockBg = autoLockBg,
                                        onAutoLockBgChanged = { vm.setAutoLockOnBackground(it) },
                                        darkMode = darkMode,
                                        onDarkModeChanged = { vm.setDarkMode(it) },
                                        selectedColor = selectedColor,
                                        onColorChanged = { vm.setThemeColor(it) },
                                        onManualSync = { vm.triggerManualDriveSync() },
                                        onBack = { currentRoute = AppRoute.WORKSPACE }
                                    )
                                }

                                AppRoute.SPLASH -> Unit
                            }
                        }
                    }
                }
            }
        }
    }
}
