package com.tinhcd.myesalesmanager

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import com.tinhcd.myesalesmanager.core.security.AppLock
import com.tinhcd.myesalesmanager.core.security.AppLockGate
import com.tinhcd.myesalesmanager.core.security.AppLockSettings
import com.tinhcd.myesalesmanager.core.security.canUnlockWithDevice
import com.tinhcd.myesalesmanager.core.security.confirmOwner
import com.tinhcd.myesalesmanager.core.ui.theme.LanguageSettings
import com.tinhcd.myesalesmanager.core.ui.theme.MyeSalesTheme
import com.tinhcd.myesalesmanager.core.ui.theme.ThemeSettings
import com.tinhcd.myesalesmanager.core.ui.theme.isDark
import com.tinhcd.myesalesmanager.domain.model.SessionState
import com.tinhcd.myesalesmanager.domain.repository.AuthRepository
import com.tinhcd.myesalesmanager.feature.approval.LocalRejectReasons
import com.tinhcd.myesalesmanager.navigation.AppNavHost
import com.tinhcd.myesalesmanager.navigation.Destination
import com.tinhcd.myesalesmanager.push.PushRoute
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The least time the splash stays up, so a session restored at once does not make
 * it flash past as a flicker.
 */
private const val SPLASH_MIN_MS = 1_200L

/**
 * The most it waits for the session (mgr-bootstrap is a network call). The splash
 * used to give up after 0.8s and a spinner filled the rest of the wait; past this
 * budget the app now draws a copy of the splash itself instead.
 */
private const val SPLASH_MAX_MS = 8_000L

// A FragmentActivity: the system's unlock prompt (BiometricPrompt) attaches to one.
@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    // singleTop: a notification tapped while the app is open arrives here
    // instead of starting a second copy of the activity.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        PushRoute.from(intent)
    }

    private val rootViewModel: RootViewModel by viewModels()

    @Inject lateinit var themeSettings: ThemeSettings

    @Inject lateinit var appLock: AppLock

    @Inject lateinit var appLockSettings: AppLockSettings

    // Ngôn ngữ: every resource this activity reads comes from a context set to
    // the app's language, not the phone's.
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LanguageSettings.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        PushRoute.from(intent)

        val launchedAt = SystemClock.elapsedRealtime()
        splash.setKeepOnScreenCondition {
            val elapsed = SystemClock.elapsedRealtime() - launchedAt
            elapsed < SPLASH_MIN_MS || (rootViewModel.startDestination.value == null && elapsed < SPLASH_MAX_MS)
        }

        // Every screen opens on the blue brand header, so the status bar icons
        // are always drawn light; the default follows the system theme and
        // put dark icons on the blue in light mode.
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        setContent {
            val mode by themeSettings.mode.collectAsStateWithLifecycle()
            val dark = mode.isDark()
            // The navigation bar follows the app's choice, not the phone's: Tối
            // chosen on a light phone would otherwise put dark buttons on a dark bar.
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
                    navigationBarStyle = SystemBarStyle.auto(
                        android.graphics.Color.TRANSPARENT,
                        android.graphics.Color.TRANSPARENT,
                    ) { dark },
                )
                onDispose {}
            }
            MyeSalesTheme(darkTheme = dark) {
                val start by rootViewModel.startDestination.collectAsStateWithLifecycle()
                val rejectReasons by rootViewModel.rejectReasons.collectAsStateWithLifecycle()
                val locked by appLock.locked.collectAsStateWithLifecycle()
                CompositionLocalProvider(LocalRejectReasons provides rejectReasons) {
                    AppLockGate(locked = locked, onUnlock = ::unlock) {
                        // Test tags readable as resource ids, so an end-to-end test
                        // (.maestro) finds a tab by its tag, not by a label that
                        // also appears on a screen.
                        Box(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
                            when (val destination = start) {
                                null -> SplashHold()
                                else -> AppNavHost(startDestination = destination)
                            }
                        }
                    }
                }
            }
        }

        // With the lock on, the recent-apps view shows no picture of the screen
        // either (Android 13 on), or it would show what the lock hides.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            lifecycleScope.launch {
                appLockSettings.enabled.collect { on -> setRecentsScreenshotEnabled(!on) }
            }
        }
    }

    /**
     * Asks the phone to confirm its owner. With no screen lock left on the
     * phone (removed since the lock was turned on) there is nothing to unlock
     * with, so the lock turns itself off rather than keeping its owner out:
     * removing a screen lock already needed it.
     */
    private fun unlock() {
        if (!canUnlockWithDevice(this)) {
            appLockSettings.set(false)
            appLock.unlocked()
            return
        }
        confirmOwner(
            title = getString(R.string.app_lock_prompt_title),
            subtitle = getString(R.string.app_lock_prompt_subtitle),
        ) { ok -> if (ok) appLock.unlocked() }
    }
}

@HiltViewModel
class RootViewModel @Inject constructor(
    authRepository: AuthRepository,
) : ViewModel() {

    /** For every decision dialog in the app, so no screen has to pass them along. */
    val rejectReasons: StateFlow<List<String>> =
        authRepository.rejectReasons.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _startDestination = MutableStateFlow<Destination?>(null)
    val startDestination: StateFlow<Destination?> = _startDestination.asStateFlow()

    init {
        viewModelScope.launch {
            // Keyed on whether a session exists, not on whether the profile arrived:
            // the shell says so and offers a retry when it did not.
            _startDestination.value = when (authRepository.sessionState.first()) {
                is SessionState.SignedOut -> Destination.Login
                is SessionState.SignedIn -> Destination.Shell
            }
        }
    }
}

/**
 * The splash, drawn by the app: the same background and chart, at the size the
 * system shows it, so passing from one to the other cannot be seen. Only reached
 * when restoring the session outlasts SPLASH_MAX_MS.
 */
@Composable
private fun SplashHold() {
    Box(
        Modifier.fillMaxSize().background(colorResource(R.color.splash_background)),
        contentAlignment = Alignment.Center,
    ) {
        // The system shows ic_splash_logo (the chart at 84%) in a 288dp icon box.
        Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, modifier = Modifier.size(242.dp))
    }
}
