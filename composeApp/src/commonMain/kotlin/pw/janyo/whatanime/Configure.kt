package pw.janyo.whatanime

import pw.janyo.whatanime.model.DebugResponseStore
import pw.janyo.whatanime.ui.theme.NightMode

expect inline fun <reified T> getConfiguration(key: String, defaultValue: T): T
expect inline fun <reified T> setConfiguration(key: String, value: T)

interface SettingsStorage {
    var hideSex: Boolean
    var apiKey: String
    var nightMode: NightMode
    var preferWebp: Boolean
    var cutBorders: Boolean
    var debugMode: Boolean
}

object Configure : SettingsStorage {
    var lastVersion: Int
        set(value) = setConfiguration("config_last_version", value)
        get() = getConfiguration("config_last_version", 0)
    override var hideSex: Boolean
        set(value) = setConfiguration("config_hide_sex", value)
        get() = getConfiguration("config_hide_sex", true)
    override var apiKey: String
        set(value) = setConfiguration("config_api_key", value)
        get() = getConfiguration("config_api_key", "")
    override var nightMode: NightMode
        set(value) = setConfiguration("nightMode", value.value)
        get() {
            val value = getConfiguration("nightMode", NightMode.AUTO.value)
            return NightMode.entries.first { it.value == value }
        }
    override var preferWebp: Boolean
        set(value) = setConfiguration("preferWebp", value)
        get() = getConfiguration("preferWebp", false)
    override var cutBorders: Boolean
        set(value) = setConfiguration("cutBorders", value)
        get() = getConfiguration("cutBorders", false)
    override var debugMode: Boolean
        set(value) = setConfiguration("debugMode", value)
        get() = getConfiguration("debugMode", false)
}

object Constant {
    const val BASE_URL = "https://api.trace.moe/"

    const val WHAT_ANIME_URL = "https://trace.moe/about"
    const val JANYO_STUDIO_URL = "https://studio.janyos.top"

    const val DONATE_URL = "https://github.com/sponsors/soruly"
}

// Global list to store HTTP responses
val httpResponses = DebugResponseStore()