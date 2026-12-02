package dev.pathpilot.app.settings

import kotlinx.serialization.Serializable
import java.util.Locale

@Serializable
enum class ThemeMode { SYSTEM, LIGHT, DARK }

@Serializable
enum class AppLanguage { SYSTEM, ZH_CN, EN }

@Serializable
enum class ThemePalette { FOREST, OCEAN, VIOLET, ROSE, AMBER }

@Serializable
data class AppPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val language: AppLanguage = AppLanguage.SYSTEM,
    val themePalette: ThemePalette = ThemePalette.FOREST,
    val mdns: MdnsSettings = MdnsSettings(),
)

@Serializable
data class MdnsSettings(val enabled: Boolean = true, val hostname: String = "pathpilot") {
    init { require(hostname.matches(label)) { "Invalid mDNS hostname" } }

    val domain: String get() = "$hostname.local"

    companion object {
        private val label = Regex("[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?")

        fun parseHostname(value: String): String? =
            value.trim().lowercase(Locale.ROOT).removeSuffix(".").removeSuffix(".local")
                .takeIf(label::matches)
    }
}
