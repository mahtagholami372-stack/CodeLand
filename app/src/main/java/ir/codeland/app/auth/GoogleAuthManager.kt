package ir.codeland.app.auth

import android.app.Activity
import android.content.Context
import android.content.MutableContextWrapper
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException

data class GoogleSignInResult(
    val idToken: String,
    val email: String,
    val displayName: String?
)

class GoogleAuthManager(context: Context) {

    private val credentialManager =
        CredentialManager.create(context.applicationContext)

    suspend fun signIn(
        activity: Activity,
        webClientId: String
    ): GoogleSignInResult {

        require(webClientId.isNotBlank()) {
            "Google Web Client ID is not configured."
        }

        val googleSignInOption =
            GetSignInWithGoogleOption.Builder(webClientId)
                .build()

        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleSignInOption)
            .build()

        val response = credentialManager.getCredential(
            request = request,
            context = MutableContextWrapper(activity)
        )

        val credential = response.credential

        if (
            credential !is CustomCredential ||
            credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            throw IllegalStateException(
                "Google returned an unsupported credential type."
            )
        }

        val googleCredential = try {
            GoogleIdTokenCredential.createFrom(credential.data)
        } catch (error: GoogleIdTokenParsingException) {
            throw IllegalStateException(
                "Could not parse Google ID Token.",
                error
            )
        }

        val idToken = googleCredential.idToken
        require(idToken.isNotBlank()) {
            "Google returned an empty ID Token."
        }

        return GoogleSignInResult(
            idToken = idToken,
            email = googleCredential.id,
            displayName = googleCredential.displayName
        )
    }

    suspend fun clearCredentialState() {
        credentialManager.clearCredentialState(
            ClearCredentialStateRequest()
        )
    }
}
