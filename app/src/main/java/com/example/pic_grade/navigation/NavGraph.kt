package com.example.pic_grade.navigation

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.example.pic_grade.ui.folders.FoldersScreen
import com.example.pic_grade.ui.home.HomeScreen
import com.example.pic_grade.ui.upscaler.UpscalerScreen
import com.example.pic_grade.ui.daterange.DateRangeScreen
import com.picgrade.feature_duplicates.presentation.DuplicatesScreen
import androidx.compose.foundation.layout.fillMaxHeight

sealed class Screen(val route: String) {
    object Upscaler : Screen("upscaler?imageUri={imageUri}") {
        fun createRoute(imageUri: String? = null): String {
            return if (imageUri != null) {
                "upscaler?imageUri=$imageUri"
            } else {
                "upscaler"
            }
        }
    }
    object Home : Screen("home")
    object Folders : Screen("folders")
    object Duplicates : Screen("duplicates")
    object DateRange : Screen("daterange")
}

@Composable
fun PicgradeNavGraph(navController: NavHostController) {
    NavHost(
        navController = navController,
        startDestination = Screen.Home.route
    ) {
        composable(
            route = Screen.Upscaler.route,
            arguments = listOf(
                navArgument("imageUri") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                }
            )
        ) { backStackEntry ->
            val imageUriString = backStackEntry.arguments?.getString("imageUri")
            val imageUri = imageUriString?.let { Uri.parse(it) }
            UpscalerScreen(imageUri = imageUri)
        }

        composable(Screen.Home.route) {
            HomeScreen(
                onSwipeLeft = {
                },
                onSwipeRight = {   },
                onSwipeUp = { uri ->

                    navController.navigate(Screen.Upscaler.createRoute(uri.toString())) {
                        popUpTo(navController.graph.startDestinationId) {
                            saveState = true
                        }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
                onNavigateToFolders = {
                    navController.navigate(Screen.Folders.route) {
                        popUpTo(navController.graph.startDestinationId) {
                            saveState = true
                        }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
            )
        }

        composable(Screen.Folders.route) {
            FoldersScreen(
                onNavigateToDuplicates = {
                    navController.navigate(Screen.Duplicates.route)
                },
                onNavigateToDateRange = {
                    navController.navigate(Screen.DateRange.route)
                }
            )
        }

        composable(Screen.Duplicates.route) {
            DuplicatesScreen(
                onBackClick = {
                    navController.navigateUp()
                }
            )
        }

        composable(Screen.DateRange.route) {
            DateRangeScreen(
                onBackClick = {
                    navController.navigateUp()
                },
                onNavigateToHome = {
                    navController.navigate(Screen.Home.route) {
                        popUpTo(navController.graph.id) {
                            inclusive = true
                        }
                    }
                }
            )
        }
    }
}
