package com.ward.expensetracker.core.di

import com.ward.expensetracker.feature.auth.data.firebase.AndroidFirebaseAuthGateway
import com.ward.expensetracker.feature.auth.data.firebase.AndroidFirebaseRuntimeAvailability
import com.ward.expensetracker.feature.auth.data.firebase.CredentialManagerGoogleCleaner
import com.ward.expensetracker.feature.auth.data.firebase.FirebaseAuthGateway
import com.ward.expensetracker.feature.auth.data.firebase.FirebaseAuthRepository
import com.ward.expensetracker.feature.auth.data.firebase.FirebaseRuntimeAvailability
import com.ward.expensetracker.feature.auth.data.firebase.GoogleCredentialCleaner
import com.ward.expensetracker.feature.auth.domain.repository.AuthRepository
import com.ward.expensetracker.feature.auth.domain.repository.AuthSessionGuard
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AuthModule {
    @Binds
    @Singleton
    abstract fun bindFirebaseRuntimeAvailability(
        availability: AndroidFirebaseRuntimeAvailability
    ): FirebaseRuntimeAvailability

    @Binds
    @Singleton
    abstract fun bindGoogleCredentialCleaner(
        cleaner: CredentialManagerGoogleCleaner
    ): GoogleCredentialCleaner

    @Binds
    @Singleton
    abstract fun bindFirebaseAuthGateway(
        gateway: AndroidFirebaseAuthGateway
    ): FirebaseAuthGateway

    @Binds
    @Singleton
    abstract fun bindAuthRepository(
        repository: FirebaseAuthRepository
    ): AuthRepository

    @Binds
    @Singleton
    abstract fun bindAuthSessionGuard(
        repository: FirebaseAuthRepository
    ): AuthSessionGuard
}
