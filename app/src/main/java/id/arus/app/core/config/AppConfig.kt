package id.arus.app.core.config

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import id.arus.app.BuildConfig
import id.arus.app.core.session.IdleConfig
import javax.inject.Singleton

data class AppConfig(
    val env: AppEnv,
    /** Always ends with "/", as Retrofit requires. */
    val apiBaseUrl: String,
    val isDebug: Boolean,
    val idle: IdleConfig = IdleConfig(IdleConfig.DEFAULT_TIMEOUT_MS, IdleConfig.DEFAULT_WARNING_MS),
) {
    companion object {
        fun fromBuildConfig(): AppConfig {
            val env = AppEnv.fromId(BuildConfig.APP_ENV)
            val baseUrl = BuildConfig.API_BASE_URL_OVERRIDE.ifBlank { env.apiBaseUrl }
            return AppConfig(
                env = env,
                apiBaseUrl = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/",
                isDebug = BuildConfig.DEBUG,
                idle = idleConfig(BuildConfig.IDLE_TIMEOUT_MS, BuildConfig.IDLE_WARNING_MS),
            )
        }

        /** As the web's parseEnvTimeout: a value that is not positive keeps the default. */
        internal fun idleConfig(timeoutMs: Long, warningMs: Long): IdleConfig {
            val timeout = timeoutMs.takeIf { it > 0 } ?: IdleConfig.DEFAULT_TIMEOUT_MS
            val warning = warningMs.takeIf { it > 0 } ?: IdleConfig.DEFAULT_WARNING_MS
            // A warning as long as the timeout (e.g. only the timeout shortened) shows from the start.
            return IdleConfig(timeout, warning.coerceAtMost(timeout - 1))
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
object ConfigModule {
    @Provides
    @Singleton
    fun appConfig(): AppConfig = AppConfig.fromBuildConfig()
}
