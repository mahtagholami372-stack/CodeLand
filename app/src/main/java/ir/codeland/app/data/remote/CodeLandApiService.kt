package ir.codeland.app.data.remote

import ir.codeland.app.data.remote.model.CurriculumBundleDto
import ir.codeland.app.data.remote.model.DailyChallengeDto
import ir.codeland.app.data.remote.model.DailyTipDto
import kotlinx.serialization.Serializable
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Headers
import retrofit2.http.POST

interface CodeLandApiService {

    @GET("api/v1/curriculum")
    suspend fun fetchCurriculum(): CurriculumBundleDto

    @GET("api/v1/daily")
    suspend fun fetchDaily(): DailyResponseDto

    @Headers("X-CodeLand-Auth: optional")
    @POST("api/v1/users/session")
    suspend fun createOrResumeSession(
        @Body request: SessionRequestDto
    ): UserSessionResponseDto

    @Headers("X-CodeLand-Auth: required")
    @POST("api/v1/users/session/recovery/bind")
    suspend fun bindGuestRecovery(
        @Body request: BindGuestRecoveryRequestDto = BindGuestRecoveryRequestDto()
    ): BindGuestRecoveryResponseDto

    @Headers("X-CodeLand-Auth: required")
    @POST("api/v1/auth/register")
    suspend fun register(
        @Body request: RegisterRequestDto
    ): AuthResponseDto

    @POST("api/v1/auth/login")
    suspend fun login(
        @Body request: LoginRequestDto
    ): AuthResponseDto

    @Headers("X-CodeLand-Auth: required")
    @POST("api/v1/auth/google/link")
    suspend fun linkGoogleAccount(
        @Body request: GoogleAuthRequestDto
    ): AuthResponseDto

    @POST("api/v1/auth/google/login")
    suspend fun loginWithGoogle(
        @Body request: GoogleAuthRequestDto
    ): AuthResponseDto

    @Headers("X-CodeLand-Auth: required")
    @GET("api/v1/auth/me")
    suspend fun getCurrentUser(): AuthMeResponseDto

    @Headers("X-CodeLand-Auth: required")
    @POST("api/v1/auth/refresh")
    suspend fun refreshToken(): RefreshTokenResponseDto

    @Headers("X-CodeLand-Auth: required")
    @POST("api/v1/auth/logout")
    suspend fun logout(): LogoutResponseDto

    @Headers("X-CodeLand-Auth: required")
    @POST("api/v1/progress/complete-level")
    suspend fun submitLevelCompletion(
        @Body request: CompleteLevelRequestDto
    ): CompleteLevelResponseDto

    @Headers("X-CodeLand-Auth: required")
    @POST("api/v1/iap/verify")
    suspend fun verifyPurchase(
        @Body request: VerifyIapRequestDto
    ): VerifyIapResponseDto
}

@Serializable
data class SessionRequestDto(
    val deviceId: String,
    val displayName: String? = null,
    val recoveryToken: String? = null,
    val bindRecovery: Boolean? = null
)

@Serializable
data class UserSessionResponseDto(
    val user: UserProfileDto,
    val token: String? = null,
    val tokenType: String? = null,
    val expiresAt: String? = null,
    val created: Boolean? = null,
    val recoveryToken: String? = null,
    val recoveryBound: Boolean = false,
    val recoveryMode: String = "compatible"
)

@Serializable
data class BindGuestRecoveryRequestDto(
    val rotate: Boolean = false
)

@Serializable
data class BindGuestRecoveryResponseDto(
    val ok: Boolean,
    val recoveryBound: Boolean = true,
    val recoveryMode: String = "strict",
    val recoveryToken: String? = null,
    val user: UserProfileDto
)

@Serializable
data class RegisterRequestDto(
    val email: String,
    val password: String,
    val displayName: String,
    val deviceId: String,
    val recoveryToken: String? = null
)

@Serializable
data class LoginRequestDto(
    val email: String,
    val password: String
)

@Serializable
data class GoogleAuthRequestDto(
    val idToken: String
)

@Serializable
data class AuthResponseDto(
    val token: String,
    val tokenType: String = "Bearer",
    val expiresAt: String,
    val user: UserProfileDto
)

@Serializable
data class AuthMeResponseDto(
    val user: UserProfileDto
)

@Serializable
data class RefreshTokenResponseDto(
    val token: String,
    val tokenType: String = "Bearer",
    val expiresAt: String
)

@Serializable
data class LogoutResponseDto(
    val ok: Boolean,
    val message: String? = null
)

@Serializable
data class UserEntitlementsDto(
    val adFree: Boolean = false,
    val premiumRegionsUnlocked: Boolean = false,
    val isPro: Boolean = false,
    val proExpiresAt: String? = null,
    val unlimitedHearts: Boolean = false
)

@Serializable
data class UserLearningStateDto(
    val hearts: Int = 5,
    val maxHearts: Int = 5
)

@Serializable
data class UserProfileDto(
    val userId: String,
    val displayName: String,
    val xp: Int,
    val streakDays: Int,
    val completedLevelIds: List<String>,
    val unlockedRegionIds: List<String>,
    val unlockedBadgeIds: List<String>,
    val email: String? = null,
    val googleLinked: Boolean = false,
    val entitlements: UserEntitlementsDto = UserEntitlementsDto(),
    val learningState: UserLearningStateDto = UserLearningStateDto()
)

@Serializable
data class DailyResponseDto(
    val tehranDate: String,
    val tipOfTheDay: DailyTipDto,
    val dailyChallenge: DailyChallengeDto,
    val instagramHandle: String
)

@Serializable
data class CompleteLevelRequestDto(
    val userId: String,
    val levelId: String,
    val answers: List<Int>,
    val usedHint: Boolean = false
)

@Serializable
data class CompleteLevelResponseDto(
    val correctCount: Int,
    val totalQuestions: Int,
    val passed: Boolean,
    val xpEarned: Int,
    val totalXp: Int,
    val streakDays: Int,
    val showInterstitialAd: Boolean,
    val newlyUnlockedBadges: List<String>,
    val newlyUnlockedRegionId: String? = null
)

@Serializable
data class VerifyIapRequestDto(
    val userId: String,
    val store: String,
    val sku: String,
    val purchaseToken: String
)

@Serializable
data class VerifyIapResponseDto(
    val verified: Boolean,
    val adFree: Boolean,
    val premiumRegionsUnlocked: Boolean
)
