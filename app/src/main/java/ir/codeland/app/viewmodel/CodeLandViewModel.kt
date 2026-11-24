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
import ir.codeland.app.data.remote.LinkGuestRequestDto
import ir.codeland.app.data.remote.LoginRequestDto
import ir.codeland.app.data.remote.RegisterRequestDto
import ir.codeland.app.data.remote.RemoteSessionStore
import ir.codeland.app.data.remote.SessionRequestDto
import ir.codeland.app.data.remote.UserProfileDto
import retrofit2.HttpException
import java.io.IOException
import ir.codeland.app.data.repository.HybridCurriculumRepository
import ir.codeland.app.model.CurriculumRoot
import ir.codeland.app.model.DailyChallenge
import ir.codeland.app.model.DailyTip
import ir.codeland.app.model.Level
import ir.codeland.app.model.Region
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.CancellationException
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
    val accountEmail: String? = null,
    val hasValidSession: Boolean = false,
    val isSessionInitialized: Boolean = false,
    val requiresSignIn: Boolean = false,
    val isAccountActionInProgress: Boolean = false,
    val accountMessage: String? = null,
    val accountMessageIsError: Boolean = false,
    val isBackendOnline: Boolean = false,
    val backendStatus: String = "در حال اتصال به سرور..."
)

class CodeLandViewModel(application: Application) : AndroidViewModel(application) {

    private val progressRepo = UserProgressRepository(application)
    private val sessionStore = RemoteSessionStore(application)
    private val api = CodeLandApiClient.createService {
        sessionStore.getToken()
    }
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
            // Restore the last local progress bucket before network access.
            // This keeps progress available if the device starts offline.
            val savedUserId = sessionStore.getUserId()
            if (!savedUserId.isNullOrBlank()) {
                progressRepo.activateAccount(
                    userId = savedUserId,
                    importLegacyGuest = false
                )
            }

            val savedToken = sessionStore.getToken()

            // First, restore an existing authenticated session.
            if (!savedToken.isNullOrBlank()) {
                try {
                    val response = api.getCurrentUser()
                    applyRemoteUser(
                        user = response.user,
                        hasValidToken = true
                    )
                    return@launch
                } catch (error: HttpException) {
                    if (error.code() != 401) {
                        // Server responded, but session verification failed.
                        // Keep the saved token so a temporary/server-side issue
                        // cannot accidentally sign the user out.
                        _uiState.update { current ->
                            current.copy(
                                isSessionInitialized = true,
                                isBackendOnline = true,
                                backendStatus = "اعتبارسنجی نشست با خطای سرور روبه‌رو شد؛ توکن حفظ شد"
                            )
                        }
                        return@launch
                    }

                    // Only an explicit 401 makes us discard this token.
                    sessionStore.clearToken()
                } catch (error: Exception) {
                    // Network or other unexpected failure: retain the token.
                    _uiState.update { current ->
                        current.copy(
                            isSessionInitialized = true,
                            isBackendOnline = false,
                            backendStatus = "سرور در دسترس نیست؛ اطلاعات ورود حفظ شد و حالت آفلاین فعال است"
                        )
                    }
                    return@launch
                }
            }

            // No token exists (or the server rejected it). Try to resume
            // this installation's guest session.
            try {
                val response = api.createOrResumeSession(
                    SessionRequestDto(
                        deviceId = sessionStore.getOrCreateDeviceId()
                    )
                )

                val token = response.token
                if (!token.isNullOrBlank()) {
                    sessionStore.saveToken(token, response.expiresAt)
                }

                applyRemoteUser(
                    user = response.user,
                    hasValidToken = !token.isNullOrBlank()
                )
            } catch (error: HttpException) {
                if (error.code() == 409) {
                    // The device belongs to a linked personal account.
                    // Do not create or activate another guest account.
                    sessionStore.clearToken()

                    _uiState.update { current ->
                        current.copy(
                            accountEmail = null,
                            hasValidSession = false,
                            requiresSignIn = true,
                            isSessionInitialized = true,
                            isBackendOnline = true,
                            backendStatus = "این دستگاه به یک حساب شخصی متصل است؛ برای ادامه وارد شوید"
                        )
                    }
                } else {
                    _uiState.update { current ->
                        current.copy(
                            hasValidSession = false,
                            requiresSignIn = false,
                            isSessionInitialized = true,
                            isBackendOnline = true,
                            backendStatus = "برقراری نشست با خطای سرور روبه‌رو شد"
                        )
                    }
                }
            } catch (error: Exception) {
                // Do not clear credentials or create a replacement account
                // on a network/unknown failure.
                _uiState.update { current ->
                    current.copy(
                        isSessionInitialized = true,
                        isBackendOnline = false,
                        backendStatus = "اتصال کاربر برقرار نشد؛ حالت آفلاین فعال است"
                    )
                }
            }
        }
    }

    private suspend fun applyRemoteUser(
        user: UserProfileDto,
        hasValidToken: Boolean,
        importGuestProgress: Boolean = user.email.isNullOrBlank()
    ) {
        sessionStore.saveUserId(user.userId)

        progressRepo.activateAccount(
            userId = user.userId,
            importLegacyGuest = importGuestProgress
        )

        progressRepo.mergeRemoteProgress(
            serverXp = user.xp,
            serverCompletedLevelIds = user.completedLevelIds.toSet()
        )

        val isLinkedAccount = !user.email.isNullOrBlank()

        _uiState.update { current ->
            current.copy(
                displayName = user.displayName,
                streakDays = user.streakDays,
                xp = user.xp,
                completedLevelIds = user.completedLevelIds.toSet(),
                accountEmail = user.email,
                isSessionInitialized = true,
                hasValidSession = hasValidToken,
                requiresSignIn = false,
                isBackendOnline = true,
                backendStatus = when {
                    isLinkedAccount -> "حساب کاربری با موفقیت بازیابی شد"
                    hasValidToken -> "نشست مهمان با موفقیت بازیابی شد"
                    else -> "نشست برقرار است؛ احراز هویت هنوز فعال نشده"
                }
            )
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

    private fun accountErrorMessage(error: Exception): String {
        return when (error) {
            is HttpException -> when (error.code()) {
                400 -> "اطلاعات واردشده معتبر نیست؛ ایمیل و رمز عبور را بررسی کن"
                401 -> "ایمیل یا رمز عبور اشتباه است، یا نشست مهمان اعتبار ندارد"
                409 -> "این ایمیل قبلاً ثبت شده یا این حساب قبلاً به ایمیل متصل شده است"
                else -> "خطای سرور (${error.code()})؛ دوباره تلاش کن"
            }
            is IOException -> "اتصال اینترنت برقرار نیست؛ اطلاعات محلی حفظ شده‌اند"
            else -> "خطای غیرمنتظره در عملیات حساب کاربری"
        }
    }

    private fun reportAccountError(error: Exception) {
        val message = accountErrorMessage(error)

        _uiState.update { current ->
            current.copy(
                isAccountActionInProgress = false,
                accountMessage = message,
                accountMessageIsError = true,
                isBackendOnline = error !is IOException,
                backendStatus = message
            )
        }
    }

    fun clearAccountMessage() {
        _uiState.update {
            it.copy(
                accountMessage = null,
                accountMessageIsError = false
            )
        }
    }

    /**
     * Convert the current guest account into a personal account.
     * The backend keeps the existing guest user ID and server progress.
     */
    fun linkGuestAccount(email: String, password: String) {
        val normalizedEmail = email.trim().lowercase()
        val current = _uiState.value

        if (normalizedEmail.isBlank() || password.length < 6) {
            _uiState.update {
                it.copy(
                    accountMessage = "ایمیل معتبر و رمز عبور حداقل ۶ کاراکتری وارد کن",
                    accountMessageIsError = true
                )
            }
            return
        }

        if (!current.hasValidSession ||
            current.requiresSignIn ||
            !current.accountEmail.isNullOrBlank()
        ) {
            _uiState.update {
                it.copy(
                    accountMessage = "نشست مهمان معتبر نیست؛ ابتدا وارد حساب کاربری شو",
                    accountMessageIsError = true
                )
            }
            return
        }

        if (current.isAccountActionInProgress) return

        _uiState.update {
            it.copy(
                isAccountActionInProgress = true,
                accountMessage = null,
                accountMessageIsError = false
            )
        }

        viewModelScope.launch {
            try {
                val response = api.linkGuest(
                    LinkGuestRequestDto(
                        email = normalizedEmail,
                        password = password
                    )
                )

                sessionStore.saveToken(response.token, response.expiresAt)

                applyRemoteUser(
                    user = response.user,
                    hasValidToken = true
                )

                _uiState.update {
                    it.copy(
                        isAccountActionInProgress = false,
                        accountMessage = "حساب مهمان با موفقیت به حساب شخصی تبدیل شد",
                        accountMessageIsError = false,
                        isBackendOnline = true
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                reportAccountError(error)
            }
        }
    }

    /**
     * Authenticate an existing personal account.
     * Local progress remains stored in its own account profile.
     */
    /**
     * Create a new personal account using email and password.
     * Import the current local guest progress into the newly created profile.
     */
    fun registerAccount(
        displayName: String,
        email: String,
        password: String
    ) {
        val current = _uiState.value
        val cleanName = displayName.trim()
        val cleanEmail = email.trim().lowercase()

        if (cleanName.isBlank() || cleanEmail.isBlank() || password.length < 6) {
            _uiState.update {
                it.copy(
                    accountMessage = "نام، ایمیل معتبر و رمز عبور حداقل ۶ کاراکتری وارد کن",
                    accountMessageIsError = true
                )
            }
            return
        }

        if (current.hasValidSession) {
            _uiState.update {
                it.copy(
                    accountMessage = "برای حفظ حساب مهمان از گزینه ساخت حساب با حفظ پیشرفت استفاده کن",
                    accountMessageIsError = true
                )
            }
            return
        }

        if (current.requiresSignIn) {
            _uiState.update {
                it.copy(
                    accountMessage = "این دستگاه به حساب قبلی متصل است؛ ابتدا با همان حساب وارد شو",
                    accountMessageIsError = true
                )
            }
            return
        }

        if (current.isAccountActionInProgress) return

        _uiState.update {
            it.copy(
                isAccountActionInProgress = true,
                accountMessage = null,
                accountMessageIsError = false
            )
        }

        viewModelScope.launch {
            try {
                val response = api.register(
                    RegisterRequestDto(
                        email = cleanEmail,
                        password = password,
                        displayName = cleanName,
                        deviceId = sessionStore.getOrCreateDeviceId()
                    )
                )

                sessionStore.saveToken(response.token, response.expiresAt)

                applyRemoteUser(
                    user = response.user,
                    hasValidToken = true,
                    importGuestProgress = true
                )

                _uiState.update {
                    it.copy(
                        isAccountActionInProgress = false,
                        accountMessage = "حساب کاربری با موفقیت ساخته شد و پیشرفت محلی منتقل شد",
                        accountMessageIsError = false,
                        isBackendOnline = true
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                reportAccountError(error)
            }
        }
    }

    fun login(email: String, password: String) {
        val normalizedEmail = email.trim().lowercase()

        if (normalizedEmail.isBlank() || password.isBlank()) {
            _uiState.update {
                it.copy(
                    accountMessage = "ایمیل و رمز عبور را وارد کن",
                    accountMessageIsError = true
                )
            }
            return
        }

        if (_uiState.value.isAccountActionInProgress) return

        _uiState.update {
            it.copy(
                isAccountActionInProgress = true,
                accountMessage = null,
                accountMessageIsError = false
            )
        }

        viewModelScope.launch {
            try {
                val response = api.login(
                    LoginRequestDto(
                        email = normalizedEmail,
                        password = password
                    )
                )

                sessionStore.saveToken(response.token, response.expiresAt)

                applyRemoteUser(
                    user = response.user,
                    hasValidToken = true
                )

                _uiState.update {
                    it.copy(
                        isAccountActionInProgress = false,
                        accountMessage = "با موفقیت وارد حساب شدی",
                        accountMessageIsError = false,
                        isBackendOnline = true
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                reportAccountError(error)
            }
        }
    }

    /**
     * Log out locally even if the network is unavailable.
     * Keep userId so this account's local progress remains accessible.
     */
    fun logout() {
        if (_uiState.value.isAccountActionInProgress) return

        val hadToken = !sessionStore.getToken().isNullOrBlank()

        _uiState.update {
            it.copy(
                isAccountActionInProgress = true,
                accountMessage = null,
                accountMessageIsError = false
            )
        }

        viewModelScope.launch {
            val remoteLogoutConfirmed = if (hadToken) {
                try {
                    api.logout().ok
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    false
                }
            } else {
                false
            }

            // Do not clear userId or local progress.
            sessionStore.clearToken()

            _uiState.update { current ->
                current.copy(
                    accountEmail = null,
                    hasValidSession = false,
                    requiresSignIn = true,
                    isAccountActionInProgress = false,
                    accountMessage = if (remoteLogoutConfirmed) {
                        "از حساب کاربری خارج شدی؛ پیشرفت محلی حفظ شده است"
                    } else {
                        "خروج از این دستگاه انجام شد؛ لغو نشست در سرور تأیید نشد"
                    },
                    accountMessageIsError = false,
                    isBackendOnline = if (hadToken) {
                        remoteLogoutConfirmed
                    } else {
                        current.isBackendOnline
                    },
                    backendStatus = if (remoteLogoutConfirmed) {
                        "خروج از حساب با موفقیت انجام شد"
                    } else {
                        "توکن از دستگاه پاک شد؛ نشست سرور تأیید نشده است"
                    }
                )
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
