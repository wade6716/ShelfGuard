package com.shelfguard.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.shelfguard.app.core.update.AppUpdateManager
import com.shelfguard.app.core.update.UpdateUiState
import com.shelfguard.app.core.util.CurrentDateProvider
import com.shelfguard.app.data.sync.CloudSyncWorker
import com.shelfguard.app.data.sync.DailyExpiryCheckWorker
import com.shelfguard.app.ui.auth.AuthScreen
import com.shelfguard.app.ui.auth.AuthViewModel
import com.shelfguard.app.ui.batches.BatchesScreen
import com.shelfguard.app.ui.batches.BatchesViewModel
import com.shelfguard.app.ui.catalog.CatalogScreen
import com.shelfguard.app.ui.catalog.CatalogViewModel
import com.shelfguard.app.ui.dashboard.ExpiryDashboardScreen
import com.shelfguard.app.ui.dashboard.ExpiryDashboardViewModel
import com.shelfguard.app.ui.guide.FullscreenUserGuideDialog
import com.shelfguard.app.ui.navigation.AppScreen
import com.shelfguard.app.ui.scanner.ScannerScreen
import com.shelfguard.app.ui.scanner.ScannerViewModel
import com.shelfguard.app.ui.sync.SyncScreen
import com.shelfguard.app.ui.sync.SyncViewModel
import com.shelfguard.app.ui.theme.ExpiredRed
import com.shelfguard.app.ui.theme.ShelfGuardTheme
import com.shelfguard.app.ui.update.UpdateDialog
import com.shelfguard.app.vision.BarcodeScannerManager
import com.shelfguard.app.vision.LocalBarcodeScannerManager
import com.shelfguard.app.vision.OcrEngine
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val scannerViewModel: ScannerViewModel by viewModels()
    private val batchesViewModel: BatchesViewModel by viewModels()
    private val dashboardViewModel: ExpiryDashboardViewModel by viewModels()
    private val catalogViewModel: CatalogViewModel by viewModels()
    private val authViewModel: AuthViewModel by viewModels()
    private val syncViewModel: SyncViewModel by viewModels()

    @Inject
    lateinit var ocrEngine: OcrEngine

    @Inject
    lateinit var barcodeScannerManager: BarcodeScannerManager

    @Inject
    lateinit var updateManager: AppUpdateManager

    @Inject
    lateinit var currentDateProvider: CurrentDateProvider

    private val pendingDeepLinkScreen = MutableStateFlow<AppScreen?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        handleIntentDeepLink(intent)

        DailyExpiryCheckWorker.scheduleDailyMorningCheck(this)
        CloudSyncWorker.schedulePeriodic(this)
        barcodeScannerManager.warmUp()
        ocrEngine.warmUp()

        setContent {
            ShelfGuardTheme {
                CompositionLocalProvider(LocalBarcodeScannerManager provides barcodeScannerManager) {
                    MainContent()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntentDeepLink(intent)
    }

    override fun onResume() {
        super.onResume()
        currentDateProvider.refreshIfNeeded()
    }

    private fun handleIntentDeepLink(intent: Intent?) {
        val targetTab = intent?.getStringExtra(DailyExpiryCheckWorker.EXTRA_OPEN_TAB)
        if (targetTab == DailyExpiryCheckWorker.TAB_DASHBOARD) {
            pendingDeepLinkScreen.value = AppScreen.DASHBOARD
            intent.removeExtra(DailyExpiryCheckWorker.EXTRA_OPEN_TAB)
        }
    }

    @Composable
    private fun MainContent() {
        val coroutineScope = rememberCoroutineScope()
        var currentScreen by rememberSaveable { mutableStateOf(AppScreen.SCANNER) }
        var showUserGuide by remember { mutableStateOf(false) }
        var showAuthScreen by remember { mutableStateOf(false) }
        val updateUiState by updateManager.updateState.collectAsState()
        val dashboardUiState by dashboardViewModel.uiState.collectAsState()
        val urgentExpiryCount = dashboardUiState.redCount + dashboardUiState.orangeCount

        val deepLinkScreen by pendingDeepLinkScreen.collectAsState()
        LaunchedEffect(deepLinkScreen) {
            deepLinkScreen?.let { screen ->
                currentScreen = screen
                pendingDeepLinkScreen.value = null
            }
        }

        BackHandler(enabled = currentScreen != AppScreen.SCANNER) {
            currentScreen = AppScreen.SCANNER
        }

        var hasCameraPermission by remember {
            mutableStateOf(
                ContextCompat.checkSelfPermission(
                    this@MainActivity,
                    Manifest.permission.CAMERA
                ) == PackageManager.PERMISSION_GRANTED
            )
        }

        val permissionLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestMultiplePermissions()
        ) { permissions ->
            hasCameraPermission = permissions[Manifest.permission.CAMERA] == true ||
                ContextCompat.checkSelfPermission(
                    this@MainActivity,
                    Manifest.permission.CAMERA
                ) == PackageManager.PERMISSION_GRANTED
        }

        LaunchedEffect(Unit) {
            val permissionsToRequest = mutableListOf(Manifest.permission.CAMERA)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                permissionsToRequest.add(Manifest.permission.POST_NOTIFICATIONS)
            }
            permissionLauncher.launch(permissionsToRequest.toTypedArray())

            if (updateManager.isAutoCheckEnabled) {
                updateManager.checkForUpdates(isSilent = true)
            }
        }

        Scaffold(
            bottomBar = {
                NavigationBar {
                    AppScreen.values().forEach { screen ->
                        NavigationBarItem(
                            selected = currentScreen == screen,
                            onClick = { currentScreen = screen },
                            icon = {
                                if (screen == AppScreen.DASHBOARD && urgentExpiryCount > 0) {
                                    BadgedBox(
                                        badge = {
                                            Badge(
                                                containerColor = ExpiredRed,
                                                contentColor = Color.White
                                            ) {
                                                Text(if (urgentExpiryCount > 99) "99+" else "$urgentExpiryCount")
                                            }
                                        }
                                    ) {
                                        Icon(screen.icon, contentDescription = screen.title)
                                    }
                                } else {
                                    Icon(screen.icon, contentDescription = screen.title)
                                }
                            },
                            label = {
                                Text(text = screen.title, maxLines = 1, softWrap = false)
                            }
                        )
                    }
                }
            }
        ) { innerPadding ->
            val contentModifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)

            when (currentScreen) {
                AppScreen.SCANNER -> {
                    ScannerScreen(
                        viewModel = scannerViewModel,
                        ocrEngine = ocrEngine,
                        barcodeScannerManager = barcodeScannerManager,
                        hasCameraPermission = hasCameraPermission,
                        onRequestCameraPermission = {
                            permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA))
                        },
                        onOpenAppSettings = {
                            val settingsIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.fromParts("package", packageName, null)
                            }
                            startActivity(settingsIntent)
                        },
                        onOpenGuide = { showUserGuide = true },
                        modifier = contentModifier
                    )
                }
                AppScreen.DASHBOARD -> {
                    ExpiryDashboardScreen(
                        viewModel = dashboardViewModel,
                        modifier = contentModifier
                    )
                }
                AppScreen.BATCHES -> {
                    BatchesScreen(
                        viewModel = batchesViewModel,
                        modifier = contentModifier
                    )
                }
                AppScreen.CATALOG -> {
                    CatalogScreen(
                        viewModel = catalogViewModel,
                        modifier = contentModifier
                    )
                }
                AppScreen.SYNC -> {
                    SyncScreen(
                        viewModel = syncViewModel,
                        onOpenGuide = { showUserGuide = true },
                        onOpenAuth = { showAuthScreen = true },
                        modifier = contentModifier
                    )
                }
            }
        }

        if (showAuthScreen) {
            Dialog(
                onDismissRequest = { showAuthScreen = false },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                AuthScreen(
                    viewModel = authViewModel,
                    onAuthSuccess = { showAuthScreen = false },
                    onDismiss = { showAuthScreen = false }
                )
            }
        }

        if (showUserGuide) {
            FullscreenUserGuideDialog(onDismiss = { showUserGuide = false })
        }

        if (updateUiState !is UpdateUiState.Idle && updateUiState !is UpdateUiState.NoUpdate) {
            UpdateDialog(
                updateUiState = updateUiState,
                onStartDownload = { info, channel ->
                    coroutineScope.launch {
                        updateManager.downloadApk(info, channel)
                    }
                },
                onInstallApk = { apkFile ->
                    updateManager.installApk(apkFile)
                },
                onDismiss = {
                    if (updateUiState is UpdateUiState.UpdateAvailable) {
                        val info = (updateUiState as UpdateUiState.UpdateAvailable).updateInfo
                        updateManager.dismissVersion(info.versionName)
                    }
                    updateManager.resetState()
                }
            )
        }
    }
}
