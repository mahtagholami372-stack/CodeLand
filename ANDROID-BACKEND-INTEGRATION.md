# Code Land Android + Backend Integration

## Backend

The app uses the direct Cloud Run API URL returned by the backend's Kotlin Integration Kit:

`https://code-land-backend-83620849316.europe-west2.run.app/`

The following public endpoints were verified from the developer's Ubuntu terminal using `curl` without browser cookies:

- `GET /api/v1/health` — HTTP 200, `application/json`
- `GET /api/v1/curriculum` — HTTP 200, `application/json`
- `GET /api/v1/kotlin-kit` — HTTP 200, `application/json`

## What was integrated

- Retrofit 2.11.0 and the first-party Retrofit Kotlin Serialization converter.
- OkHttp logging at BASIC level (request/response line only; no body logging).
- Android `INTERNET` permission.
- DTO classes and API declarations from the backend Kotlin Integration Kit.
- A manually constructed Retrofit client using the verified Cloud Run URL.
- Anonymous device session creation via `POST /api/v1/users/session`; the installation UUID and returned user ID are stored in app-private SharedPreferences.
- Remote curriculum loading via `GET /api/v1/curriculum`, with fallback to `app/src/main/assets/curriculum.json`.
- Daily tip/challenge refresh via `GET /api/v1/daily`, with the bundled curriculum remaining as fallback.
- Quiz answer submission via `POST /api/v1/progress/complete-level`; server pass/fail and XP response are used when online.
- Existing DataStore progress and offline UI are retained.
- A backend connection status card is shown on the Profile tab.

## Compatibility adaptations

The generated repository sample used Hilt annotations, but this Android project does not configure Hilt. The repository was adapted to constructor-based wiring rather than adding Hilt and changing the app's dependency-injection architecture. The generated DTO package is separate from the app's existing UI/domain models; an explicit mapper preserves the current UI model classes. The supplied `libs.versions.toml` was not copied over the project's existing Gradle plugin versions; only the required Retrofit/OkHttp dependencies were added.

## Important scope notes

- If the API/session request is unavailable, quiz completion continues to save locally in DataStore. This current version labels that result as local-only; it does not yet queue failed submissions for automatic retry.
- Daily challenge XP is still saved locally. The Kotlin Kit did not provide the request DTO for `/api/v1/progress/daily-challenge`, so that endpoint has not been guessed or wired.
- The IAP verification DTO is present, but purchase verification is not wired to the existing Google Play Billing flow. The backend kit describes Cafe Bazaar/Myket stores, while the existing app uses Google Play Billing; this needs an explicit store-policy decision.
- Account registration/login flows are not added. This integration currently uses the anonymous device-session endpoint.

## Opening the project

Open this folder in Android Studio and allow Gradle Sync. The source ZIP originally provided did not include a Gradle wrapper, so use Android Studio's Gradle sync/build action or add a wrapper from the local Android Studio Gradle installation if prompted.
