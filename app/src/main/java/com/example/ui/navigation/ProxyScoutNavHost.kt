package com.example.ui.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.ui.screens.ProxyListScreen
import com.example.ui.screens.ProxySourcesScreen
import com.example.ui.viewmodel.ProxyViewModel

const val ROUTE_DISCOVERY = "discovery"
const val ROUTE_SOURCES = "sources"

@Composable
fun ProxyScoutNavHost(
    modifier: Modifier = Modifier,
    sharedViewModel: ProxyViewModel = viewModel()
) {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = ROUTE_DISCOVERY,
        modifier = modifier
    ) {
        composable(
            route = ROUTE_DISCOVERY,
            enterTransition = { fadeIn(animationSpec = tween(220)) },
            exitTransition = { fadeOut(animationSpec = tween(180)) }
        ) {
            ProxyListScreen(
                viewModel = sharedViewModel,
                onNavigateToSources = {
                    navController.navigate(ROUTE_SOURCES) {
                        launchSingleTop = true
                    }
                }
            )
        }

        composable(
            route = ROUTE_SOURCES,
            enterTransition = {
                slideIntoContainer(
                    towards = AnimatedContentTransitionScope.SlideDirection.Start,
                    animationSpec = tween(240)
                ) + fadeIn(animationSpec = tween(200))
            },
            popExitTransition = {
                slideOutOfContainer(
                    towards = AnimatedContentTransitionScope.SlideDirection.End,
                    animationSpec = tween(220)
                ) + fadeOut(animationSpec = tween(180))
            }
        ) {
            ProxySourcesScreen(
                viewModel = sharedViewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }
    }
}
