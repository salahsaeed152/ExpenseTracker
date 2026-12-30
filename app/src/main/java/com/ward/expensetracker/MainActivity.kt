package com.ward.expensetracker

import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ward.expensetracker.core.presentation.BrandSplashScreen
import com.ward.expensetracker.feature.settings.domain.model.AppThemeMode
import com.ward.expensetracker.feature.settings.domain.repository.PreferencesRepository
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            var showSplash by rememberSaveable { mutableStateOf(savedInstanceState == null) }
            var minSplashElapsed by remember { mutableStateOf(savedInstanceState != null) }

            val initialPreferences = remember { preferencesRepository.lastKnownPreferences }
            val preferences by preferencesRepository.preferences.collectAsStateWithLifecycle(
                initialValue = initialPreferences
            )

            LaunchedEffect(showSplash) {
                if (showSplash) {
                    delay(MIN_SPLASH_DURATION_MS.milliseconds)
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
                        ExpenseTrackerApp()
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
                        BrandSplashScreen()
                    }
                }
            }
        }
    }

    private companion object {
        const val MIN_SPLASH_DURATION_MS = 1200L
        const val SPLASH_EXIT_FADE_MS = 300
    }
}
