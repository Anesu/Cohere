package com.cohere.flow

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.cohere.flow.service.FlowEngineService
import com.cohere.flow.ui.FlowViewModel
import com.cohere.flow.ui.components.DzimbaIcons
import com.cohere.flow.ui.components.monolithClickable
import com.cohere.flow.ui.screens.FlowToolsScreen
import com.cohere.flow.ui.screens.HistoryScreen
import com.cohere.flow.ui.screens.IntegrationsScreen
import com.cohere.flow.ui.screens.ModelsScreen
import com.cohere.flow.ui.screens.SetupWizardScreen
import com.cohere.flow.ui.screens.StudioScreen
import com.cohere.flow.ui.screens.VaultLockScreen
import com.cohere.flow.ui.theme.CohereFlowTheme
import com.cohere.flow.ui.theme.FlowColors
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private val viewModel: FlowViewModel by viewModels()

    @Volatile
    private var latestBiometricLockEnabled: Boolean = false

    @Volatile
    private var latestBiometricTimeoutSec: Int = 60

    private val vaultGateReady = mutableStateOf(false)
    private val initialOnboardingDone = mutableStateOf(true)
    private val resumeTick = mutableIntStateOf(0)

    private val micPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        resumeTick.intValue++
        if (granted) {
            FlowEngineService.startResident(this)
        }
    }

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        resumeTick.intValue++
    }

    private val coreRuntimePermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        resumeTick.intValue++
        if (results[Manifest.permission.RECORD_AUDIO] == true || CohereFlowApp.instance.coordinator.hasMicPermission()) {
            FlowEngineService.startResident(this)
        }
    }

    private fun launchCoreRuntimePermissions() {
        val perms = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        coreRuntimePermissionsLauncher.launch(perms.toTypedArray())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Default-secure: shield Recents & screenshots from the first frame until settings say otherwise
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        handleDeepLink(intent)

        if (CohereFlowApp.instance.coordinator.hasMicPermission()) {
            FlowEngineService.startResident(this)
        }

        setContent {
            val settings by viewModel.settings.collectAsState()
            val isVaultLocked by viewModel.isVaultLocked.collectAsState()
            val gateReady by vaultGateReady
            val currentResumeTick by resumeTick
            val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
            val useDark = when (settings.themeMode) {
                com.cohere.flow.ui.theme.AppThemeMode.DARK -> true
                com.cohere.flow.ui.theme.AppThemeMode.LIGHT -> false
                com.cohere.flow.ui.theme.AppThemeMode.SYSTEM -> systemDark
            }

            LaunchedEffect(useDark) {
                val style = if (useDark) {
                    androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                } else {
                    androidx.activity.SystemBarStyle.light(
                        android.graphics.Color.TRANSPARENT,
                        android.graphics.Color.TRANSPARENT
                    )
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }

            CohereFlowTheme(themeMode = settings.themeMode) {
                var selectedTab by rememberSaveable { mutableIntStateOf(0) }
                var lockError by remember { mutableStateOf<String?>(null) }
                var manualSetupOpen by rememberSaveable { mutableStateOf(false) }

                LaunchedEffect(settings.screenPrivacyFlagSecure) {
                    if (settings.screenPrivacyFlagSecure) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                }

                LaunchedEffect(settings.biometricLockEnabled, settings.biometricTimeoutSec) {
                    latestBiometricLockEnabled = settings.biometricLockEnabled
                    latestBiometricTimeoutSec = settings.biometricTimeoutSec
                }

                val showSetupWizard = manualSetupOpen || (gateReady && !initialOnboardingDone.value && !settings.onboardingCompleted)

                when {
                    !gateReady -> {
                        // Zero-flash obsidian veil while DataStore confirms lock & onboarding state (~1ms)
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(FlowColors.BgObsidian)
                        )
                    }
                    isVaultLocked -> {
                        VaultLockScreen(
                            errorMessage = lockError,
                            onRequestUnlock = {
                                lockError = null
                                CohereFlowApp.instance.biometricLock.promptUnlock(
                                    activity = this@MainActivity,
                                    onError = { msg -> lockError = msg }
                                )
                            }
                        )
                    }
                    showSetupWizard -> {
                        SetupWizardScreen(
                            viewModel = viewModel,
                            resumeTick = currentResumeTick,
                            onRequestCoreRuntimePermissions = { launchCoreRuntimePermissions() },
                            onFinish = {
                                initialOnboardingDone.value = true
                                manualSetupOpen = false
                                viewModel.updateSettings { it.copy(onboardingCompleted = true) }
                                if (CohereFlowApp.instance.coordinator.hasMicPermission()) {
                                    FlowEngineService.startResident(this@MainActivity)
                                }
                            }
                        )
                    }
                    else -> {
                        Scaffold(
                            containerColor = FlowColors.BgObsidian,
                            bottomBar = {
                                MonolithFloatingDock(
                                    selectedTab = selectedTab,
                                    onSelectTab = { selectedTab = it }
                                )
                            }
                        ) { innerPadding ->
                            androidx.compose.animation.AnimatedContent(
                                targetState = selectedTab,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding),
                                transitionSpec = {
                                    val dir = if (targetState > initialState) 1 else -1
                                    val enter = androidx.compose.animation.fadeIn(
                                        androidx.compose.animation.core.tween(210)
                                    ) + androidx.compose.animation.slideInHorizontally(
                                        animationSpec = androidx.compose.animation.core.tween(230)
                                    ) { fullWidth -> (fullWidth * 0.06f * dir).toInt() }
                                    val exit = androidx.compose.animation.fadeOut(
                                        androidx.compose.animation.core.tween(150)
                                    ) + androidx.compose.animation.slideOutHorizontally(
                                        animationSpec = androidx.compose.animation.core.tween(180)
                                    ) { fullWidth -> (-fullWidth * 0.04f * dir).toInt() }
                                    androidx.compose.animation.ContentTransform(enter, exit)
                                },
                                label = "mainTabTransition"
                            ) { tab ->
                                when (tab) {
                                    0 -> StudioScreen(
                                        viewModel = viewModel,
                                        onNavigateToModels = { selectedTab = 1 },
                                        onNavigateToIntegrations = { selectedTab = 4 }
                                    )
                                    1 -> ModelsScreen(viewModel = viewModel)
                                    2 -> FlowToolsScreen(viewModel = viewModel)
                                    3 -> HistoryScreen(viewModel = viewModel)
                                    4 -> IntegrationsScreen(
                                        viewModel = viewModel,
                                        onRequestMicPermission = {
                                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        },
                                        onRequestNotificationPermission = {
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                            }
                                        },
                                        onOpenSetupWizard = { manualSetupOpen = true },
                                        onVerifyBiometric = { onSuccess, onError ->
                                            CohereFlowApp.instance.biometricLock.promptUnlock(
                                                activity = this@MainActivity,
                                                onError = onError,
                                                onSuccess = onSuccess
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        lifecycleScope.launch {
            val s = CohereFlowApp.instance.preferences.current()
            latestBiometricLockEnabled = s.biometricLockEnabled
            latestBiometricTimeoutSec = s.biometricTimeoutSec
            initialOnboardingDone.value = s.onboardingCompleted
            CohereFlowApp.instance.biometricLock.onAppForegrounded(
                lockEnabled = s.biometricLockEnabled,
                timeoutSec = s.biometricTimeoutSec
            )
            vaultGateReady.value = true
        }
    }

    override fun onStop() {
        super.onStop()
        val lock = CohereFlowApp.instance.biometricLock
        lock.onAppBackgrounded(latestBiometricLockEnabled)
        if (latestBiometricLockEnabled && latestBiometricTimeoutSec == 0) {
            lock.lockNow()
        }
    }

    override fun onResume() {
        super.onResume()
        resumeTick.intValue++
        // Auto-detect models in Internal storage > Models > Cohere immediately after granting storage access
        viewModel.refreshInstalledModels()
        if (CohereFlowApp.instance.coordinator.hasMicPermission() && !FlowEngineService.isRunning) {
            FlowEngineService.startResident(this)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleDeepLink(intent)
    }

    private fun handleDeepLink(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.scheme != "cohereflow") return
        val coordinator = CohereFlowApp.instance.coordinator
        when (uri.host?.lowercase()) {
            "toggle" -> coordinator.toggleDictation(commandMode = false)
            "start" -> coordinator.startDictation(commandMode = false)
            "stop" -> coordinator.stopDictationAndProcess()
            "discreet", "ambient" -> coordinator.toggleDiscreetSession()
            "command" -> coordinator.toggleDictation(commandMode = true)
            "overlay" -> FlowEngineService.toggleOverlay(this)
            "lock" -> coordinator.quickLockVault()
        }
    }
}

/**
 * Concept A/B — Dzimba Monolith Floating Stone Pill Navigation Dock with custom Great Zimbabwe iconography,
 * Fibonacci proportions (58dp height, 34dp pill radius), and tactile 120Hz spring feedback.
 */
@Composable
private fun MonolithFloatingDock(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit
) {
    val items = listOf(
        Triple(0, DzimbaIcons.Studio, "Studio"),
        Triple(1, DzimbaIcons.Models, "Models"),
        Triple(2, DzimbaIcons.Tools, "Tools"),
        Triple(3, DzimbaIcons.History, "History"),
        Triple(4, DzimbaIcons.Settings, "Settings")
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = com.cohere.flow.ui.theme.GoldenSpace.lg, vertical = com.cohere.flow.ui.theme.GoldenSpace.sm),
        contentAlignment = Alignment.Center
    ) {
        val dockShape = RoundedCornerShape(com.cohere.flow.ui.theme.GoldenSpace.radiusPill)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(com.cohere.flow.ui.theme.GoldenSpace.orbSecondary)
                .clip(dockShape)
                .background(FlowColors.SurfaceCard.copy(alpha = 0.96f))
                .border(1.dp, FlowColors.BorderSubtle, dockShape)
                .padding(horizontal = com.cohere.flow.ui.theme.GoldenSpace.sm),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { (idx, icon, desc) ->
                val selected = selectedTab == idx
                val pillBg by androidx.compose.animation.animateColorAsState(
                    targetValue = if (selected) FlowColors.SurfacePlinth else FlowColors.SurfaceCard.copy(alpha = 0f),
                    animationSpec = com.cohere.flow.ui.components.DzimbaMotion.colorSpec,
                    label = "dockBg$idx"
                )
                val pillBorder by androidx.compose.animation.animateColorAsState(
                    targetValue = if (selected) FlowColors.BorderGold.copy(alpha = 0.75f) else FlowColors.SurfaceCard.copy(alpha = 0f),
                    animationSpec = com.cohere.flow.ui.components.DzimbaMotion.colorSpec,
                    label = "dockBorder$idx"
                )
                val iconTint by androidx.compose.animation.animateColorAsState(
                    targetValue = if (selected) FlowColors.SoapstoneGold else FlowColors.TextMuted,
                    animationSpec = com.cohere.flow.ui.components.DzimbaMotion.colorSpec,
                    label = "dockTint$idx"
                )
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .monolithClickable(pressedScale = 0.88f) { onSelectTab(idx) }
                        .clip(CircleShape)
                        .background(pillBg)
                        .border(1.dp, pillBorder, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = desc,
                        tint = iconTint,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }
        }
    }
}
