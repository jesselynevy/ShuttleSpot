package com.beg.shuttlespot

// Overview: Defines main activity for the beg shuttlespot area of ShuttleSpot.

// Dependencies used by this file.
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
// Dependencies used by this file.
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.compose.currentBackStackEntryAsState
// Dependencies used by this file.
import androidx.navigation.compose.rememberNavController
import com.beg.shuttlespot.core.ui.components.WaveBackground
import com.beg.shuttlespot.core.ui.components.WaveStyle
import com.beg.shuttlespot.core.ui.theme.ShuttleSpotTheme
import com.beg.shuttlespot.feature.theme.ThemeViewModel
import com.beg.shuttlespot.navigation.AuthRoute
import com.beg.shuttlespot.navigation.MainRoute
import com.beg.shuttlespot.navigation.OnboardingRoute
// Dependencies used by this file.
import com.beg.shuttlespot.navigation.RootRoute
import com.beg.shuttlespot.navigation.ShuttleSpotNavGraph
import dagger.hilt.android.AndroidEntryPoint
import org.maplibre.android.MapLibre
import android.content.Intent
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.handleDeeplinks
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import com.beg.shuttlespot.core.model.NotificationTarget
import com.beg.shuttlespot.core.model.UserRole
import com.beg.shuttlespot.core.notifications.NotificationBuilder
import com.beg.shuttlespot.feature.auth.SessionUiState
import com.beg.shuttlespot.feature.auth.SessionViewModel
import com.beg.shuttlespot.navigation.PassengerFlowRoute
import javax.inject.Inject
import javax.inject.Provider

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject
    lateinit var supabaseClientProvider: Provider<SupabaseClient>

    // Screen to open after the user taps a notification; cleared once handled.
    private val notificationOpens = MutableStateFlow<NotificationOpen?>(null)

    private val authDeepLinks = MutableSharedFlow<Intent>(
        replay = 1,
        extraBufferCapacity = 1,
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleAuthDeepLink(intent)
        if (savedInstanceState == null) handleNotificationIntent(intent)
        MapLibre.getInstance(applicationContext)
        enableEdgeToEdge()
        setContent {
            ShuttleSpotApp(
                authDeepLinks = authDeepLinks,
                notificationOpens = notificationOpens,
                onNotificationHandled = { notificationOpens.value = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAuthDeepLink(intent)
        handleNotificationIntent(intent)
    }

    private fun handleNotificationIntent(intent: Intent?) {
        val name = intent?.getStringExtra(NotificationBuilder.EXTRA_TARGET) ?: return
        val target = runCatching { NotificationTarget.valueOf(name) }.getOrNull() ?: return
        val announcementId = intent.getStringExtra(NotificationBuilder.EXTRA_ANNOUNCEMENT_ID)
        // Remove the extras so the same tap is not handled again.
        intent.removeExtra(NotificationBuilder.EXTRA_TARGET)
        intent.removeExtra(NotificationBuilder.EXTRA_ANNOUNCEMENT_ID)
        if (target == NotificationTarget.NONE) return
        notificationOpens.value = NotificationOpen(target, announcementId)
    }

    private fun handleAuthDeepLink(intent: Intent?) {
        if (intent?.data?.scheme != "shuttlespot") return
        if (intent.data?.host != "auth") return

        if (!BuildConfig.USE_DEMO_DATA) {
            supabaseClientProvider.get().handleDeeplinks(intent)
        }

        authDeepLinks.tryEmit(intent)
    }
}

@Composable
// Renders the shuttle spot app UI section.
private fun ShuttleSpotApp(
    authDeepLinks: Flow<Intent> = emptyFlow(),
    notificationOpens: StateFlow<NotificationOpen?> = MutableStateFlow(null),
    onNotificationHandled: () -> Unit = {},
    themeViewModel: ThemeViewModel = hiltViewModel(),
    sessionViewModel: SessionViewModel = hiltViewModel(),
) {
    val isDarkModeOverride by themeViewModel.isDarkMode.collectAsStateWithLifecycle()
    val darkTheme = isDarkModeOverride ?: isSystemInDarkTheme()

    ShuttleSpotTheme(darkTheme = darkTheme) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            val signInFlow = setOf(AuthRoute.GRAPH, OnboardingRoute.GRAPH)
            val navController = rememberNavController()
            val entry by navController.currentBackStackEntryAsState()
            var hierarchy = entry?.destination?.hierarchy

            val style = when {
                hierarchy == null -> WaveStyle.None
                hierarchy.any { it.route == AuthRoute.WELCOME } -> WaveStyle.Splash
                hierarchy.any { it.route in signInFlow } -> WaveStyle.Auth
                hierarchy.any { it.route == RootRoute.GATE } -> WaveStyle.None
                hierarchy.any { it.route == MainRoute.SHELL } -> WaveStyle.None
                else -> WaveStyle.Main
            }
            WaveBackground(style) { ShuttleSpotNavGraph(navController = navController) }

            LaunchedEffect(navController, authDeepLinks) {
                authDeepLinks.collect { deepLinkIntent ->
                    navController.handleDeepLink(deepLinkIntent)
                }
            }

            LaunchedEffect(navController, notificationOpens) {
                notificationOpens.filterNotNull().collect { open ->
                    // Wait until the user is signed in and inside the app, not on the sign-in screens.
                    navController.currentBackStackEntryFlow.first { entry ->
                        val route = entry.destination.route.orEmpty()
                        route == MainRoute.SHELL || route.startsWith("passenger/")
                    }
                    val ready = sessionViewModel.state.first { it is SessionUiState.Ready } as SessionUiState.Ready
                    onNotificationHandled()
                    // Tracker and announcement screens are passenger-only.
                    if (ready.session?.role != UserRole.PASSENGER) return@collect
                    val route = when (open.target) {
                        NotificationTarget.LIVE_TRIP -> PassengerFlowRoute.LIVE_TRIP
                        NotificationTarget.ANNOUNCEMENT -> open.announcementId
                            ?.let { PassengerFlowRoute.announcementDetail(it) }
                            ?: PassengerFlowRoute.ANNOUNCEMENTS
                        NotificationTarget.NONE -> return@collect
                    }
                    navController.navigate(route) { launchSingleTop = true }
                }
            }
        }
    }
}

/** Screen to open for a tapped notification. */
data class NotificationOpen(
    val target: NotificationTarget,
    val announcementId: String?,
)

@Preview(showBackground = true)
@Composable
// Renders the shuttle spot app preview UI section.
private fun ShuttleSpotAppPreview() {
    ShuttleSpotApp()
}
