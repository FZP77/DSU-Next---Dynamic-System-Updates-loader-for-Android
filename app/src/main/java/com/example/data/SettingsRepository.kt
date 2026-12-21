package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AppLanguage
import com.example.data.model.AppSettings
import com.example.data.model.ExperimentalFlags
import com.example.data.model.GlassQuality
import com.example.data.model.InstallHistoryItem
import com.example.data.model.InstallProfile
import com.example.data.model.OperationMode
import com.example.data.model.ThemeMode
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dsuDataStore: DataStore<Preferences> by preferencesDataStore(name = "dsu_next_prefs")

class SettingsRepository(private val context: Context) {

    private val moshi = Moshi.Builder().build()
    private val profileListType = Types.newParameterizedType(List::class.java, InstallProfile::class.java)
    private val profileAdapter = moshi.adapter<List<InstallProfile>>(profileListType)
    private val historyListType = Types.newParameterizedType(List::class.java, InstallHistoryItem::class.java)
    private val historyAdapter = moshi.adapter<List<InstallHistoryItem>>(historyListType)

    private object Keys {
        val PREFERRED_MODE = stringPreferencesKey("preferred_mode")
        val WORKING_FOLDER_URI = stringPreferencesKey("working_folder_uri")
        val LANGUAGE = stringPreferencesKey("language")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val GLASS_QUALITY = stringPreferencesKey("glass_quality")
        val REDUCE_MOTION = booleanPreferencesKey("reduce_motion")
        val USE_BUILTIN_ROOT = booleanPreferencesKey("use_builtin_root")
        val UNMOUNT_SD = booleanPreferencesKey("unmount_sd")
        val ENFORCE_FLAG = booleanPreferencesKey("enforce_flag")
        val DEFAULT_USERDATA_GB = longPreferencesKey("default_userdata_gb")
        val UPDATE_URL = stringPreferencesKey("update_url")
        val DEV_UNLOCKED = booleanPreferencesKey("dev_unlocked")
        val DEV_FULL_LOGCAT = booleanPreferencesKey("dev_full_logcat")
        val DEV_SKIP_STORAGE = booleanPreferencesKey("dev_skip_storage")
        val WIZARD_DONE = booleanPreferencesKey("wizard_done")
        val EXP_VISIBLE = booleanPreferencesKey("exp_visible")
        val PROFILES_JSON = stringPreferencesKey("profiles_json")
        val HISTORY_JSON = stringPreferencesKey("history_json")
    }

    val settingsFlow: Flow<AppSettings> = context.dsuDataStore.data.map { prefs ->
        AppSettings(
            preferredMode = prefs[Keys.PREFERRED_MODE]?.let { runCatching { OperationMode.valueOf(it) }.getOrNull() }
                ?: OperationMode.AUTO,
            workingFolderUri = prefs[Keys.WORKING_FOLDER_URI],
            language = prefs[Keys.LANGUAGE]?.let { runCatching { AppLanguage.valueOf(it) }.getOrNull() }
                ?: AppLanguage.SYSTEM,
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.SYSTEM,
            glassQuality = prefs[Keys.GLASS_QUALITY]?.let { runCatching { GlassQuality.valueOf(it) }.getOrNull() }
                ?: GlassQuality.AUTO,
            reduceMotion = prefs[Keys.REDUCE_MOTION] ?: false,
            useBuiltInRootInstaller = prefs[Keys.USE_BUILTIN_ROOT] ?: true,
            unmountSd = prefs[Keys.UNMOUNT_SD] ?: false,
            enforceDynamicSystemFlag = prefs[Keys.ENFORCE_FLAG] ?: true,
            defaultUserdataGb = prefs[Keys.DEFAULT_USERDATA_GB] ?: 2L,
            updateCheckUrl = prefs[Keys.UPDATE_URL]
                ?: "https://api.github.com/repos/VegaBobo/DSU-Sideloader/releases/latest",
            developerOptionsUnlocked = prefs[Keys.DEV_UNLOCKED] ?: false,
            developerFullLogcat = prefs[Keys.DEV_FULL_LOGCAT] ?: false,
            developerSkipStorageCheck = prefs[Keys.DEV_SKIP_STORAGE] ?: false,
            wizardCompleted = prefs[Keys.WIZARD_DONE] ?: false,
            experimental = ExperimentalFlags(
                menuVisible = prefs[Keys.EXP_VISIBLE] ?: false
            )
        )
    }

    val profilesFlow: Flow<List<InstallProfile>> = context.dsuDataStore.data.map { prefs ->
        val json = prefs[Keys.PROFILES_JSON] ?: return@map emptyList()
        runCatching { profileAdapter.fromJson(json).orEmpty() }.getOrDefault(emptyList())
    }

    val historyFlow: Flow<List<InstallHistoryItem>> = context.dsuDataStore.data.map { prefs ->
        val json = prefs[Keys.HISTORY_JSON] ?: return@map emptyList()
        runCatching { historyAdapter.fromJson(json).orEmpty() }.getOrDefault(emptyList())
    }

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        context.dsuDataStore.edit { prefs ->
            val current = AppSettings(
                preferredMode = prefs[Keys.PREFERRED_MODE]?.let { runCatching { OperationMode.valueOf(it) }.getOrNull() } ?: OperationMode.AUTO,
                workingFolderUri = prefs[Keys.WORKING_FOLDER_URI],
                language = prefs[Keys.LANGUAGE]?.let { runCatching { AppLanguage.valueOf(it) }.getOrNull() } ?: AppLanguage.SYSTEM,
                themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM,
                glassQuality = prefs[Keys.GLASS_QUALITY]?.let { runCatching { GlassQuality.valueOf(it) }.getOrNull() } ?: GlassQuality.AUTO,
                reduceMotion = prefs[Keys.REDUCE_MOTION] ?: false,
                useBuiltInRootInstaller = prefs[Keys.USE_BUILTIN_ROOT] ?: true,
                unmountSd = prefs[Keys.UNMOUNT_SD] ?: false,
                enforceDynamicSystemFlag = prefs[Keys.ENFORCE_FLAG] ?: true,
                defaultUserdataGb = prefs[Keys.DEFAULT_USERDATA_GB] ?: 2L,
                updateCheckUrl = prefs[Keys.UPDATE_URL] ?: "https://api.github.com/repos/VegaBobo/DSU-Sideloader/releases/latest",
                developerOptionsUnlocked = prefs[Keys.DEV_UNLOCKED] ?: false,
                developerFullLogcat = prefs[Keys.DEV_FULL_LOGCAT] ?: false,
                developerSkipStorageCheck = prefs[Keys.DEV_SKIP_STORAGE] ?: false,
                wizardCompleted = prefs[Keys.WIZARD_DONE] ?: false,
                experimental = ExperimentalFlags(menuVisible = prefs[Keys.EXP_VISIBLE] ?: false)
            )
            val next = transform(current)
            prefs[Keys.PREFERRED_MODE] = next.preferredMode.name
            if (next.workingFolderUri != null) prefs[Keys.WORKING_FOLDER_URI] = next.workingFolderUri
            else prefs.remove(Keys.WORKING_FOLDER_URI)
            prefs[Keys.LANGUAGE] = next.language.name
            prefs[Keys.THEME_MODE] = next.themeMode.name
            prefs[Keys.GLASS_QUALITY] = next.glassQuality.name
            prefs[Keys.REDUCE_MOTION] = next.reduceMotion
            prefs[Keys.USE_BUILTIN_ROOT] = next.useBuiltInRootInstaller
            prefs[Keys.UNMOUNT_SD] = next.unmountSd
            prefs[Keys.ENFORCE_FLAG] = next.enforceDynamicSystemFlag
            prefs[Keys.DEFAULT_USERDATA_GB] = next.defaultUserdataGb
            prefs[Keys.UPDATE_URL] = next.updateCheckUrl
            prefs[Keys.DEV_UNLOCKED] = next.developerOptionsUnlocked
            prefs[Keys.DEV_FULL_LOGCAT] = next.developerFullLogcat
            prefs[Keys.DEV_SKIP_STORAGE] = next.developerSkipStorageCheck
            prefs[Keys.WIZARD_DONE] = next.wizardCompleted
            prefs[Keys.EXP_VISIBLE] = next.experimental.menuVisible
        }
    }

    suspend fun saveProfile(profile: InstallProfile) {
        context.dsuDataStore.edit { prefs ->
            val current = prefs[Keys.PROFILES_JSON]
                ?.let { runCatching { profileAdapter.fromJson(it).orEmpty() }.getOrDefault(emptyList()) }
                ?: emptyList()
            val updated = (current.filterNot { it.id == profile.id } + profile).takeLast(20)
            prefs[Keys.PROFILES_JSON] = profileAdapter.toJson(updated)
        }
    }

    suspend fun deleteProfile(profileId: String) {
        context.dsuDataStore.edit { prefs ->
            val current = prefs[Keys.PROFILES_JSON]
                ?.let { runCatching { profileAdapter.fromJson(it).orEmpty() }.getOrDefault(emptyList()) }
                ?: emptyList()
            prefs[Keys.PROFILES_JSON] = profileAdapter.toJson(current.filterNot { it.id == profileId })
        }
    }

    suspend fun addHistory(item: InstallHistoryItem) {
        context.dsuDataStore.edit { prefs ->
            val current = prefs[Keys.HISTORY_JSON]
                ?.let { runCatching { historyAdapter.fromJson(it).orEmpty() }.getOrDefault(emptyList()) }
                ?: emptyList()
            val updated = (listOf(item) + current).take(50)
            prefs[Keys.HISTORY_JSON] = historyAdapter.toJson(updated)
        }
    }

    suspend fun clearHistory() {
        context.dsuDataStore.edit { it.remove(Keys.HISTORY_JSON) }
    }
}
