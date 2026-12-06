/*
 * AttendSmartly (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.attendsmartly.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import com.agupta07505.attendsmartly.data.preferences.UserPreferences
import com.agupta07505.attendsmartly.ui.components.FloatingBottomNavBar
import com.agupta07505.attendsmartly.ui.screens.analytics.AnalyticsScreen
import com.agupta07505.attendsmartly.ui.screens.analytics.AnalyticsViewModel
import com.agupta07505.attendsmartly.ui.screens.analytics.DetailedReportScreen
import com.agupta07505.attendsmartly.ui.screens.history.AttendanceHistoryScreen
import com.agupta07505.attendsmartly.ui.screens.history.HistoryViewModel
import com.agupta07505.attendsmartly.ui.screens.home.HomeScreen
import com.agupta07505.attendsmartly.ui.screens.home.HomeViewModel
import com.agupta07505.attendsmartly.ui.screens.onboarding.OnboardingScreen
import com.agupta07505.attendsmartly.ui.screens.onboarding.SetupScreen
import com.agupta07505.attendsmartly.ui.screens.settings.SettingsScreen
import com.agupta07505.attendsmartly.ui.screens.settings.SettingsViewModel
import com.agupta07505.attendsmartly.ui.screens.subjectdetails.SubjectDetailScreen
import com.agupta07505.attendsmartly.ui.screens.subjectdetails.SubjectDetailViewModel
import com.agupta07505.attendsmartly.ui.screens.subjects.SubjectsScreen
import com.agupta07505.attendsmartly.ui.screens.subjects.SubjectsViewModel
import com.agupta07505.attendsmartly.ui.screens.timetable.TimetableScreen
import com.agupta07505.attendsmartly.ui.screens.timetable.TimetableViewModel

@Composable
fun NavGraph(
    navController: NavHostController = rememberNavController(),
    userPreferences: UserPreferences,
    onCompleteOnboarding: () -> Unit
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    val showBottomBar = currentRoute in Screen.bottomNavItems.map { it.route }
    val initialRoute = remember { if (!userPreferences.onboardingCompleted) Screen.Onboarding.route else Screen.Home.route }
    val tabOrder = remember { Screen.bottomNavItems.mapIndexed { index, screen -> screen.route to index }.toMap() }

    fun navigateToTab(route: String) {
        if (currentRoute != route) {
            navController.navigate(route) {
                popUpTo(Screen.Home.route) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        NavHost(
            navController = navController,
            startDestination = initialRoute,
            modifier = Modifier.fillMaxSize(),
            enterTransition = {
                val fromTab = tabOrder[initialState.destination.route]
                val toTab = tabOrder[targetState.destination.route]
                if (fromTab != null && toTab != null) {
                    val dir = if (toTab >= fromTab) 1 else -1
                    slideInHorizontally(
                        animationSpec = tween(280, easing = FastOutSlowInEasing),
                        initialOffsetX = { fullWidth -> (fullWidth / 5) * dir }
                    ) + fadeIn(animationSpec = tween(240)) + scaleIn(
                        initialScale = 0.96f,
                        animationSpec = tween(280)
                    )
                } else {
                    slideInHorizontally(
                        animationSpec = tween(280, easing = FastOutSlowInEasing),
                        initialOffsetX = { fullWidth -> fullWidth / 4 }
                    ) + fadeIn(animationSpec = tween(240))
                }
            },
            exitTransition = {
                val fromTab = tabOrder[initialState.destination.route]
                val toTab = tabOrder[targetState.destination.route]
                if (fromTab != null && toTab != null) {
                    val dir = if (toTab >= fromTab) -1 else 1
                    slideOutHorizontally(
                        animationSpec = tween(240, easing = FastOutSlowInEasing),
                        targetOffsetX = { fullWidth -> (fullWidth / 6) * dir }
                    ) + fadeOut(animationSpec = tween(180)) + scaleOut(
                        targetScale = 0.97f,
                        animationSpec = tween(240)
                    )
                } else {
                    slideOutHorizontally(
                        animationSpec = tween(240),
                        targetOffsetX = { fullWidth -> -fullWidth / 8 }
                    ) + fadeOut(animationSpec = tween(180))
                }
            },
            popEnterTransition = {
                val fromTab = tabOrder[initialState.destination.route]
                val toTab = tabOrder[targetState.destination.route]
                if (fromTab != null && toTab != null) {
                    val dir = if (toTab >= fromTab) 1 else -1
                    slideInHorizontally(
                        animationSpec = tween(280, easing = FastOutSlowInEasing),
                        initialOffsetX = { fullWidth -> (fullWidth / 5) * dir }
                    ) + fadeIn(animationSpec = tween(240))
                } else {
                    slideInHorizontally(
                        animationSpec = tween(260, easing = FastOutSlowInEasing),
                        initialOffsetX = { fullWidth -> -fullWidth / 8 }
                    ) + fadeIn(animationSpec = tween(220))
                }
            },
            popExitTransition = {
                val fromTab = tabOrder[initialState.destination.route]
                val toTab = tabOrder[targetState.destination.route]
                if (fromTab != null && toTab != null) {
                    val dir = if (toTab >= fromTab) -1 else 1
                    slideOutHorizontally(
                        animationSpec = tween(240),
                        targetOffsetX = { fullWidth -> (fullWidth / 6) * dir }
                    ) + fadeOut(animationSpec = tween(180))
                } else {
                    slideOutHorizontally(
                        animationSpec = tween(260, easing = FastOutSlowInEasing),
                        targetOffsetX = { fullWidth -> fullWidth / 4 }
                    ) + fadeOut(animationSpec = tween(200))
                }
            }
        ) {
            composable(Screen.Onboarding.route) {
                OnboardingScreen(
                    onFinishOnboarding = {
                        onCompleteOnboarding()
                        navController.navigate(Screen.Home.route) {
                            popUpTo(Screen.Onboarding.route) { inclusive = true }
                        }
                    },
                    onSkip = {
                        onCompleteOnboarding()
                        navController.navigate(Screen.Home.route) {
                            popUpTo(Screen.Onboarding.route) { inclusive = true }
                        }
                    }
                )
            }

            composable(Screen.Setup.route) {
                val settingsVm: SettingsViewModel = getViewModel { app -> SettingsViewModel(app.repository, app.userPreferencesRepository) }
                val subjectsVm: SubjectsViewModel = getViewModel { app -> SubjectsViewModel(app.repository, app.userPreferencesRepository) }
                val prefs by settingsVm.userPreferences.collectAsState()

                SetupScreen(
                    currentApiKey = prefs.geminiApiKey,
                    onSaveApiKey = { key -> settingsVm.updateGeminiApiKey(key) },
                    onSaveSetup = { targetPercent, startDate, endDate, firstSubject, loadDemo ->
                        settingsVm.updateDefaultTargetAttendance(targetPercent)
                        if (startDate.isNotBlank() && endDate.isNotBlank()) {
                            settingsVm.updateSemesterDates(startDate, endDate)
                        }
                        if (loadDemo) {
                            settingsVm.loadDemoData {}
                        }
                        firstSubject?.let { subjectsVm.addSubject(it) }
                        onCompleteOnboarding()
                        navController.navigate(Screen.Home.route) {
                            popUpTo(Screen.Setup.route) { inclusive = true }
                        }
                    },
                    onNavigateToTimetableOcr = {
                        onCompleteOnboarding()
                        navController.navigate(Screen.Timetable.route) {
                            popUpTo(Screen.Setup.route) { inclusive = true }
                        }
                    },
                    onSkipSetup = {
                        onCompleteOnboarding()
                        navController.navigate(Screen.Home.route) {
                            popUpTo(Screen.Setup.route) { inclusive = true }
                        }
                    }
                )
            }

            composable(Screen.Home.route) {
                val homeVm: HomeViewModel = getViewModel { app -> HomeViewModel(app.repository, app.userPreferencesRepository) }
                HomeScreen(
                    viewModel = homeVm,
                    onNavigateToAddSubject = { navigateToTab(Screen.Subjects.route) },
                    onNavigateToAddTimetable = { navigateToTab(Screen.Timetable.route) },
                    onNavigateToSettings = { navController.navigate(Screen.Settings.route) }
                )
            }

            composable(Screen.Timetable.route) {
                val timetableVm: TimetableViewModel = getViewModel { app -> TimetableViewModel(app.repository, app.userPreferencesRepository) }
                TimetableScreen(
                    viewModel = timetableVm,
                    onNavigateBack = {
                        if (!navController.popBackStack()) {
                            navigateToTab(Screen.Home.route)
                        }
                    }
                )
            }

            composable(Screen.Subjects.route) {
                val subjectsVm: SubjectsViewModel = getViewModel { app -> SubjectsViewModel(app.repository, app.userPreferencesRepository) }
                SubjectsScreen(
                    viewModel = subjectsVm,
                    onNavigateToSubjectDetail = { subId ->
                        navController.navigate(Screen.SubjectDetail.createRoute(subId))
                    },
                    onNavigateBack = {
                        if (!navController.popBackStack()) {
                            navigateToTab(Screen.Home.route)
                        }
                    }
                )
            }

            composable(
                route = Screen.SubjectDetail.route,
                arguments = listOf(navArgument("subjectId") { type = NavType.LongType })
            ) { backStackEntry ->
                val subjectId = backStackEntry.arguments?.getLong("subjectId") ?: 0L
                val detailVm: SubjectDetailViewModel = getViewModel { app -> SubjectDetailViewModel(app.repository, subjectId, app.userPreferencesRepository) }
                SubjectDetailScreen(
                    viewModel = detailVm,
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            composable(Screen.Analytics.route) {
                val analyticsVm: AnalyticsViewModel = getViewModel { app -> AnalyticsViewModel(app.repository, app.userPreferencesRepository) }
                AnalyticsScreen(
                    viewModel = analyticsVm,
                    onNavigateToSubjectDetail = { subId ->
                        navController.navigate(Screen.SubjectDetail.createRoute(subId))
                    },
                    onNavigateToDetailedReport = {
                        navController.navigate(Screen.DetailedReport.route)
                    }
                )
            }

            composable(Screen.DetailedReport.route) {
                val analyticsVm: AnalyticsViewModel = getViewModel { app -> AnalyticsViewModel(app.repository, app.userPreferencesRepository) }
                DetailedReportScreen(
                    viewModel = analyticsVm,
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            composable(Screen.History.route) {
                val historyVm: HistoryViewModel = getViewModel { app -> HistoryViewModel(app.repository) }
                AttendanceHistoryScreen(viewModel = historyVm)
            }

            composable(Screen.Settings.route) {
                val settingsVm: SettingsViewModel = getViewModel { app -> SettingsViewModel(app.repository, app.userPreferencesRepository) }
                SettingsScreen(
                    viewModel = settingsVm,
                    onNavigateBack = { navController.popBackStack() }
                )
            }
        }

        AnimatedVisibility(
            visible = showBottomBar,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(
                animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
                initialOffsetY = { it + it / 2 }
            ) + fadeIn(animationSpec = tween(220)),
            exit = slideOutVertically(
                animationSpec = tween(180),
                targetOffsetY = { it + it / 2 }
            ) + fadeOut(animationSpec = tween(150))
        ) {
            FloatingBottomNavBar(
                items = Screen.bottomNavItems,
                currentRoute = currentRoute,
                onSelectRoute = { navigateToTab(it) }
            )
        }
    }
}
