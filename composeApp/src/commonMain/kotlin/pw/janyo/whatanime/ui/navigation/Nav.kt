package pw.janyo.whatanime.ui.navigation

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import androidx.navigation.toRoute
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel
import pw.janyo.whatanime.TopLevelShell
import pw.janyo.whatanime.ui.screen.AboutScreen
import pw.janyo.whatanime.ui.screen.DetailScreen
import pw.janyo.whatanime.ui.screen.HistoryScreen
import pw.janyo.whatanime.ui.screen.MainScreen
import pw.janyo.whatanime.ui.screen.SettingsScreen

val LocalTopLevelNavigator = compositionLocalOf<(TopLevelDestination) -> Unit> { {} }
val LocalNavController = compositionLocalOf<NavController?> { null }

@Serializable object RouteRoot
@Serializable object RouteMain
@Serializable object RouteAbout
@Serializable data class RouteDetail(val historyId: Int)

internal fun NavGraphBuilder.appNavGraph(
    navController: NavController,
    stateHolder: SaveableStateHolder,
    selectedTab: () -> TopLevelDestination,
) {
    navigation<RouteRoot>(startDestination = RouteMain) {
        composable<RouteMain> { entry ->
            val root = remember(entry) { navController.getBackStackEntry<RouteRoot>() }
            val selected = selectedTab()
            TopLevelShell(selected, stateHolder) { tab ->
                when (tab) {
                    TopLevelDestination.Search -> MainScreen(koinViewModel(viewModelStoreOwner = root))
                    TopLevelDestination.History -> HistoryScreen(
                        koinViewModel(viewModelStoreOwner = root), active = selected == tab,
                    )
                    TopLevelDestination.Settings -> SettingsScreen(koinViewModel(viewModelStoreOwner = root))
                }
            }
        }
        composable<RouteAbout> { AboutScreen() }
        composable<RouteDetail> { entry ->
            val detail: RouteDetail = entry.toRoute()
            DetailScreen(detail.historyId)
        }
    }
}
