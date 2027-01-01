package com.ward.expensetracker.feature.auth.integration

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Resources
import android.os.Looper
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import com.google.firebase.FirebaseApp
import com.ward.expensetracker.ExpenseTrackerApplication
import com.ward.expensetracker.MainActivity
import com.ward.expensetracker.core.database.ExpenseTrackerDatabase
import com.ward.expensetracker.core.dataspace.TestDataSpaceFactory
import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.AccountBalancesSnapshot
import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.domain.model.Category
import com.ward.expensetracker.domain.model.CategoryType
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.ExpenseTransaction
import com.ward.expensetracker.domain.model.FinancialSummary
import com.ward.expensetracker.domain.model.IncomeTransaction
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.OpeningBalance
import com.ward.expensetracker.domain.model.ReportingRateSnapshot
import com.ward.expensetracker.domain.usecase.CalculateAccountBalancesUseCase
import com.ward.expensetracker.domain.usecase.CalculateFinancialSummaryUseCase
import com.ward.expensetracker.feature.accounts.data.repository.RoomAccountRepository
import com.ward.expensetracker.feature.accounts.data.repository.RoomOpeningBalanceRepository
import com.ward.expensetracker.feature.auth.data.firebase.AndroidFirebaseRuntimeAvailability
import com.ward.expensetracker.feature.auth.data.firebase.FirebaseAuthGateway
import com.ward.expensetracker.feature.auth.data.firebase.FirebaseAuthRepository
import com.ward.expensetracker.feature.auth.data.firebase.FirebaseConfigurationStatus
import com.ward.expensetracker.feature.auth.data.firebase.FirebaseRuntimeAvailability
import com.ward.expensetracker.feature.auth.data.firebase.GatewayAuthOutcome
import com.ward.expensetracker.feature.auth.data.firebase.GoogleCredentialCleaner
import com.ward.expensetracker.feature.auth.data.firebase.PendingLinkCredential
import com.ward.expensetracker.feature.auth.domain.model.AuthError
import com.ward.expensetracker.feature.auth.domain.model.AuthProviderType
import com.ward.expensetracker.feature.auth.domain.model.AuthSessionState
import com.ward.expensetracker.feature.auth.domain.model.CloudAccountUser
import com.ward.expensetracker.feature.auth.domain.model.CloudAvailabilityUnavailableReason
import com.ward.expensetracker.feature.auth.domain.model.GoogleIdTokenOutcome
import com.ward.expensetracker.feature.backup.data.local.RoomBackupRepository
import com.ward.expensetracker.feature.categories.data.repository.RoomCategoryRepository
import com.ward.expensetracker.feature.transactions.data.repository.RoomTransactionRepository
import java.math.BigDecimal
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AuthLocalDataPreservationTest {

    private lateinit var database: ExpenseTrackerDatabase

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder<ExpenseTrackerDatabase>(
            RuntimeEnvironment.getApplication()
        ).setDriver(AndroidSQLiteDriver()).build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun appStartsCleanlyRegardlessOfFirebaseConfigAndLocalFeaturesRemainOperational() {
        val context: Context = ApplicationProvider.getApplicationContext<ExpenseTrackerApplication>()
        val availability = AndroidFirebaseRuntimeAvailability(context)
        val status = availability.checkStatus()

        val hasGoogleAppId = context.resources.getIdentifier(
            "google_app_id",
            "string",
            context.packageName
        ) != 0
        val webClientIdResId = context.resources.getIdentifier(
            "default_web_client_id",
            "string",
            context.packageName
        )

        if (hasGoogleAppId) {
            assertTrue(
                "Expected Configured when google_app_id resource is bundled, got $status",
                status is FirebaseConfigurationStatus.Configured
            )
            if (webClientIdResId != 0) {
                val expectedWebClientId = context.getString(webClientIdResId).trim()
                assertEquals(
                    expectedWebClientId,
                    (status as FirebaseConfigurationStatus.Configured).webClientId
                )
            }
        } else {
            assertEquals(
                FirebaseConfigurationStatus.Unconfigured(CloudAvailabilityUnavailableReason.NOT_CONFIGURED),
                status
            )
        }

        // L2 intentionally defers LocalDataSpaceManager.initialize(...) to L3, so HomeViewModel
        // remains in loading state (CircularProgressIndicator / InfiniteTransition). Pause
        // Choreographer so ShadowPausedLooper.idle() finishes without spinning forever on frames.
        val wasChoreographerPaused = ShadowChoreographer.isPaused()
        ShadowChoreographer.setPaused(true)
        try {
            val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(controller.get().window != null)
            controller.pause().stop().destroy()
        } finally {
            ShadowChoreographer.setPaused(wasChoreographerPaused)
        }
    }

    @Test
    fun runtimeAvailabilityFallsBackToNotConfiguredWhenFirebaseResourcesAreAbsent() {
        val appContext: Context = ApplicationProvider.getApplicationContext<ExpenseTrackerApplication>()
        val existingApps = FirebaseApp.getApps(appContext).toList()
        val savedDefaultOptions = existingApps
            .firstOrNull { it.name == FirebaseApp.DEFAULT_APP_NAME }
            ?.options
        existingApps.forEach { it.delete() }

        val observerScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val baseResources = appContext.resources
            @Suppress("DEPRECATION")
            val firebaseFreeResources = object : Resources(
                baseResources.assets,
                baseResources.displayMetrics,
                baseResources.configuration
            ) {
                override fun getIdentifier(name: String?, defType: String?, defPackage: String?): Int {
                    if (defType == "string" && name in FIREBASE_CONFIG_STRING_KEYS) {
                        return 0
                    }
                    return baseResources.getIdentifier(name, defType, defPackage)
                }
            }
            val isolatedContext = object : ContextWrapper(appContext) {
                override fun getResources(): Resources = firebaseFreeResources
                override fun getApplicationContext(): Context = this
            }

            val availability = AndroidFirebaseRuntimeAvailability(isolatedContext)
            assertEquals(
                FirebaseConfigurationStatus.Unconfigured(CloudAvailabilityUnavailableReason.NOT_CONFIGURED),
                availability.checkStatus()
            )

            val repository = FirebaseAuthRepository(
                runtimeAvailability = availability,
                authGateway = InMemoryFakeAuthGateway(),
                googleCredentialCleaner = object : GoogleCredentialCleaner {
                    override suspend fun clearCredentialState() = Unit
                },
                observerScope = observerScope
            )
            assertEquals(
                AuthSessionState.Unavailable(CloudAvailabilityUnavailableReason.NOT_CONFIGURED),
                repository.sessionState.value
            )
        } finally {
            observerScope.cancel()
            if (savedDefaultOptions != null && FirebaseApp.getApps(appContext).isEmpty()) {
                FirebaseApp.initializeApp(appContext, savedDefaultOptions)
            }
        }
    }

    @Test
    fun roomDataAndFinancialCalculationsStayByteForByteIdenticalAcrossLoginLinkAndLogout() = runBlocking {
        val dataSpaceManager = TestDataSpaceFactory.forDatabase(database)
        val accountRepo = RoomAccountRepository(dataSpaceManager)
        val openingBalanceRepo = RoomOpeningBalanceRepository(dataSpaceManager)
        val categoryRepo = RoomCategoryRepository(dataSpaceManager)
        val transactionRepo = RoomTransactionRepository(dataSpaceManager)
        val backupRepo = RoomBackupRepository(dataSpaceManager)

        val t0 = Instant.parse("2026-12-01T08:00:00Z")
        val t1 = Instant.parse("2026-12-02T10:00:00Z")
        val t2 = Instant.parse("2026-12-03T12:00:00Z")

        val cashAccount = Account(
            id = "acc-cash",
            name = "Cash",
            type = AccountType.CASH,
            currency = Currency.EGP,
            createdAt = t0,
            updatedAt = t0
        )
        val usdAccount = Account(
            id = "acc-usd",
            name = "USD Bank",
            type = AccountType.BANK,
            currency = Currency.USD,
            createdAt = t0,
            updatedAt = t0
        )
        accountRepo.create(cashAccount)
        accountRepo.create(usdAccount)

        openingBalanceRepo.create(
            OpeningBalance(
                id = "ob-cash",
                accountId = cashAccount.id,
                amount = Money(100_000L, Currency.EGP),
                effectiveAt = t0,
                createdAt = t0
            )
        )
        val foodCategory = Category(
            id = "cat-food",
            name = "Food",
            type = CategoryType.EXPENSE,
            createdAt = t0,
            updatedAt = t0
        )
        val salaryCategory = Category(
            id = "cat-salary",
            name = "Salary",
            type = CategoryType.INCOME,
            createdAt = t0,
            updatedAt = t0
        )
        categoryRepo.create(foodCategory)
        categoryRepo.create(salaryCategory)

        transactionRepo.create(
            IncomeTransaction(
                id = "tx-1",
                amount = Money(50_000L, Currency.EGP),
                destinationAccountId = cashAccount.id,
                categoryId = salaryCategory.id,
                reportingRate = ReportingRateSnapshot(
                    currency = Currency.EGP,
                    egpPerUnit = BigDecimal.ONE,
                    recordedAt = t1
                ),
                occurredAt = t1,
                createdAt = t1
            )
        )
        transactionRepo.create(
            ExpenseTransaction(
                id = "tx-2",
                amount = Money(1_000L, Currency.USD),
                reportingRate = ReportingRateSnapshot(
                    currency = Currency.USD,
                    egpPerUnit = BigDecimal("50.00"),
                    recordedAt = t2
                ),
                sourceAccountId = usdAccount.id,
                categoryId = foodCategory.id,
                occurredAt = t2,
                createdAt = t2
            )
        )

        val balancesUseCase = CalculateAccountBalancesUseCase()
        val summaryUseCase = CalculateFinancialSummaryUseCase()

        suspend fun captureRoomAndFinancialState(): Triple<
            com.ward.expensetracker.feature.backup.domain.model.BackupDataSnapshot,
            AccountBalancesSnapshot,
            FinancialSummary
        > {
            val snapshot = backupRepo.readSnapshot(createdAtUtc = 1_765_900_000_000L).data
            val accounts = accountRepo.observeAll().first()
            val openingBalances = openingBalanceRepo.observeAll().first()
            val transactions = transactionRepo.observeAll().first()
            val balances = balancesUseCase(accounts, transactions, openingBalances)
            val summary = summaryUseCase(
                transactions = transactions,
                periodStartInclusive = t0,
                periodEndExclusive = t2.plusSeconds(60)
            )
            return Triple(snapshot, balances, summary)
        }

        val initialBaseline = captureRoomAndFinancialState()

        val authGateway = InMemoryFakeAuthGateway()
        val observerScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val authRepository = FirebaseAuthRepository(
                runtimeAvailability = object : FirebaseRuntimeAvailability {
                    override fun checkStatus(): FirebaseConfigurationStatus =
                        FirebaseConfigurationStatus.Configured(webClientId = "web-client-id")
                },
                authGateway = authGateway,
                googleCredentialCleaner = object : GoogleCredentialCleaner {
                    override suspend fun clearCredentialState() = Unit
                },
                observerScope = observerScope
            )

            // 1. Unauthenticated Local Mode works completely offline.
            assertEquals(AuthSessionState.LocalOnly, authRepository.sessionState.value)

            // 2. Register & sign in via Email/Password -> local Room data MUST remain identical.
            authRepository.registerWithEmail("ward@example.com", "Secret123")
            assertTrue(authRepository.sessionState.value is AuthSessionState.Authenticated)
            assertEquals(initialBaseline, captureRoomAndFinancialState())

            // 3. Link Google provider -> local Room data MUST remain identical.
            authRepository.linkGoogleAccount { GoogleIdTokenOutcome.TokenReceived("token-123") }
            assertEquals(initialBaseline, captureRoomAndFinancialState())

            // 4. Sign out back to Local Mode -> local Room data MUST remain identical.
            authRepository.signOut()
            assertEquals(AuthSessionState.LocalOnly, authRepository.sessionState.value)
            assertEquals(initialBaseline, captureRoomAndFinancialState())
        } finally {
            observerScope.cancel()
        }
    }

    private class InMemoryFakeAuthGateway : FirebaseAuthGateway {
        private val userState = MutableStateFlow<CloudAccountUser?>(null)

        override fun observeCurrentUser(): Flow<CloudAccountUser?> = userState
        override fun currentUser(): CloudAccountUser? = userState.value

        override suspend fun registerWithEmail(
            email: String,
            password: String
        ): GatewayAuthOutcome<CloudAccountUser> {
            val user = CloudAccountUser(
                uid = "uid-1",
                email = email,
                displayName = null,
                isEmailVerified = false,
                providers = setOf(AuthProviderType.EMAIL_PASSWORD)
            )
            userState.value = user
            return GatewayAuthOutcome.Success(user)
        }

        override suspend fun signInWithEmail(
            email: String,
            password: String
        ): GatewayAuthOutcome<CloudAccountUser> = registerWithEmail(email, password)

        override suspend fun signInWithGoogleIdToken(
            idToken: String
        ): GatewayAuthOutcome<CloudAccountUser> = GatewayAuthOutcome.Failure(AuthError.Unexpected)

        override suspend fun linkGoogleIdToken(
            idToken: String
        ): GatewayAuthOutcome<CloudAccountUser> {
            val existing = userState.value ?: return GatewayAuthOutcome.Failure(AuthError.NotSignedIn)
            val updated = existing.copy(providers = existing.providers + AuthProviderType.GOOGLE)
            userState.value = updated
            return GatewayAuthOutcome.Success(updated)
        }

        override suspend fun signInWithEmailAndLinkPending(
            email: String,
            password: String,
            pending: PendingLinkCredential
        ): GatewayAuthOutcome<CloudAccountUser> = GatewayAuthOutcome.Failure(AuthError.Unexpected)

        override suspend fun sendEmailVerification(): GatewayAuthOutcome<Unit> =
            GatewayAuthOutcome.Success(Unit)

        override suspend fun reloadCurrentUser(): GatewayAuthOutcome<CloudAccountUser> =
            userState.value?.let { GatewayAuthOutcome.Success(it) }
                ?: GatewayAuthOutcome.Failure(AuthError.NotSignedIn)

        override suspend fun sendPasswordResetEmail(email: String): GatewayAuthOutcome<Unit> =
            GatewayAuthOutcome.Success(Unit)

        override fun signOut() {
            userState.value = null
        }
    }

    private companion object {
        val FIREBASE_CONFIG_STRING_KEYS = setOf(
            "google_app_id",
            "default_web_client_id",
            "google_api_key",
            "gcm_defaultSenderId",
            "project_id",
            "google_storage_bucket",
            "google_crash_reporting_api_key"
        )
    }
}
