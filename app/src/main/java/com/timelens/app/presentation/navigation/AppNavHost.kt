package com.timelens.app.presentation.navigation

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.timelens.app.presentation.MainActivity
import com.timelens.app.presentation.screens.detail.AppDetailScreen
import com.timelens.app.presentation.screens.history.HistoryScreen
import com.timelens.app.presentation.screens.home.HomeScreen
import com.timelens.app.presentation.screens.onboarding.OnboardingScreen
import com.timelens.app.presentation.screens.settings.SettingsScreen
import com.timelens.app.presentation.theme.NeonBlue

enum class DebriefOpenMode {
    NONE,
    AUTO,
    NIGHT
}

@Composable
fun AppNavHost(
    modifier: Modifier = Modifier,
    startDestination: String = NavRoutes.Home.route,
    navigateToRoute: String? = null,
    checkUsagePermission: (() -> Boolean)? = null,
    onNavRouteConsumed: () -> Unit = {}
) {
    val navController = rememberNavController()
    var debriefOpenMode by remember { mutableStateOf(DebriefOpenMode.NONE) }

    LaunchedEffect(navigateToRoute) {
        val validRoute = MainActivity.sanitizeNavRoute(navigateToRoute)
        if (validRoute != null) {
            when (validRoute) {
                "daily_summary_night" -> {
                    debriefOpenMode = DebriefOpenMode.NIGHT
                    navController.navigate(NavRoutes.Home.route) {
                        popUpTo(navController.graph.findStartDestination().id) {
                            saveState = true
                        }
                        launchSingleTop = true
                    }
                }
                "daily_summary", "daily_debrief" -> {
                    debriefOpenMode = DebriefOpenMode.AUTO
                    navController.navigate(NavRoutes.Home.route) {
                        popUpTo(navController.graph.findStartDestination().id) {
                            saveState = true
                        }
                        launchSingleTop = true
                    }
                }
                else -> {
                    navController.navigate(validRoute) {
                        launchSingleTop = true
                    }
                }
            }
            onNavRouteConsumed()
        } else if (!navigateToRoute.isNullOrBlank()) {
            onNavRouteConsumed()
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val context = LocalContext.current

    val showBottomBar = BottomNavItem.entries.any { item ->
        currentDestination?.hierarchy?.any { it.route == item.route } == true
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (showBottomBar) {
                Column {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        thickness = 0.8.dp
                    )
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.primary,
                        tonalElevation = 0.dp
                    ) {
                        BottomNavItem.entries.forEach { item ->
                            val selected = currentDestination?.hierarchy?.any {
                                it.route == item.route
                            } == true

                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    if (item == BottomNavItem.HOME) {
                                        debriefOpenMode = DebriefOpenMode.NONE
                                    }
                                    navController.navigate(item.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.icon else item.unselectedIcon,
                                        contentDescription = item.label
                                    )
                                },
                                label = {
                                    Text(
                                        text = item.label,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = NeonBlue,
                                    selectedTextColor = NeonBlue,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    indicatorColor = NeonBlue.copy(alpha = 0.14f)
                                )
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = startDestination,
            modifier = modifier.padding(innerPadding),
            enterTransition = { EnterTransition.None },
            exitTransition = { ExitTransition.None },
            popEnterTransition = { EnterTransition.None },
            popExitTransition = { ExitTransition.None }
        ) {
            composable(NavRoutes.Onboarding.route) {
                OnboardingScreen(
                    onOpenSettings = {
                        try {
                            val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                            context.startActivity(intent)
                        } catch (e: android.content.ActivityNotFoundException) {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_SETTINGS))
                            }
                        }
                    },
                    onPermissionGranted = {
                        navController.navigate(NavRoutes.Home.route) {
                            popUpTo(NavRoutes.Onboarding.route) { inclusive = true }
                        }
                    },
                    checkPermissionOverride = checkUsagePermission
                )
            }
            composable(NavRoutes.Home.route) {
                HomeScreen(
                    onAppClick = { packageName ->
                        navController.navigate(NavRoutes.AppDetail.createRoute(packageName))
                    },
                    onNavigateToSettings = {
                        navController.navigate(NavRoutes.Settings.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    debriefOpenMode = debriefOpenMode,
                    onDismissDebrief = { debriefOpenMode = DebriefOpenMode.NONE }
                )
            }
            composable(
                route = NavRoutes.AppDetail.route,
                arguments = listOf(navArgument("packageName") {
                    type = NavType.StringType
                })
            ) {
                AppDetailScreen(
                    onNavigateBack = { navController.popBackStack() }
                )
            }
            composable(NavRoutes.History.route) {
                HistoryScreen()
            }
            composable(NavRoutes.Settings.route) {
                SettingsScreen(
                    onNavigateToSummary = {
                        debriefOpenMode = DebriefOpenMode.AUTO
                        navController.navigate(NavRoutes.Home.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                        }
                    }
                )
            }
        }
    }
}
