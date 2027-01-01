package com.ward.expensetracker

import android.animation.ObjectAnimator
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.window.SplashScreenView
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.animation.doOnEnd
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ward.expensetracker.core.presentation.BrandSplashScreen
import com.ward.expensetracker.core.session.AppSessionState
import com.ward.expensetracker.core.session.AppSessionViewModel
import com.ward.expensetracker.feature.auth.presentation.ui.DataSpaceErrorScreen
import com.ward.expensetracker.feature.auth.presentation.ui.DataSpaceLoadingScreen
import com.ward.expensetracker.feature.auth.presentation.ui.GuestLinkingPromptScreen
import com.ward.expensetracker.feature.auth.presentation.viewmodel.CloudAccountViewModel
import com.ward.expensetracker.feature.settings.domain.model.AppThemeMode
import com.ward.expensetracker.feature.settings.domain.repository.PreferencesRepository
import com.ward.expensetracker.feature.settings.presentation.viewmodel.LanguageSwitchViewModel
import com.ward.expensetracker.navigation.DataSpaceScopeRetainerViewModel
import com.ward.expensetracker.navigation.DataSpaceScopedHost
import com.ward.expensetracker.navigation.ExpenseTrackerApp
import com.ward.expensetracker.ui.theme.ExpenseTrackerTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    @Inject
    lateinit var preferencesRepository: PreferencesRepository

    private val languageSwitchViewModel: LanguageSwitchViewModel by viewModels()
    private val appSessionViewModel: AppSessionViewModel by viewModels()
    private val cloudAccountViewModel: CloudAccountViewModel by viewModels()
    private val dataSpaceScopeRetainerViewModel: DataSpaceScopeRetainerViewModel by viewModels()

    private var hasBrandSplashDrawnFirstFrame = false
    private var pendingSplashScreenView: SplashScreenView? = null
    private var activeSplashExitAnimator: ObjectAnimator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_ExpenseTracker)
        super.onCreate(savedInstanceState)

        if (savedInstanceState != null) {
            dataSpaceScopeRetainerViewModel.retainer.seedRestoredState(
                savedStateRegistry.consumeRestoredStateForKey(KEY_DATASPACE_SCOPE)
            )
        }
        savedStateRegistry.unregisterSavedStateProvider(KEY_DATASPACE_SCOPE)
        savedStateRegistry.registerSavedStateProvider(KEY_DATASPACE_SCOPE) {
            dataSpaceScopeRetainerViewModel.retainer.saveToBundle() ?: Bundle()
        }
        appSessionViewModel.ensureStarted()

        val isColdLaunch = savedInstanceState == null
        hasBrandSplashDrawnFirstFrame = false
        pendingSplashScreenView = null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            configureAndroid12SplashExit(isColdLaunch = isColdLaunch)
        }

        enableEdgeToEdge()
        setContent {
            // Cold-launch-only visibility; never persisted across config changes or state restoration.
            var showSplash by remember { mutableStateOf(isColdLaunch) }
            var minSplashElapsed by remember { mutableStateOf(!isColdLaunch) }

            val initialPreferences = remember { preferencesRepository.lastKnownPreferences }
            val preferences by preferencesRepository.preferences.collectAsStateWithLifecycle(
                initialValue = initialPreferences
            )
            val languageSwitchState by languageSwitchViewModel.uiState.collectAsStateWithLifecycle()
            val appSessionState by appSessionViewModel.uiState.collectAsStateWithLifecycle()

            LaunchedEffect(showSplash) {
                if (showSplash) {
                    delay(BRAND_SPLASH_HOLD_MS.milliseconds)
                    minSplashElapsed = true
                }
            }

            LaunchedEffect(showSplash, minSplashElapsed, preferences) {
                if (showSplash && minSplashElapsed && preferences != null) {
                    showSplash = false
                }
            }

            val darkTheme = when (preferences?.themeMode ?: AppThemeMode.SYSTEM) {
                AppThemeMode.SYSTEM -> isSystemInDarkTheme()
                AppThemeMode.LIGHT -> false
                AppThemeMode.DARK -> true
            }

            LaunchedEffect(showSplash, darkTheme) {
                val barStyle = if (showSplash || darkTheme) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(
                    statusBarStyle = barStyle,
                    navigationBarStyle = barStyle
                )
            }

            ExpenseTrackerTheme(darkTheme = darkTheme) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (preferences != null) {
                        SideEffect {
                            if (appSessionState !is AppSessionState.Ready &&
                                dataSpaceScopeRetainerViewModel.retainer.currentScopeKeyOrNull() != null
                            ) {
                                dataSpaceScopeRetainerViewModel.retainer.clearActiveScope()
                            }
                        }

                        when (val session = appSessionState) {
                            AppSessionState.Loading -> {
                                DataSpaceLoadingScreen()
                            }

                            is AppSessionState.GuestLinkingPrompt -> {
                                GuestLinkingPromptScreen(
                                    state = session,
                                    onMoveGuestData = appSessionViewModel::moveGuestDataToAccount,
                                    onStartFresh = appSessionViewModel::startFreshAccountSpace,
                                    onSignOut = appSessionViewModel::signOutFromGate
                                )
                            }

                            is AppSessionState.Error -> {
                                DataSpaceErrorScreen(
                                    state = session,
                                    onRetry = appSessionViewModel::retryInitialization,
                                    onSignOutToLocal = appSessionViewModel::signOutFromGate
                                )
                            }

                            is AppSessionState.Ready -> {
                                DataSpaceScopedHost(
                                    space = session.space,
                                    retainer = dataSpaceScopeRetainerViewModel.retainer
                                ) {
                                    ExpenseTrackerApp(
                                        languageSwitchState = languageSwitchState,
                                        onLanguageSelected = languageSwitchViewModel::requestLanguageSwitch,
                                        onLanguageOverlayEntered = languageSwitchViewModel::onOverlayEntered,
                                        onTargetLocaleDrawn = languageSwitchViewModel::onTargetUiDrawn,
                                        onDismissLanguageSwitchError = languageSwitchViewModel::consumeError,
                                        cloudAccountViewModel = cloudAccountViewModel,
                                        guestAccountNotice = session.guestAccountNotice,
                                        onDismissGuestAccountNotice = appSessionViewModel::dismissGuestDataNotice
                                    )
                                }
                            }
                        }
                    } else if (!showSplash) {
                        Surface(
                            modifier = Modifier.fillMaxSize(),
                            color = MaterialTheme.colorScheme.background
                        ) {}
                    }

                    AnimatedVisibility(
                        visible = showSplash,
                        exit = fadeOut(animationSpec = tween(durationMillis = SPLASH_EXIT_FADE_MS))
                    ) {
                        BrandSplashScreen(
                            onFirstFrameDrawn = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    onBrandSplashFirstFrameDrawn()
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        window?.decorView?.layoutDirection = newConfig.layoutDirection
    }

    override fun onDestroy() {
        activeSplashExitAnimator?.cancel()
        activeSplashExitAnimator = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            pendingSplashScreenView?.remove()
            pendingSplashScreenView = null
        }
        super.onDestroy()
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun configureAndroid12SplashExit(isColdLaunch: Boolean) {
        splashScreen.setOnExitAnimationListener { splashScreenView ->
            if (!isColdLaunch || isFinishing || isDestroyed) {
                splashScreenView.remove()
                return@setOnExitAnimationListener
            }

            if (hasBrandSplashDrawnFirstFrame) {
                crossDissolveSplashView(splashScreenView)
            } else {
                pendingSplashScreenView = splashScreenView
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun onBrandSplashFirstFrameDrawn() {
        hasBrandSplashDrawnFirstFrame = true
        val pending = pendingSplashScreenView ?: return
        pendingSplashScreenView = null
        if (isFinishing || isDestroyed) {
            pending.remove()
            return
        }
        crossDissolveSplashView(pending)
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun crossDissolveSplashView(splashScreenView: SplashScreenView) {
        activeSplashExitAnimator?.cancel()
        val fadeOut = ObjectAnimator.ofFloat(splashScreenView, View.ALPHA, 1f, 0f).apply {
            duration = NATIVE_SPLASH_HANDOFF_FADE_MS
            interpolator = DecelerateInterpolator()
            doOnEnd {
                activeSplashExitAnimator = null
                splashScreenView.remove()
            }
        }
        activeSplashExitAnimator = fadeOut
        fadeOut.start()
    }

    private companion object {
        const val KEY_DATASPACE_SCOPE = "com.ward.expensetracker.DATASPACE_SCOPE"
        const val BRAND_SPLASH_HOLD_MS = 650L
        const val SPLASH_EXIT_FADE_MS = 300
        const val NATIVE_SPLASH_HANDOFF_FADE_MS = 180L
    }
}
