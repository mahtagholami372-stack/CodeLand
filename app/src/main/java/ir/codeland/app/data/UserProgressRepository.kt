package ir.codeland.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import java.security.MessageDigest

private val Context.userProgressDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "codeland_user_progress"
)

data class SavedProgress(
    val xp: Int = 0,
    val completedLevelIds: Set<String> = emptySet(),
    val solvedChallengeIds: Set<String> = emptySet(),
    val isPremiumUnlocked: Boolean = false,
    val soundEnabled: Boolean = true,
    val isDarkTheme: Boolean = true
)

class UserProgressRepository(private val context: Context) {

    private data class ProgressKeys(
        val xp: Preferences.Key<Int>,
        val completed: Preferences.Key<Set<String>>,
        val solved: Preferences.Key<Set<String>>,
        val premium: Preferences.Key<Boolean>,
        val sound: Preferences.Key<Boolean>,
        val theme: Preferences.Key<Boolean>
    )

    /**
     * Original keys used by previous app versions.
     * They are migrated to the local guest profile.
     */
    private object LegacyKeys {
        val XP = intPreferencesKey("user_xp")
        val COMPLETED = stringSetPreferencesKey("completed_levels")
        val SOLVED = stringSetPreferencesKey("solved_challenges")
        val PREMIUM = booleanPreferencesKey("premium_unlocked")
        val SOUND = booleanPreferencesKey("sound_enabled")
        val THEME = booleanPreferencesKey("dark_theme")
    }

    private companion object {
        const val LOCAL_GUEST = "local_guest"
    }

    private val activeProfile = MutableStateFlow(LOCAL_GUEST)

    private fun keysFor(profile: String) = ProgressKeys(
        xp = intPreferencesKey("${profile}_user_xp"),
        completed = stringSetPreferencesKey("${profile}_completed_levels"),
        solved = stringSetPreferencesKey("${profile}_solved_challenges"),
        premium = booleanPreferencesKey("${profile}_premium_unlocked"),
        sound = booleanPreferencesKey("${profile}_sound_enabled"),
        theme = booleanPreferencesKey("${profile}_dark_theme")
    )

    /**
     * Each account observes only its own progress.
     */
    val progressFlow: Flow<SavedProgress> =
        combine(context.userProgressDataStore.data, activeProfile) { prefs, profile ->
            readProgress(prefs, profile)
        }.distinctUntilChanged()

    private fun accountProfile(userId: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(userId.toByteArray(Charsets.UTF_8))

        val hash = digest.joinToString("") {
            "%02x".format(it.toInt() and 0xff)
        }

        return "account_${hash.take(32)}"
    }

    private fun hasProfileData(
        prefs: Preferences,
        keys: ProgressKeys
    ): Boolean {
        return prefs[keys.xp] != null ||
            prefs[keys.completed] != null ||
            prefs[keys.solved] != null ||
            prefs[keys.premium] != null ||
            prefs[keys.sound] != null ||
            prefs[keys.theme] != null
    }

    private fun readProgress(
        prefs: Preferences,
        profile: String
    ): SavedProgress {
        val keys = keysFor(profile)

        // Before migration completes, continue displaying the original
        // locally saved guest progress.
        val useLegacy = profile == LOCAL_GUEST &&
            !hasProfileData(prefs, keys)

        return SavedProgress(
            xp = prefs[keys.xp]
                ?: if (useLegacy) prefs[LegacyKeys.XP] ?: 0 else 0,

            completedLevelIds = prefs[keys.completed]
                ?: if (useLegacy) prefs[LegacyKeys.COMPLETED] ?: emptySet() else emptySet(),

            solvedChallengeIds = prefs[keys.solved]
                ?: if (useLegacy) prefs[LegacyKeys.SOLVED] ?: emptySet() else emptySet(),

            isPremiumUnlocked = prefs[keys.premium]
                ?: if (useLegacy) prefs[LegacyKeys.PREMIUM] ?: false else false,

            soundEnabled = prefs[keys.sound]
                ?: if (useLegacy) prefs[LegacyKeys.SOUND] ?: true else true,

            isDarkTheme = prefs[keys.theme]
                ?: if (useLegacy) prefs[LegacyKeys.THEME] ?: true else true
        )
    }

    /**
     * Move old shared preferences into the permanent local guest profile.
     * Existing data is merged rather than discarded.
     */
    private fun migrateLegacyGuestData(prefs: MutablePreferences) {
        val hasLegacyData =
            prefs[LegacyKeys.XP] != null ||
            prefs[LegacyKeys.COMPLETED] != null ||
            prefs[LegacyKeys.SOLVED] != null ||
            prefs[LegacyKeys.PREMIUM] != null ||
            prefs[LegacyKeys.SOUND] != null ||
            prefs[LegacyKeys.THEME] != null

        if (!hasLegacyData) return

        val guest = keysFor(LOCAL_GUEST)

        prefs[LegacyKeys.XP]?.let { oldXp ->
            prefs[guest.xp] = maxOf(prefs[guest.xp] ?: 0, oldXp)
        }

        prefs[LegacyKeys.COMPLETED]?.let { oldLevels ->
            prefs[guest.completed] =
                (prefs[guest.completed] ?: emptySet()) + oldLevels
        }

        prefs[LegacyKeys.SOLVED]?.let { oldChallenges ->
            prefs[guest.solved] =
                (prefs[guest.solved] ?: emptySet()) + oldChallenges
        }

        prefs[LegacyKeys.PREMIUM]?.let { oldPremium ->
            prefs[guest.premium] =
                (prefs[guest.premium] ?: false) || oldPremium
        }

        if (prefs[guest.sound] == null) {
            prefs[LegacyKeys.SOUND]?.let {
                prefs[guest.sound] = it
            }
        }

        if (prefs[guest.theme] == null) {
            prefs[LegacyKeys.THEME]?.let {
                prefs[guest.theme] = it
            }
        }

        // Remove old keys only after their values have been migrated.
        prefs.remove(LegacyKeys.XP)
        prefs.remove(LegacyKeys.COMPLETED)
        prefs.remove(LegacyKeys.SOLVED)
        prefs.remove(LegacyKeys.PREMIUM)
        prefs.remove(LegacyKeys.SOUND)
        prefs.remove(LegacyKeys.THEME)
    }

    private fun copyProfile(
        prefs: MutablePreferences,
        source: ProgressKeys,
        destination: ProgressKeys
    ) {
        prefs[source.xp]?.let { prefs[destination.xp] = it }
        prefs[source.completed]?.let { prefs[destination.completed] = it.toSet() }
        prefs[source.solved]?.let { prefs[destination.solved] = it.toSet() }
        prefs[source.premium]?.let { prefs[destination.premium] = it }
        prefs[source.sound]?.let { prefs[destination.sound] = it }
        prefs[source.theme]?.let { prefs[destination.theme] = it }
    }

    /**
     * Switch the active profile.
     *
     * importLegacyGuest = true is only for the first guest session on an
     * installation that already contained locally saved guest progress.
     *
     * Existing personal accounts never receive another account's progress.
     */
    suspend fun activateAccount(
        userId: String,
        importLegacyGuest: Boolean = false
    ) {
        require(userId.isNotBlank()) {
            "User ID must not be blank."
        }

        val targetProfile = accountProfile(userId)

        context.userProgressDataStore.edit { prefs ->
            migrateLegacyGuestData(prefs)

            if (importLegacyGuest) {
                val guestKeys = keysFor(LOCAL_GUEST)
                val targetKeys = keysFor(targetProfile)

                if (!hasProfileData(prefs, targetKeys)) {
                    copyProfile(prefs, guestKeys, targetKeys)
                }
            }
        }

        activeProfile.value = targetProfile
    }

    /**
     * Return to the device's independent guest progress bucket.
     */
    fun activateLocalGuest() {
        activeProfile.value = LOCAL_GUEST
    }

    suspend fun recordLevelCompletion(levelId: String, xpReward: Int) {
        val profile = activeProfile.value

        context.userProgressDataStore.edit { prefs ->
            migrateLegacyGuestData(prefs)
            val keys = keysFor(profile)
            val existing = prefs[keys.completed] ?: emptySet()

            if (levelId !in existing) {
                prefs[keys.completed] = existing + levelId
                prefs[keys.xp] = (prefs[keys.xp] ?: 0) + xpReward
            }
        }
    }

    suspend fun mergeRemoteProgress(
        serverXp: Int,
        serverCompletedLevelIds: Set<String>
    ) {
        val profile = activeProfile.value

        context.userProgressDataStore.edit { prefs ->
            migrateLegacyGuestData(prefs)
            val keys = keysFor(profile)

            val localCompleted = prefs[keys.completed] ?: emptySet()

            prefs[keys.completed] = localCompleted + serverCompletedLevelIds
            prefs[keys.xp] = maxOf(prefs[keys.xp] ?: 0, serverXp)
        }
    }

    suspend fun recordRemoteLevelCompletion(
        levelId: String,
        serverTotalXp: Int
    ) {
        val profile = activeProfile.value

        context.userProgressDataStore.edit { prefs ->
            migrateLegacyGuestData(prefs)
            val keys = keysFor(profile)

            val existing = prefs[keys.completed] ?: emptySet()
            prefs[keys.completed] = existing + levelId
            prefs[keys.xp] = maxOf(prefs[keys.xp] ?: 0, serverTotalXp)
        }
    }

    suspend fun recordChallengeSolved(
        challengeId: String,
        xpBonus: Int
    ) {
        val profile = activeProfile.value

        context.userProgressDataStore.edit { prefs ->
            migrateLegacyGuestData(prefs)
            val keys = keysFor(profile)

            val existing = prefs[keys.solved] ?: emptySet()

            if (challengeId !in existing) {
                prefs[keys.solved] = existing + challengeId
                prefs[keys.xp] = (prefs[keys.xp] ?: 0) + xpBonus
            }
        }
    }

    suspend fun setPremiumUnlocked(unlocked: Boolean) {
        val profile = activeProfile.value

        context.userProgressDataStore.edit { prefs ->
            migrateLegacyGuestData(prefs)
            prefs[keysFor(profile).premium] = unlocked
        }
    }

    suspend fun setSoundEnabled(enabled: Boolean) {
        val profile = activeProfile.value

        context.userProgressDataStore.edit { prefs ->
            migrateLegacyGuestData(prefs)
            prefs[keysFor(profile).sound] = enabled
        }
    }

    suspend fun setDarkTheme(isDark: Boolean) {
        val profile = activeProfile.value

        context.userProgressDataStore.edit { prefs ->
            migrateLegacyGuestData(prefs)
            prefs[keysFor(profile).theme] = isDark
        }
    }

    suspend fun resetProgress() {
        val profile = activeProfile.value

        context.userProgressDataStore.edit { prefs ->
            migrateLegacyGuestData(prefs)
            val keys = keysFor(profile)

            prefs[keys.xp] = 0
            prefs[keys.completed] = emptySet()
            prefs[keys.solved] = emptySet()
        }
    }
}
