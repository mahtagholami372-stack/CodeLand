package ir.codeland.app.viewmodel

import ir.codeland.app.data.remote.BindGuestRecoveryRequestDto

import android.app.Activity
import android.app.Application
import android.media.AudioManager
import android.media.ToneGenerator
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import ir.codeland.app.billing.BillingManager
import ir.codeland.app.data.UserProgressRepository
import ir.codeland.app.data.ReviewItem
import ir.codeland.app.data.remote.CodeLandApiClient
import ir.codeland.app.data.remote.CompleteLevelRequestDto
import ir.codeland.app.data.remote.LoginRequestDto
import ir.codeland.app.data.remote.GoogleAuthRequestDto
import ir.codeland.app.data.remote.RegisterRequestDto
import ir.codeland.app.data.remote.RemoteSessionStore
import ir.codeland.app.data.remote.SessionRequestDto
import ir.codeland.app.data.remote.UserProfileDto
import org.json.JSONObject
import retrofit2.HttpException
import java.io.IOException
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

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
    val isAdFree: Boolean = false,
    val isPro: Boolean = false,
    val proExpiresAt: String? = null,
    val unlimitedHearts: Boolean = false,
    val hearts: Int = 5,
    val maxHearts: Int = 5,
    val premiumPriceLabel: String? = null,
    val billingStatusMessage: String? = null,
    val soundEnabled: Boolean = true,
    val isDarkTheme: Boolean = true,
    val completedLevelIds: Set<String> = emptySet(),
    val solvedChallengeIds: Set<String> = emptySet(),
    val reviewItems: List<ReviewItem> = emptyList(),
    val selectedTab: Int = 0,
    val accountEmail: String? = null,
    val googleLinked: Boolean = false,
    val isGoogleLinkPending: Boolean = false,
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
    private var pendingGoogleLinkIdToken: String? = null
    private var pendingGoogleLinkEmail: String? = null
    private val tokenRefreshMutex = Mutex()
    private val tokenRefreshWindowMs = 7L * 24 * 60 * 60 * 1000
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


    private fun parseTokenExpiryMillis(value: String): Long? {
        val formatter = SimpleDateFormat(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            Locale.US
        ).apply {
            isLenient = false
            timeZone = TimeZone.getTimeZone("UTC")
        }

        val position = ParsePosition(0)
        val parsed = formatter.parse(value, position) ?: return null
        return parsed.time.takeIf { position.index == value.length }
    }

    private suspend fun refreshTokenIfNeeded(): Boolean =
        tokenRefreshMutex.withLock {
            if (sessionStore.getToken().isNullOrBlank()) {
                return@withLock false
            }

            val expiryText = sessionStore.getTokenExpiresAt()
                ?: return@withLock false
            val expiryMillis = parseTokenExpiryMillis(expiryText)
                ?: return@withLock false

            val remaining = expiryMillis - System.currentTimeMillis()
            if (remaining > tokenRefreshWindowMs) {
                return@withLock false
            }

            val response = api.refreshToken()
            require(response.token.isNotBlank()) {
                "Server returned an empty refreshed token."
            }
            require(response.expiresAt.isNotBlank()) {
                "Server returned an empty token expiration."
            }

            sessionStore.saveToken(response.token, response.expiresAt)
            true
        }

    /**
     * Refresh the session when the app returns to the foreground.
     * Network/server failures preserve the existing encrypted token.
     */
    fun refreshSessionIfNeeded() {
        if (!_uiState.value.isSessionInitialized) return

        viewModelScope.launch {
            try {
                val refreshed = refreshTokenIfNeeded()
                if (refreshed) {
                    _uiState.update {
                        it.copy(
                            isBackendOnline = true,
                            backendStatus = "نشست کاربری با موفقیت تمدید شد"
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: HttpException) {
                if (error.code() == 401) {
                    sessionStore.clearToken()
                    initializeRemoteSession()
                } else {
                    _uiState.update {
                        it.copy(
                            isBackendOnline = true,
                            backendStatus = "تمدید نشست با خطای سرور روبه‌رو شد؛ توکن حفظ شد"
                        )
                    }
                }
            } catch (_: IOException) {
                _uiState.update {
                    it.copy(
                        isBackendOnline = false,
                        backendStatus = "اتصال برقرار نیست؛ توکن ذخیره‌شده حفظ شد"
                    )
                }
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        backendStatus = "تمدید نشست ناموفق بود؛ اطلاعات ورود حفظ شد"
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
                    // Refresh before verifying the session if it is near expiration.
                    refreshTokenIfNeeded()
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
                val deviceId = sessionStore.getOrCreateDeviceId()
                val response = api.createOrResumeSession(
                    SessionRequestDto(
                        deviceId = deviceId,
                        recoveryToken = sessionStore.getRecoveryToken(deviceId),
                        bindRecovery = true
                    )
                )

                val token = response.token
                if (!token.isNullOrBlank()) {
                    sessionStore.saveToken(token, response.expiresAt)
                }
                if (!response.recoveryToken.isNullOrBlank()) {
                    sessionStore.saveRecoveryToken(deviceId, response.recoveryToken)
                }
                sessionStore.markGuestRecoveryBound(deviceId, response.recoveryBound)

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
                    googleLinked = false,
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

        if (hasValidToken && user.email.isNullOrBlank()) {
            val deviceId = sessionStore.getOrCreateDeviceId()
            val storedRecoveryToken = sessionStore.getRecoveryToken(deviceId)
            if (!sessionStore.isGuestRecoveryBound(deviceId) || storedRecoveryToken.isNullOrBlank()) {
                try {
                    val recovery = api.bindGuestRecovery(
                        BindGuestRecoveryRequestDto(rotate = storedRecoveryToken.isNullOrBlank())
                    )
                    if (!recovery.recoveryToken.isNullOrBlank()) {
                        sessionStore.saveRecoveryToken(deviceId, recovery.recoveryToken)
                    }
                    sessionStore.markGuestRecoveryBound(deviceId, recovery.recoveryBound)
                } catch (_: Exception) {
                    // Keep the valid Bearer session. The next authenticated bootstrap retries binding.
                }
            }
        }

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
                isPremiumUnlocked = user.entitlements.premiumRegionsUnlocked,
                isAdFree = user.entitlements.adFree,
                isPro = user.entitlements.isPro,
                proExpiresAt = user.entitlements.proExpiresAt,
                unlimitedHearts = user.entitlements.unlimitedHearts,
                hearts = user.learningState.hearts,
                maxHearts = user.learningState.maxHearts,
                accountEmail = user.email,
                googleLinked = user.googleLinked,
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
                        reviewItems = saved.reviewItems,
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
            is HttpException -> {
                val body = runCatching {
                    error.response()?.errorBody()?.string().orEmpty()
                }.getOrDefault("")

                val serverMessage = runCatching {
                    val json = JSONObject(body)
                    listOf("error", "message", "detail")
                        .map { json.optString(it).trim() }
                        .firstOrNull { it.isNotEmpty() && it != "null" }
                }.getOrNull()

                val readableBody = body
                    .replace(Regex("<[^>]*>"), " ")
                    .replace(Regex("\\s+"), " ")
                    .trim()
                    .take(240)

                serverMessage ?: readableBody.takeIf { it.isNotEmpty() }
                    ?: "Server rejected the request (HTTP ${error.code()})"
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
                val deviceId = sessionStore.getOrCreateDeviceId()
                val response = api.register(
                    RegisterRequestDto(
                        email = normalizedEmail,
                        password = password,
                        displayName = current.displayName.trim(),
                        deviceId = deviceId,
                        recoveryToken = sessionStore.getRecoveryToken(deviceId)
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
                val deviceId = sessionStore.getOrCreateDeviceId()
                val response = api.register(
                    RegisterRequestDto(
                        email = cleanEmail,
                        password = password,
                        displayName = cleanName,
                        deviceId = deviceId,
                        recoveryToken = sessionStore.getRecoveryToken(deviceId)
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
                val pendingGoogleToken = pendingGoogleLinkIdToken
                val pendingGoogleEmail = pendingGoogleLinkEmail

                if (
                    !pendingGoogleToken.isNullOrBlank() &&
                    !pendingGoogleEmail.isNullOrBlank() &&
                    pendingGoogleEmail != normalizedEmail
                ) {
                    _uiState.update { current ->
                        current.copy(
                            isAccountActionInProgress = false,
                            isGoogleLinkPending = true,
                            accountMessage = "برای اتصال Google باید با ایمیل $pendingGoogleEmail وارد شوی.",
                            accountMessageIsError = true
                        )
                    }
                    return@launch
                }

                val response = api.login(
                    LoginRequestDto(
                        email = normalizedEmail,
                        password = password
                    )
                )

                // Authenticate the existing CodeLand account first.
                sessionStore.saveToken(response.token, response.expiresAt)

                applyRemoteUser(
                    user = response.user,
                    hasValidToken = true
                )

                if (!pendingGoogleToken.isNullOrBlank()) {
                    val linkResponse = try {
                        // This request now carries the authenticated CodeLand Bearer token.
                        api.linkGoogleAccount(
                            GoogleAuthRequestDto(idToken = pendingGoogleToken)
                        )
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (linkError: Exception) {
                        pendingGoogleLinkIdToken = null
                        pendingGoogleLinkEmail = null

                        _uiState.update { current ->
                            current.copy(
                                isAccountActionInProgress = false,
                                isGoogleLinkPending = false,
                                accountMessage = "وارد حساب شدی، اما اتصال Google ناموفق بود: ${accountErrorMessage(linkError)}",
                                accountMessageIsError = true,
                                isBackendOnline = linkError !is IOException
                            )
                        }
                        return@launch
                    }

                    sessionStore.saveToken(
                        linkResponse.token,
                        linkResponse.expiresAt
                    )

                    pendingGoogleLinkIdToken = null
                    pendingGoogleLinkEmail = null

                    applyRemoteUser(
                        user = linkResponse.user,
                        hasValidToken = true,
                        importGuestProgress = false
                    )

                    _uiState.update {
                        it.copy(
                            isAccountActionInProgress = false,
                            isGoogleLinkPending = false,
                            accountMessage = "حساب Google با موفقیت به حساب فعلی متصل شد",
                            accountMessageIsError = false,
                            isBackendOnline = true
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            isAccountActionInProgress = false,
                            isGoogleLinkPending = false,
                            accountMessage = "با موفقیت وارد حساب شدی",
                            accountMessageIsError = false,
                            isBackendOnline = true
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                reportAccountError(error)
            }
        }
    }

    /**
     * Link Google to the currently authenticated email/password account.
     * The backend attaches Google to the existing userId.
     */
    fun linkGoogleToCurrentAccount(idToken: String, googleEmail: String) {
        if (idToken.isBlank()) {
            _uiState.update {
                it.copy(
                    accountMessage = "توکن Google معتبر نیست",
                    accountMessageIsError = true
                )
            }
            return
        }

        val current = _uiState.value
        val currentEmail = current.accountEmail?.trim()?.lowercase()
        val selectedGoogleEmail = googleEmail.trim().lowercase()

        if (!current.hasValidSession || current.requiresSignIn ||
            currentEmail.isNullOrBlank()
        ) {
            _uiState.update {
                it.copy(
                    accountMessage = "ابتدا با ایمیل و رمز عبور وارد حساب خود شو",
                    accountMessageIsError = true
                )
            }
            return
        }

        if (selectedGoogleEmail.isBlank() || selectedGoogleEmail != currentEmail) {
            _uiState.update {
                it.copy(
                    accountMessage = "ایمیل Google باید با ایمیل حساب CodeLand یکسان باشد",
                    accountMessageIsError = true
                )
            }
            return
        }

        if (current.googleLinked) {
            _uiState.update {
                it.copy(
                    accountMessage = "حساب Google از قبل متصل است",
                    accountMessageIsError = false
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
                val response = api.linkGoogleAccount(
                    GoogleAuthRequestDto(idToken = idToken)
                )

                sessionStore.saveToken(response.token, response.expiresAt)

                applyRemoteUser(
                    user = response.user,
                    hasValidToken = true,
                    importGuestProgress = false
                )

                _uiState.update {
                    it.copy(
                        isAccountActionInProgress = false,
                        accountMessage = "حساب Google با موفقیت به حساب فعلی متصل شد",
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
     * Link Google to the active guest account, or sign into an already-linked
     * Google account. Linking keeps the existing server userId and progress.
     */
    fun authenticateWithGoogle(idToken: String, googleEmail: String = "") {
        if (idToken.isBlank()) {
            _uiState.update {
                it.copy(
                    accountMessage = "توکن Google معتبر نیست",
                    accountMessageIsError = true
                )
            }
            return
        }

        val current = _uiState.value
        if (current.isAccountActionInProgress) return

        val linkGuest = current.hasValidSession &&
            !current.requiresSignIn &&
            current.accountEmail.isNullOrBlank()

        _uiState.update {
            it.copy(
                isAccountActionInProgress = true,
                accountMessage = null,
                accountMessageIsError = false
            )
        }

        viewModelScope.launch {
            try {
                val request = GoogleAuthRequestDto(idToken = idToken)
                val response = if (linkGuest) {
                    api.linkGoogleAccount(request)
                } else {
                    api.loginWithGoogle(request)
                }

                sessionStore.saveToken(response.token, response.expiresAt)
                pendingGoogleLinkIdToken = null
                pendingGoogleLinkEmail = null

                applyRemoteUser(
                    user = response.user,
                    hasValidToken = true,
                    importGuestProgress = false
                )

                _uiState.update {
                    it.copy(
                        isAccountActionInProgress = false,
                        isGoogleLinkPending = false,
                        accountMessage = if (linkGuest) {
                            "حساب Google متصل شد؛ پیشرفت حساب مهمان حفظ شد"
                        } else {
                            "با حساب Google وارد شدی"
                        },
                        accountMessageIsError = false,
                        isBackendOnline = true
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: HttpException) {
                if (!linkGuest && error.code() == 409 && googleEmail.isNotBlank()) {
                    // Keep the Google token until the owner authenticates the existing CodeLand account.
                    pendingGoogleLinkIdToken = idToken
                    pendingGoogleLinkEmail = googleEmail.trim().lowercase()

                    _uiState.update {
                        it.copy(
                            isAccountActionInProgress = false,
                            isGoogleLinkPending = true,
                            accountMessage = "این ایمیل از قبل حساب CodeLand دارد. رمز عبور همان حساب را وارد کن و دکمه ورود را بزن تا Google به آن متصل شود.",
                            accountMessageIsError = true,
                            isBackendOnline = true
                        )
                    }
                } else {
                    reportAccountError(error)
                }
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
                    googleLinked = false,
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
            // Save incorrect answers for the account's review schedule.
            progressRepo.recordIncorrectAnswers(level, answers)

            val userId = sessionStore.getUserId()
            var useOfflineFallback = userId.isNullOrBlank()

            if (!userId.isNullOrBlank()) {
                try {
                    val response = api.submitLevelCompletion(
                        CompleteLevelRequestDto(
                            userId = userId,
                            levelId = level.id,
                            answers = answers,
                            usedHint = usedHint
                        )
                    )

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
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: HttpException) {
                    val message = when (error.code()) {
                        401 -> "نشست معتبر نیست؛ دوباره وارد حساب کاربری شو"
                        403 -> "اجازه ثبت نتیجه برای این حساب وجود ندارد"
                        409 -> "درخواست با وضعیت فعلی حساب سازگار نیست"
                        else -> "سرور درخواست ثبت نتیجه را نپذیرفت (HTTP ${error.code()})"
                    }

                    _uiState.update { current ->
                        current.copy(
                            isBackendOnline = true,
                            requiresSignIn = error.code() == 401,
                            hasValidSession = if (error.code() == 401) false else current.hasValidSession,
                            backendStatus = message
                        )
                    }

                    onResult(
                        LevelCompletionOutcome(
                            passed = false,
                            xpEarned = 0,
                            totalXp = null,
                            savedOffline = false,
                            message = message
                        )
                    )
                    return@launch
                } catch (_: IOException) {
                    // A genuine connectivity failure may use local offline progress.
                    useOfflineFallback = true
                } catch (error: Exception) {
                    val message = "خطای غیرمنتظره در ثبت نتیجه؛ نتیجه ثبت نشد"
                    _uiState.update {
                        it.copy(isBackendOnline = false, backendStatus = message)
                    }
                    onResult(
                        LevelCompletionOutcome(
                            passed = false,
                            xpEarned = 0,
                            totalXp = null,
                            savedOffline = false,
                            message = message
                        )
                    )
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

    fun recordReviewAnswer(
        levelId: String,
        questionId: String,
        isCorrect: Boolean
    ) {
        playTone(isCorrect)
        viewModelScope.launch {
            progressRepo.recordReviewAnswer(
                levelId = levelId,
                questionId = questionId,
                isCorrect = isCorrect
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
