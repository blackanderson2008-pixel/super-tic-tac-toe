package com.jchuang1977.supertictactoe.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.jchuang1977.supertictactoe.AppContainer
import com.jchuang1977.supertictactoe.ui.game.GameScreen
import com.jchuang1977.supertictactoe.ui.game.GameViewModel
import com.jchuang1977.supertictactoe.ui.home.HomeScreen
import com.jchuang1977.supertictactoe.ui.home.HomeViewModel
import com.jchuang1977.supertictactoe.ui.online.OnlineGameScreen
import com.jchuang1977.supertictactoe.ui.online.OnlineGameViewModel
import com.jchuang1977.supertictactoe.ui.online.OnlineLobbyScreen
import com.jchuang1977.supertictactoe.ui.online.OnlineLobbyViewModel

@Composable
fun AppNavHost(
    navController: NavHostController,
    container: AppContainer,
    pendingDeepLinkRoom: String?,
    onConsumeDeepLinkRoom: () -> Unit,
) {
    var pendingLobbyNotice by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(pendingDeepLinkRoom) {
        if (!pendingDeepLinkRoom.isNullOrBlank()) {
            val code = pendingDeepLinkRoom
            onConsumeDeepLinkRoom()
            navController.navigate(OnlineLobbyRoute(deepLinkRoom = code)) {
                launchSingleTop = true
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = HomeRoute,
    ) {
        composable<HomeRoute> {
            val viewModel: HomeViewModel = viewModel(
                factory = HomeViewModel.factory(container),
            )
            HomeScreen(
                viewModel = viewModel,
                onStartNewMatch = { config ->
                    navController.navigate(GameRoute.fromConfig(config))
                },
                onResumeMatch = {
                    navController.navigate(GameRoute.resume())
                },
                onOpenOnlineLobby = {
                    navController.navigate(OnlineLobbyRoute())
                },
            )
        }

        composable<GameRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<GameRoute>()
            val viewModel: GameViewModel = viewModel(
                factory = GameViewModel.factory(
                    container = container,
                    initialConfig = route.toGameConfig(),
                    resumeSaved = route.resumeSaved,
                ),
            )
            GameScreen(
                viewModel = viewModel,
                onNavigateBack = {
                    navController.popBackStack()
                },
            )
        }

        composable<OnlineLobbyRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<OnlineLobbyRoute>()
            val viewModel: OnlineLobbyViewModel = viewModel(
                factory = OnlineLobbyViewModel.factory(
                    container = container,
                    initialDeepLinkRoom = route.deepLinkRoom,
                ),
            )
            OnlineLobbyScreen(
                viewModel = viewModel,
                initialNotice = pendingLobbyNotice,
                onConsumeInitialNotice = { pendingLobbyNotice = null },
                onNavigateBack = {
                    navController.popBackStack()
                },
                onNavigateToOnlineGame = {
                    navController.navigate(OnlineGameRoute) {
                        launchSingleTop = true
                    }
                },
            )
        }

        composable<OnlineGameRoute> {
            val viewModel: OnlineGameViewModel = viewModel(
                factory = OnlineGameViewModel.factory(container),
            )
            OnlineGameScreen(
                viewModel = viewModel,
                onReturnToLobby = { notice ->
                    if (!notice.isNullOrBlank()) {
                        pendingLobbyNotice = notice
                    }
                    navController.popBackStack()
                },
            )
        }
    }
}
