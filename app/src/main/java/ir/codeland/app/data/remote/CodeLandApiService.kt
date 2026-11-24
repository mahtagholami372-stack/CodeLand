package ir.codeland.app.data.remote

import ir.codeland.app.data.remote.model.CurriculumBundleDto
import ir.codeland.app.data.remote.model.DailyChallengeDto
import ir.codeland.app.data.remote.model.DailyTipDto
import kotlinx.serialization.Serializable
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST

interface CodeLandApiService {

    @GET("api/v1/curriculum")
    suspend fun fetchCurriculum(): CurriculumBundleDto

    @GET("api/v1/daily")
    suspend fun fetchDaily(): DailyResponseDto

    @POST("api/v1/users/session")
    suspend fun createOrResumeSession(
        @Body request: SessionRequestDto
    ): UserSessionResponseDto

    @POST("api/v1/progress/complete-level")
    suspend fun submitLevelCompletion(
        @Body request: CompleteLevelRequestDto
    ): CompleteLevelResponseDto

    @POST("api/v1/iap/verify")
    suspend fun verifyPurchase(
        @Body request: VerifyIapRequestDto
    ): VerifyIapResponseDto
}

@Serializable
data class SessionRequestDto(
    val deviceId: String,
    val displayName: String? = null
)

@Serializable
data class UserSessionResponseDto(
    val user: UserProfileDto
)

@Serializable
data class UserProfileDto(
    val userId: String,
    val displayName: String,
    val xp: Int,
    val streakDays: Int,
    val completedLevelIds: List<String>,
    val unlockedRegionIds: List<String>,
    val unlockedBadgeIds: List<String>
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
