package com.ward.expensetracker.feature.auth.data.firebase

import android.annotation.SuppressLint
import android.content.Context
import com.google.firebase.FirebaseApp
import com.ward.expensetracker.feature.auth.domain.model.CloudAvailabilityUnavailableReason
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

sealed interface FirebaseConfigurationStatus {
    data class Configured(val webClientId: String?) : FirebaseConfigurationStatus
    data class Unconfigured(val reason: CloudAvailabilityUnavailableReason) : FirebaseConfigurationStatus
}

interface FirebaseRuntimeAvailability {
    fun checkStatus(): FirebaseConfigurationStatus
}

@Singleton
class AndroidFirebaseRuntimeAvailability @Inject constructor(
    @ApplicationContext private val context: Context
) : FirebaseRuntimeAvailability {

    override fun checkStatus(): FirebaseConfigurationStatus {
        val app = try {
            FirebaseApp.getApps(context).firstOrNull() ?: FirebaseApp.initializeApp(context)
        } catch (_: IllegalStateException) {
            return FirebaseConfigurationStatus.Unconfigured(
                CloudAvailabilityUnavailableReason.NOT_CONFIGURED
            )
        } catch (_: Exception) {
            return FirebaseConfigurationStatus.Unconfigured(
                CloudAvailabilityUnavailableReason.INITIALIZATION_FAILED
            )
        }

        if (app == null) {
            return FirebaseConfigurationStatus.Unconfigured(
                CloudAvailabilityUnavailableReason.NOT_CONFIGURED
            )
        }

        val webClientId = readGeneratedWebClientId()
        return FirebaseConfigurationStatus.Configured(webClientId = webClientId)
    }

    @SuppressLint("DiscouragedApi")
    private fun readGeneratedWebClientId(): String? {
        val resId = context.resources.getIdentifier(
            DEFAULT_WEB_CLIENT_ID_KEY,
            "string",
            context.packageName
        )
        if (resId == 0) return null
        return runCatching { context.getString(resId).trim() }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() }
    }

    private companion object {
        const val DEFAULT_WEB_CLIENT_ID_KEY = "default_web_client_id"
    }
}
