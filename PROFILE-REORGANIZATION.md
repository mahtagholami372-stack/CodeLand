# Profile section reorganization

The Profile bottom-navigation tab now contains four scrollable sections:

- Profile: display name and learning statistics (XP, server streak, completed lessons, progress).
- Settings: theme, sound, and local progress reset with a confirmation dialog.
- Store: premium purchase and restore purchase actions.
- About: backend connection status and app technical information.

The display name and streak are populated from the anonymous backend session response. Until that response arrives, the profile shows a neutral guest label and zero streak. No email or fake account identity is introduced.

The reset action is explicitly local-only. It does not claim to delete progress from the backend.

The sound toggle was removed from the top app bar because it is now available in Settings.

Build verification: not run in the preparation environment because no Android SDK or Gradle installation was available. Open the project in Android Studio, run Gradle Sync, then run `:app:assembleDebug`.
