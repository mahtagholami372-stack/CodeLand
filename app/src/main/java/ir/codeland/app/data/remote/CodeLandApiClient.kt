package ir.codeland.app.data.remote

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

/** Central Retrofit client for the published Code Land Cloud Run API. */
@OptIn(ExperimentalSerializationApi::class)
object CodeLandApiClient {

    const val BASE_URL =
        "https://code-land-backend-83620849316.europe-west2.run.app/"

    private const val AUTH_MODE_HEADER = "X-CodeLand-Auth"
    private const val AUTH_OPTIONAL = "optional"
    private const val AUTH_REQUIRED = "required"

    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = false
        explicitNulls = false
        coerceInputValues = true
    }

    private fun createHttpClient(
        tokenProvider: () -> String?
    ): OkHttpClient {

        val authInterceptor = Interceptor { chain ->
            val originalRequest = chain.request()
            val authMode = originalRequest.header(AUTH_MODE_HEADER)

            val requestBuilder = originalRequest.newBuilder()
                .removeHeader(AUTH_MODE_HEADER)

            if (authMode == AUTH_OPTIONAL || authMode == AUTH_REQUIRED) {
                val token = runCatching {
                    tokenProvider()
                }.getOrNull()?.takeIf { it.isNotBlank() }

                if (token != null) {
                    requestBuilder.header(
                        "Authorization",
                        "Bearer $token"
                    )
                }
            }

            chain.proceed(requestBuilder.build())
        }

        val logging = HttpLoggingInterceptor().apply {
            // BASIC logs request/response lines only, not headers or bodies.
            level = HttpLoggingInterceptor.Level.BASIC
        }

        return OkHttpClient.Builder()
            .addInterceptor(authInterceptor)
            .addInterceptor(logging)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    fun createService(
        tokenProvider: () -> String?
    ): CodeLandApiService {

        val httpClient = createHttpClient(tokenProvider)

        return Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(httpClient)
            .addConverterFactory(
                json.asConverterFactory(
                    "application/json".toMediaType()
                )
            )
            .build()
            .create(CodeLandApiService::class.java)
    }
}
