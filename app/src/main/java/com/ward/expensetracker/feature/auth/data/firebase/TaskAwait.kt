package com.ward.expensetracker.feature.auth.data.firebase

import com.google.android.gms.tasks.Task
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine

internal suspend fun <T> Task<T>.awaitResult(): T {
    if (isComplete) {
        val error = exception
        return when {
            error != null -> throw error
            isCanceled -> throw CancellationException("Firebase task was cancelled")
            else -> result
        }
    }

    return suspendCancellableCoroutine { continuation ->
        addOnCompleteListener { completedTask ->
            val error = completedTask.exception
            when {
                error != null -> continuation.resumeWithException(error)
                completedTask.isCanceled -> continuation.cancel()
                else -> continuation.resume(completedTask.result)
            }
        }
    }
}
