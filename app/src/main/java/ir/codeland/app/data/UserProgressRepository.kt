package ir.codeland.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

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

    private object Keys {
        val XP = intPreferencesKey("user_xp")
        val COMPLETED_LEVELS = stringSetPreferencesKey("completed_levels")
        val SOLVED_CHALLENGES = stringSetPreferencesKey("solved_challenges")
        val PREMIUM_UNLOCKED = booleanPreferencesKey("premium_unlocked")
        val SOUND_ENABLED = booleanPreferencesKey("sound_enabled")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
    }

    val progressFlow: Flow<SavedProgress> = context.userProgressDataStore.data.map { prefs ->
        SavedProgress(
            xp = prefs[Keys.XP] ?: 0,
            completedLevelIds = prefs[Keys.COMPLETED_LEVELS] ?: emptySet(),
            solvedChallengeIds = prefs[Keys.SOLVED_CHALLENGES] ?: emptySet(),
            isPremiumUnlocked = prefs[Keys.PREMIUM_UNLOCKED] ?: false,
            soundEnabled = prefs[Keys.SOUND_ENABLED] ?: true,
            isDarkTheme = prefs[Keys.DARK_THEME] ?: true
        )
    }

    suspend fun recordLevelCompletion(levelId: String, xpReward: Int) {
        context.userProgressDataStore.edit { prefs ->
            val existing = prefs[Keys.COMPLETED_LEVELS] ?: emptySet()
            if (levelId !in existing) {
                prefs[Keys.COMPLETED_LEVELS] = existing + levelId
                prefs[Keys.XP] = (prefs[Keys.XP] ?: 0) + xpReward
            }
        }
    }


    /** Merge the server profile without discarding progress that already existed offline. */
    suspend fun mergeRemoteProgress(serverXp: Int, serverCompletedLevelIds: Set<String>) {
        context.userProgressDataStore.edit { prefs ->
            val localCompleted = prefs[Keys.COMPLETED_LEVELS] ?: emptySet()
            prefs[Keys.COMPLETED_LEVELS] = localCompleted + serverCompletedLevelIds
            prefs[Keys.XP] = maxOf(prefs[Keys.XP] ?: 0, serverXp)
        }
    }

    /** Apply an authoritative completion response from the backend. */
    suspend fun recordRemoteLevelCompletion(levelId: String, serverTotalXp: Int) {
        context.userProgressDataStore.edit { prefs ->
            val existing = prefs[Keys.COMPLETED_LEVELS] ?: emptySet()
            prefs[Keys.COMPLETED_LEVELS] = existing + levelId
            prefs[Keys.XP] = maxOf(prefs[Keys.XP] ?: 0, serverTotalXp)
        }
    }

    suspend fun recordChallengeSolved(challengeId: String, xpBonus: Int) {
        context.userProgressDataStore.edit { prefs ->
            val existing = prefs[Keys.SOLVED_CHALLENGES] ?: emptySet()
            if (challengeId !in existing) {
                prefs[Keys.SOLVED_CHALLENGES] = existing + challengeId
                prefs[Keys.XP] = (prefs[Keys.XP] ?: 0) + xpBonus
            }
        }
    }

    suspend fun setPremiumUnlocked(unlocked: Boolean) {
        context.userProgressDataStore.edit { prefs ->
            prefs[Keys.PREMIUM_UNLOCKED] = unlocked
        }
    }

    suspend fun setSoundEnabled(enabled: Boolean) {
        context.userProgressDataStore.edit { prefs ->
            prefs[Keys.SOUND_ENABLED] = enabled
        }
    }

    suspend fun setDarkTheme(isDark: Boolean) {
        context.userProgressDataStore.edit { prefs ->
            prefs[Keys.DARK_THEME] = isDark
        }
    }

    suspend fun resetProgress() {
        context.userProgressDataStore.edit { prefs ->
            prefs[Keys.XP] = 0
            prefs[Keys.COMPLETED_LEVELS] = emptySet()
            prefs[Keys.SOLVED_CHALLENGES] = emptySet()
        }
    }
}
