package id.arus.app.core.network

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import id.arus.app.core.config.AppConfig
import id.arus.app.core.network.cookie.EncryptedCookieStore
import id.arus.app.core.network.cookie.KeystoreCipher
import id.arus.app.core.network.cookie.PersistentCookieJar
import id.arus.app.core.session.SessionEvents
import java.util.concurrent.TimeUnit
import javax.inject.Singleton
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    private const val TIMEOUT_SECONDS = 30L

    @Provides
    @Singleton
    fun cookieJar(@ApplicationContext context: Context): PersistentCookieJar =
        PersistentCookieJar(
            EncryptedCookieStore(
                prefs = context.getSharedPreferences(EncryptedCookieStore.PREFS_NAME, Context.MODE_PRIVATE),
                cipher = KeystoreCipher(),
            ),
        )

    @Provides
    @Singleton
    fun authGeneration(): AuthGeneration = AuthGeneration()

    @Provides
    @Singleton
    fun okHttpClient(
        config: AppConfig,
        cookieJar: PersistentCookieJar,
        generation: AuthGeneration,
        sessionEvents: SessionEvents,
    ): OkHttpClient {
        val sessionClient = OkHttpClient.Builder()
            .cookieJar(cookieJar)
            .addInterceptor(DefaultHeadersInterceptor())
            .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()

        val authenticator = TokenRefreshAuthenticator(
            refreshUrl = config.apiBaseUrl.toHttpUrl().resolve(SessionEndpoints.REFRESH_TOKEN)
                ?: error("Invalid refresh URL for ${config.apiBaseUrl}"),
            refreshClient = sessionClient,
            noRefreshPaths = SessionEndpoints.NO_REFRESH,
            generation = generation,
            sessionEvents = sessionEvents,
        )

        return sessionClient.newBuilder()
            .addInterceptor(generation.interceptor())
            .authenticator(authenticator)
            .apply {
                if (config.isDebug) {
                    addInterceptor(HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.BASIC })
                }
            }
            .build()
    }

    @Provides
    @Singleton
    fun retrofit(config: AppConfig, client: OkHttpClient): Retrofit =
        Retrofit.Builder()
            .baseUrl(config.apiBaseUrl)
            .client(client)
            .addConverterFactory(ApiJson.asConverterFactory("application/json".toMediaType()))
            .build()
}
