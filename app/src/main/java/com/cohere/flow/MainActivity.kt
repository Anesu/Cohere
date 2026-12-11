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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
                        val navColors = androidx.compose.material3.NavigationBarItemDefaults.colors(
                            selectedIconColor = FlowColors.SunlitOchre,
                            selectedTextColor = FlowColors.SunlitOchre,
                            indicatorColor = FlowColors.SurfacePlinth,
                            unselectedIconColor = FlowColors.TextMuted,
                            unselectedTextColor = FlowColors.TextMuted
                        )
                        NavigationBar(
                            containerColor = FlowColors.SurfaceCard,
                            tonalElevation = androidx.compose.ui.unit.Dp.Hairline
                        ) {
                            NavigationBarItem(
                                selected = selectedTab == 0,
                                onClick = { selectedTab = 0 },
                                icon = { Icon(Icons.Rounded.GraphicEq, contentDescription = "Studio") },
                                label = { Text("Studio") },
                                colors = navColors
                            )
                            NavigationBarItem(
                                selected = selectedTab == 1,
                                onClick = { selectedTab = 1 },
                                icon = { Icon(Icons.Rounded.Memory, contentDescription = "Models") },
                                label = { Text("Models") },
                                colors = navColors
                            )
                            NavigationBarItem(
                                selected = selectedTab == 2,
                                onClick = { selectedTab = 2 },
                                icon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = "Flow") },
                                label = { Text("Flow") },
                                colors = navColors
                            )
                            NavigationBarItem(
                                selected = selectedTab == 3,
                                onClick = { selectedTab = 3 },
                                icon = { Icon(Icons.Rounded.History, contentDescription = "History") },
                                label = { Text("History") },
                                colors = navColors
                            )
                            NavigationBarItem(
                                selected = selectedTab == 4,
                                onClick = { selectedTab = 4 },
                                icon = { Icon(Icons.Rounded.Smartphone, contentDescription = "S26") },
                                label = { Text("S26") },
                                colors = navColors
                            )
                        }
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
