package id.arus.app.core.config

/**
 * Build environment, chosen by the `dev`/`prod` flavor.
 * [apiBaseUrl] is the backend host; the web serves the API from the same host as the app.
 * It must end with "/". Dev builds can override it with `arus.apiBaseUrl` in local.properties.
 */
enum class AppEnv(val id: String, val apiBaseUrl: String) {
    DEV("dev", "https://dev-app.arus.id/"),
    PROD("prod", "https://app.arus.id/"),
    ;

    companion object {
        fun fromId(id: String): AppEnv =
            entries.firstOrNull { it.id == id } ?: error("Unknown APP_ENV \"$id\"")
    }
}
