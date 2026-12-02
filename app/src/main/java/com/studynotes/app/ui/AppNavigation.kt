package com.studynotes.app.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.studynotes.app.ui.home.HomeScreen
import com.studynotes.app.ui.settings.SettingsScreen
import com.studynotes.app.ui.viewer.PdfViewerScreen

object Routes {
    const val HOME = "home"
    const val SETTINGS = "settings"
    const val VIEWER_ARG = "documentId"
    const val VIEWER = "viewer/{$VIEWER_ARG}"
    fun viewer(documentId: Long) = "viewer/$documentId"
}

@Composable
fun AppNavigation(
    openDocumentId: Long? = null,
    onOpenDocumentHandled: () -> Unit = {}
) {
    val navController = rememberNavController()
    LaunchedEffect(openDocumentId) {
        val id = openDocumentId ?: return@LaunchedEffect
        navController.navigate(Routes.viewer(id)) { popUpTo(Routes.HOME) }
        onOpenDocumentHandled()
    }
    NavHost(
        navController = navController,
        startDestination = Routes.HOME,
        enterTransition = { fadeIn(tween(260)) + scaleIn(initialScale = 0.96f, animationSpec = tween(260)) },
        exitTransition = { fadeOut(tween(180)) },
        popEnterTransition = { fadeIn(tween(260)) },
        popExitTransition = { fadeOut(tween(200)) + scaleOut(targetScale = 0.96f, animationSpec = tween(200)) }
    ) {
        composable(Routes.HOME) {
            HomeScreen(
                onOpenDocument = { id -> navController.navigate(Routes.viewer(id)) },
                onOpenSettings = { navController.navigate(Routes.SETTINGS) }
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(onBack = { navController.popBackStack() })
        }
        composable(
            route = Routes.VIEWER,
            arguments = listOf(navArgument(Routes.VIEWER_ARG) { type = NavType.LongType })
        ) { entry ->
            val documentId = entry.arguments?.getLong(Routes.VIEWER_ARG) ?: return@composable
            PdfViewerScreen(
                documentId = documentId,
                onBack = { navController.popBackStack() },
                onSwitchDocument = { id ->
                    // Replace the open file with the chosen one; Back still returns to the library.
                    navController.navigate(Routes.viewer(id)) { popUpTo(Routes.HOME) }
                }
            )
        }
    }
}
