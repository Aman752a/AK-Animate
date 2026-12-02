package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.akstudio.animate.core.storage.StudioSettingsData
import com.akstudio.animate.feature.home.HomeScreen
import com.akstudio.animate.feature.home.HomeViewModel
import com.akstudio.animate.feature.settings.SettingsScreen
import com.akstudio.animate.feature.workspace.WorkspaceScreen
import com.akstudio.animate.feature.workspace.WorkspaceViewModel
import com.example.ui.theme.AKAnimateStudioTheme
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
object HomeRoute

@Serializable
data class WorkspaceRoute(
  val projectId: String,
  val preferRecovery: Boolean = false,
)

@Serializable
object SettingsRoute

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    val container = (application as AKAnimateApplication).container
    setContent {
      AKAnimateStudioRoot(container = container)
    }
  }
}

@Composable
fun AKAnimateStudioRoot(container: AppContainer) {
  val navController = rememberNavController()
  val scope = rememberCoroutineScope()
  var settings by remember { mutableStateOf(StudioSettingsData()) }

  LaunchedEffect(Unit) {
    settings = container.storageRepository.loadSettings()
  }

  AKAnimateStudioTheme(darkTheme = settings.darkTheme) {
    NavHost(
      navController = navController,
      startDestination = HomeRoute,
    ) {
      composable<HomeRoute> {
        val homeVm: HomeViewModel =
          viewModel(factory = HomeViewModel.Factory(container.storageRepository))
        HomeScreen(
          viewModel = homeVm,
          onOpenProject = { projectId, preferRecovery ->
            navController.navigate(WorkspaceRoute(projectId = projectId, preferRecovery = preferRecovery))
          },
          onOpenSettings = {
            navController.navigate(SettingsRoute)
          },
        )
      }

      composable<WorkspaceRoute> { backStackEntry ->
        val route: WorkspaceRoute = backStackEntry.toRoute()
        val workspaceVm: WorkspaceViewModel =
          viewModel(
            key = "workspace_${route.projectId}_${route.preferRecovery}",
            factory =
              WorkspaceViewModel.Factory(
                projectId = route.projectId,
                preferRecovery = route.preferRecovery,
                storageRepository = container.storageRepository,
                stageRenderer = container.stageRenderer,
                frameExportService = container.frameExportService,
                defaultSpeechBackendConfig = container.speechBackendConfig,
              ),
          )
        WorkspaceScreen(
          viewModel = workspaceVm,
          onNavigateHome = {
            navController.popBackStack()
          },
          onOpenSettings = {
            navController.navigate(SettingsRoute)
          },
        )
      }

      composable<SettingsRoute> {
        SettingsScreen(
          settings = settings,
          onUpdateSettings = { updated ->
            settings = updated
            scope.launch { container.storageRepository.saveSettings(updated) }
          },
          onNavigateBack = {
            navController.popBackStack()
          },
        )
      }
    }
  }
}
