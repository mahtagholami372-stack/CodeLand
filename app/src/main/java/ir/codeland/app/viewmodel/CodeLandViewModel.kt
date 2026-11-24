package ir.codeland.app.viewmodel

import android.app.Activity
import android.app.Application
import android.media.AudioManager
import android.media.ToneGenerator
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import ir.codeland.app.billing.BillingManager
import ir.codeland.app.data.UserProgressRepository
import ir.codeland.app.data.remote.CodeLandApiClient
import ir.codeland.app.data.remote.CompleteLevelRequestDto
import ir.codeland.app.data.remote.RemoteSessionStore
import ir.codeland.app.data.remote.SessionRequestDto
import ir.codeland.app.data.repository.HybridCurriculumRepository
import ir.codeland.app.model.CurriculumRoot
import ir.codeland.app.model.DailyChallenge
import ir.codeland.app.model.DailyTip
import ir.codeland.app.model.Level
import ir.codeland.app.model.Region
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

 data class LevelCompletionOutcome(
    val passed: Boolean,
    val xpEarned: Int,
    val totalXp: Int?,
    val savedOffline: Boolean,
    val message: String? = null
)

data class CodeLandUiState(
    val regions: List<Region> = emptyList(),
    val dailyTips: List<DailyTip> = emptyList(),
    val dailyChallenges: List<DailyChallenge> = emptyList(),
    val selectedRegionId: String = "html_island",
    val activeLevel: Level? = null,
    val xp: Int = 0,
    val displayName: String = "",
    val streakDays: Int = 0,
    val isPremiumUnlocked: Boolean = false,
    val premiumPriceLabel: String? = null,
    val billingStatusMessage: String? = null,
    val soundEnabled: Boolean = true,
    val isDarkTheme: Boolean = true,
    val completedLevelIds: Set<String> = emptySet(),
    val solvedChallengeIds: Set<String> = emptySet(),
    val selectedTab: Int = 0,
    val isBackendOnline: Boolean = false,
    val backendStatus: String = "در حال اتصال به سرور..."
)

class CodeLandViewModel(application: Application) : AndroidViewModel(application) {

    private val progressRepo = UserProgressRepository(application)
    private val api = CodeLandApiClient.service
    private val sessionStore = RemoteSessionStore(application)
    private val curriculumRepository = HybridCurriculumRepository(
        context = application,
        api = api,
        json = CodeLandApiClient.json
    )

    private val _uiState = MutableStateFlow(CodeLandUiState())
    val uiState: StateFlow<CodeLandUiState> = _uiState.asStateFlow()

    val billingManager = BillingManager(
        context = application,
        scope = viewModelScope,
        onPremiumEntitled = { entitled ->
            viewModelScope.launch {
                progressRepo.setPremiumUnlocked(entitled)
            }
        }
    )

    private val toneGenerator = runCatching {
        ToneGenerator(AudioManager.STREAM_MUSIC, 65)
    }.getOrNull()

    init {
        loadCurriculum()
        observeSavedProgress()
        observeBillingState()
        initializeRemoteSession()
        loadDailyContent()
    }

    private fun applyCurriculum(root: CurriculumRoot) {
        val sortedRegions = root.regions.sortedBy { it.orderIndex }
        _uiState.update { current ->
            current.copy(
                regions = sortedRegions,
                dailyTips = root.dailyTips,
                dailyChallenges = root.dailyChallenges,
                selectedRegionId = current.selectedRegionId.takeIf { id ->
                    sortedRegions.any { it.id == id }
                } ?: sortedRegions.firstOrNull()?.id ?: "html_island"
            )
        }
    }

    private fun loadCurriculum() {
        // Populate the screen immediately from the bundled file; the online copy
        // replaces it when the API is available.
        runCatching { curriculumRepository.loadBundledAssetsCurriculum() }
            .onSuccess(::applyCurriculum)
            .onFailure { error ->
                _uiState.update { it.copy(backendStatus = "خطا در محتوای آفلاین: ${error.message}") }
            }

        viewModelScope.launch {
            val result = curriculumRepository.loadCurriculum(preferRemote = true)
            applyCurriculum(result.curriculum)
            if (result.loadedFromRemote) {
                _uiState.update {
                    it.copy(isBackendOnline = true, backendStatus = "محتوای آموزشی از سرور دریافت شد")
                }
            } else {
                _uiState.update {
                    it.copy(
                        isBackendOnline = false,
                        backendStatus = "حالت آفلاین؛ استفاده از محتوای داخلی"
                    )
                }
            }
        }
    }

    private fun initializeRemoteSession() {
        viewModelScope.launch {
            runCatching {
                api.createOrResumeSession(
                    SessionRequestDto(
                        deviceId = sessionStore.getOrCreateDeviceId()
                    )
                )
            }.onSuccess { response ->
                val user = response.user
                sessionStore.saveUserId(user.userId)
                progressRepo.mergeRemoteProgress(
                    serverXp = user.xp,
                    serverCompletedLevelIds = user.completedLevelIds.toSet()
                )
                _uiState.update { current ->
                    current.copy(
                        displayName = user.displayName,
                        streakDays = user.streakDays,
                        xp = maxOf(current.xp, user.xp),
                        completedLevelIds = current.completedLevelIds + user.completedLevelIds,
                        isBackendOnline = true,
                        backendStatus = "نشست کاربر با سرور برقرار است"
                    )
                }
            }.onFailure { error ->
                _uiState.update { current ->
                    if (current.isBackendOnline) current
                    else current.copy(backendStatus = "اتصال کاربر برقرار نشد؛ حالت آفلاین فعال است")
                }
            }
        }
    }

    private fun loadDailyContent() {
        viewModelScope.launch {
            runCatching { api.fetchDaily() }.onSuccess { response ->
                val tip = response.tipOfTheDay
                val challenge = response.dailyChallenge
                _uiState.update { current ->
                    current.copy(
                        dailyTips = listOf(
                            DailyTip(
                                id = tip.id,
                                titleFa = tip.titleFa,
                                tipFa = tip.tipFa,
                                codeLanguage = tip.codeLanguage,
                                codeSnippet = tip.codeSnippet,
                                shareCaptionFa = tip.shareCaptionFa
                            )
                        ),
                        dailyChallenges = listOf(
                            DailyChallenge(
                                id = challenge.id,
                                regionId = challenge.regionId,
                                xpBonus = challenge.xpBonus,
                                questionFa = challenge.questionFa,
                                codeLanguage = challenge.codeLanguage,
                                codeSnippet = challenge.codeSnippet,
                                optionsFa = challenge.optionsFa,
                                correctIndex = challenge.correctIndex,
                                explanationFa = challenge.explanationFa
                            )
                        )
                    )
                }
            }
        }
    }

    private fun observeSavedProgress() {
        viewModelScope.launch {
            progressRepo.progressFlow.collect { saved ->
                _uiState.update {
                    it.copy(
                        xp = saved.xp,
                        completedLevelIds = saved.completedLevelIds,
                        solvedChallengeIds = saved.solvedChallengeIds,
                        isPremiumUnlocked = saved.isPremiumUnlocked,
                        soundEnabled = saved.soundEnabled,
                        isDarkTheme = saved.isDarkTheme
                    )
                }
            }
        }
    }

    private fun observeBillingState() {
        viewModelScope.launch {
            billingManager.formattedPrice.collect { price ->
                _uiState.update { it.copy(premiumPriceLabel = price) }
            }
        }
        viewModelScope.launch {
            billingManager.billingStatusMessage.collect { msg ->
                _uiState.update { it.copy(billingStatusMessage = msg) }
            }
        }
    }

    fun playTone(success: Boolean = true) {
        if (!_uiState.value.soundEnabled) return
        toneGenerator?.startTone(
            if (success) ToneGenerator.TONE_PROP_ACK else ToneGenerator.TONE_PROP_NACK,
            90
        )
    }

    fun selectTab(index: Int) {
        playTone(true)
        _uiState.update { it.copy(selectedTab = index) }
    }

    fun selectRegion(regionId: String) {
        playTone(true)
        _uiState.update { it.copy(selectedRegionId = regionId) }
    }

    fun openLevel(level: Level) {
        playTone(true)
        _uiState.update { it.copy(activeLevel = level) }
    }

    fun closeLevel() {
        playTone(true)
        _uiState.update { it.copy(activeLevel = null) }
    }

    /** Submit quiz answers to the backend; use local progress as an offline fallback. */
    fun completeLevel(
        level: Level,
        answers: List<Int>,
        usedHint: Boolean,
        onResult: (LevelCompletionOutcome) -> Unit
    ) {
        playTone(true)
        viewModelScope.launch {
            val userId = sessionStore.getUserId()
            if (!userId.isNullOrBlank()) {
                val remoteResult = runCatching {
                    api.submitLevelCompletion(
                        CompleteLevelRequestDto(
                            userId = userId,
                            levelId = level.id,
                            answers = answers,
                            usedHint = usedHint
                        )
                    )
                }

                val response = remoteResult.getOrNull()
                if (response != null) {
                    if (response.passed) {
                        progressRepo.recordRemoteLevelCompletion(level.id, response.totalXp)
                        _uiState.update {
                            it.copy(isBackendOnline = true, backendStatus = "نتیجه آزمون در سرور ثبت شد")
                        }
                        onResult(
                            LevelCompletionOutcome(
                                passed = true,
                                xpEarned = response.xpEarned,
                                totalXp = response.totalXp,
                                savedOffline = false
                            )
                        )
                    } else {
                        onResult(
                            LevelCompletionOutcome(
                                passed = false,
                                xpEarned = 0,
                                totalXp = response.totalXp,
                                savedOffline = false,
                                message = "پاسخ‌های درست کافی نیست. درس را مرور کن و دوباره آزمون بده."
                            )
                        )
                    }
                    return@launch
                }
            }

            // Preserve the existing offline-first behavior if the session or API is unavailable.
            progressRepo.recordLevelCompletion(level.id, level.xpReward)
            _uiState.update {
                it.copy(
                    isBackendOnline = false,
                    backendStatus = "نتیجه روی دستگاه ذخیره شد؛ سرور فعلاً در دسترس نیست"
                )
            }
            onResult(
                LevelCompletionOutcome(
                    passed = true,
                    xpEarned = level.xpReward,
                    totalXp = null,
                    savedOffline = true,
                    message = "نتیجه فعلاً روی دستگاه ذخیره شد."
                )
            )
        }
    }

    fun solveDailyChallenge(challengeId: String, bonusXp: Int) {
        playTone(true)
        viewModelScope.launch {
            progressRepo.recordChallengeSolved(challengeId, bonusXp)
        }
    }

    fun purchasePremiumPack(activity: Activity) {
        playTone(true)
        billingManager.launchPurchaseFlow(activity)
    }

    fun restorePurchases() {
        playTone(true)
        billingManager.queryExistingPurchases()
    }

    fun toggleDemoPremiumOverride() {
        playTone(true)
        viewModelScope.launch {
            progressRepo.setPremiumUnlocked(!_uiState.value.isPremiumUnlocked)
        }
    }

    fun toggleSound() {
        val next = !_uiState.value.soundEnabled
        viewModelScope.launch {
            progressRepo.setSoundEnabled(next)
        }
    }

    fun toggleTheme() {
        playTone(true)
        val next = !_uiState.value.isDarkTheme
        viewModelScope.launch {
            progressRepo.setDarkTheme(next)
        }
    }

    fun resetProgress() {
        playTone(false)
        viewModelScope.launch {
            progressRepo.resetProgress()
        }
    }

    override fun onCleared() {
        billingManager.endConnection()
        toneGenerator?.release()
        super.onCleared()
    }
}
