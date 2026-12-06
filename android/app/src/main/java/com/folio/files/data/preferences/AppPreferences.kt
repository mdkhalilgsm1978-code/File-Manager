package com.folio.files.data.preferences

import android.content.Context
import android.content.SharedPreferences
import com.folio.files.BuildConfig

enum class ThemeMode { LIGHT, DARK, SYSTEM }
enum class ViewMode { LIST, GRID }
enum class SortField { NAME, SIZE, DATE, TYPE }

data class AppPreferencesState(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val viewMode: ViewMode = ViewMode.LIST,
    val gridColumns: Int = 3,
    val sortField: SortField = SortField.NAME,
    val sortAscending: Boolean = true,
    val showHidden: Boolean = false,
    val biometricEnabled: Boolean = false,
    val securePinHash: String? = null,
    val securePinSalt: String? = null,
    val githubRepo: String = BuildConfig.GITHUB_REPO,
    val hasCompletedOnboarding: Boolean = false,
    val lastNotifiedReleaseTag: String? = null
)

class AppPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("folio_prefs", Context.MODE_PRIVATE)

    fun load(): AppPreferencesState = AppPreferencesState(
        themeMode = runCatching {
            ThemeMode.valueOf(prefs.getString("theme_mode", ThemeMode.SYSTEM.name) ?: ThemeMode.SYSTEM.name)
        }.getOrDefault(ThemeMode.SYSTEM),
        viewMode = runCatching {
            ViewMode.valueOf(prefs.getString("view_mode", ViewMode.LIST.name) ?: ViewMode.LIST.name)
        }.getOrDefault(ViewMode.LIST),
        gridColumns = prefs.getInt("grid_columns", 3).coerceIn(2, 4),
        sortField = runCatching {
            SortField.valueOf(prefs.getString("sort_field", SortField.NAME.name) ?: SortField.NAME.name)
        }.getOrDefault(SortField.NAME),
        sortAscending = prefs.getBoolean("sort_ascending", true),
        showHidden = prefs.getBoolean("show_hidden", false),
        biometricEnabled = prefs.getBoolean("biometric_enabled", false),
        securePinHash = prefs.getString("secure_pin_hash", null),
        securePinSalt = prefs.getString("secure_pin_salt", null),
        githubRepo = prefs.getString("github_repo", BuildConfig.GITHUB_REPO)
            ?.takeIf { it.isNotBlank() }
            ?: BuildConfig.GITHUB_REPO,
        hasCompletedOnboarding = prefs.getBoolean("has_completed_onboarding", false),
        lastNotifiedReleaseTag = prefs.getString("last_notified_release_tag", null)
    )

    fun save(state: AppPreferencesState) {
        prefs.edit()
            .putString("theme_mode", state.themeMode.name)
            .putString("view_mode", state.viewMode.name)
            .putInt("grid_columns", state.gridColumns)
            .putString("sort_field", state.sortField.name)
            .putBoolean("sort_ascending", state.sortAscending)
            .putBoolean("show_hidden", state.showHidden)
            .putBoolean("biometric_enabled", state.biometricEnabled)
            .putString("secure_pin_hash", state.securePinHash)
            .putString("secure_pin_salt", state.securePinSalt)
            .putString("github_repo", state.githubRepo)
            .putBoolean("has_completed_onboarding", state.hasCompletedOnboarding)
            .putString("last_notified_release_tag", state.lastNotifiedReleaseTag)
            .apply()
    }
}
