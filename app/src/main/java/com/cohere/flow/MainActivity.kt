package com.cohere.flow

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.cohere.flow.service.FlowEngineService
import com.cohere.flow.ui.FlowViewModel
import com.cohere.flow.ui.screens.FlowToolsScreen
import com.cohere.flow.ui.screens.HistoryScreen
import com.cohere.flow.ui.screens.IntegrationsScreen
import com.cohere.flow.ui.screens.ModelsScreen
import com.cohere.flow.ui.screens.StudioScreen
import com.cohere.flow.ui.theme.CohereFlowTheme
import com.cohere.flow.ui.theme.FlowColors

class MainActivity : ComponentActivity() {

    private val viewModel: FlowViewModel by viewModels()

    private val micPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            FlowEngineService.startResident(this)
        }
    }

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleDeepLink(intent)

        if (!CohereFlowApp.instance.coordinator.hasMicPermission()) {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            FlowEngineService.startResident(this)
        }

        setContent {
            CohereFlowTheme {
                var selectedTab by rememberSaveable { mutableIntStateOf(0) }

                Scaffold(
                    containerColor = FlowColors.BgObsidian,
                    bottomBar = {
                        MonolithFloatingDock(
                            selectedTab = selectedTab,
                            onSelectTab = { selectedTab = it }
                        )
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        when (selectedTab) {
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
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Auto-detect models in Internal storage > Models > Cohere immediately after granting storage access
        viewModel.refreshInstalledModels()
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
            "command" -> coordinator.toggleDictation(commandMode = true)
            "overlay" -> FlowEngineService.toggleOverlay(this)
        }
    }
}

/**
 * Concept A — Dzimba Monolith Floating Stone Pill Navigation Dock.
 */
@Composable
private fun MonolithFloatingDock(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit
) {
    val items = listOf(
        Triple(0, Icons.Rounded.Mic, "Studio"),
        Triple(1, Icons.Rounded.Memory, "Models"),
        Triple(2, Icons.Rounded.AutoAwesome, "Tools"),
        Triple(3, Icons.Rounded.Description, "History"),
        Triple(4, Icons.Rounded.Settings, "S26")
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 28.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(FlowColors.SurfaceCard.copy(alpha = 0.96f))
                .border(1.dp, FlowColors.BorderSubtle, RoundedCornerShape(28.dp))
                .padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { (idx, icon, desc) ->
                val selected = selectedTab == idx
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(if (selected) FlowColors.SurfacePlinth else FlowColors.SurfaceCard.copy(alpha = 0f))
                        .then(
                            if (selected) Modifier.border(1.dp, FlowColors.BorderGold.copy(alpha = 0.7f), CircleShape)
                            else Modifier
                        )
                        .clickable { onSelectTab(idx) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = desc,
                        tint = if (selected) FlowColors.SoapstoneGold else FlowColors.TextMuted,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }
        }
    }
}
