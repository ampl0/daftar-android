package ir.daftar.data.repo

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import ir.daftar.core.model.AppPreferences
import ir.daftar.core.model.CurrencyUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.daftarSettings: DataStore<Preferences> by preferencesDataStore(name = "daftar_settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val onboardingDone = booleanPreferencesKey("onboarding_done")
        val currency = stringPreferencesKey("currency")
        val persianDigits = booleanPreferencesKey("persian_digits")
        val theme = stringPreferencesKey("dark_theme")
        val advancedMode = booleanPreferencesKey("advanced_mode")
        val hideAmounts = booleanPreferencesKey("hide_amounts")
        val appLock = booleanPreferencesKey("app_lock")
        val biometric = booleanPreferencesKey("biometric")
        val pinHash = stringPreferencesKey("pin_hash")
        val smsRetention = intPreferencesKey("sms_retention_days")
        val autoSenderDetection = booleanPreferencesKey("auto_sender_detection")
        val cloudAi = booleanPreferencesKey("cloud_ai")
        val cloudAiConsent = longPreferencesKey("cloud_ai_consent_at")
        val onDeviceModel = booleanPreferencesKey("on_device_model")
        val onDeviceModelName = stringPreferencesKey("on_device_model_name")
        val quietEnabled = booleanPreferencesKey("quiet_enabled")
        val quietStart = intPreferencesKey("quiet_start")
        val quietEnd = intPreferencesKey("quiet_end")
        val reasonReminderHours = intPreferencesKey("reason_reminder_hours")
        val digestHours = intPreferencesKey("digest_hours")
        val channels = stringPreferencesKey("notification_channels")
        val lastBackup = longPreferencesKey("last_backup_at")
        val streak = intPreferencesKey("nudge_streak")
        val lastZero = longPreferencesKey("last_zero_reasons_at")
    }

    val preferences: Flow<AppPreferences> = context.daftarSettings.data.map { it.toModel() }

    suspend fun current(): AppPreferences = preferences.first()

    suspend fun update(transform: (AppPreferences) -> AppPreferences): AppPreferences {
        val next = transform(current())
        context.daftarSettings.edit { prefs ->
            prefs[Keys.onboardingDone] = next.onboardingDone
            prefs[Keys.currency] = next.currency.name
            prefs[Keys.persianDigits] = next.persianDigits
            prefs[Keys.theme] = next.darkTheme
            prefs[Keys.advancedMode] = next.advancedMode
            prefs[Keys.hideAmounts] = next.hideAmounts
            prefs[Keys.appLock] = next.appLockEnabled
            prefs[Keys.biometric] = next.biometricEnabled
            next.pinHash?.let { prefs[Keys.pinHash] = it } ?: prefs.remove(Keys.pinHash)
            prefs[Keys.smsRetention] = next.rawSmsRetentionDays
            prefs[Keys.autoSenderDetection] = next.autoSenderDetection
            prefs[Keys.cloudAi] = next.cloudAiEnabled
            next.cloudAiConsentAt?.let { prefs[Keys.cloudAiConsent] = it.toEpochMilli() }
                ?: prefs.remove(Keys.cloudAiConsent)
            prefs[Keys.onDeviceModel] = next.onDeviceModelEnabled
            prefs[Keys.onDeviceModelName] = next.onDeviceModelName
            prefs[Keys.quietEnabled] = next.quietHoursEnabled
            prefs[Keys.quietStart] = next.quietStartMinute
            prefs[Keys.quietEnd] = next.quietEndMinute
            prefs[Keys.reasonReminderHours] = next.reasonReminderAfterHours
            prefs[Keys.digestHours] = next.dailyDigestAfterHours
            prefs[Keys.channels] = next.notificationChannelsJson
            next.lastBackupAt?.let { prefs[Keys.lastBackup] = it.toEpochMilli() }
            prefs[Keys.streak] = next.nudgeStreakDays
            next.lastZeroNeedsReasonAt?.let { prefs[Keys.lastZero] = it.toEpochMilli() }
        }
        return next
    }

    suspend fun setCurrency(unit: CurrencyUnit) = update { it.copy(currency = unit) }
    suspend fun setOnboardingDone() = update { it.copy(onboardingDone = true) }

    private fun Preferences.toModel(): AppPreferences {
        val defaults = AppPreferences()
        return AppPreferences(
            onboardingDone = this[Keys.onboardingDone] ?: defaults.onboardingDone,
            currency = this[Keys.currency]?.let { runCatching { CurrencyUnit.valueOf(it) }.getOrNull() }
                ?: defaults.currency,
            persianDigits = this[Keys.persianDigits] ?: defaults.persianDigits,
            darkTheme = this[Keys.theme] ?: defaults.darkTheme,
            advancedMode = this[Keys.advancedMode] ?: defaults.advancedMode,
            hideAmounts = this[Keys.hideAmounts] ?: defaults.hideAmounts,
            appLockEnabled = this[Keys.appLock] ?: defaults.appLockEnabled,
            biometricEnabled = this[Keys.biometric] ?: defaults.biometricEnabled,
            pinHash = this[Keys.pinHash],
            rawSmsRetentionDays = this[Keys.smsRetention] ?: defaults.rawSmsRetentionDays,
            autoSenderDetection = this[Keys.autoSenderDetection] ?: defaults.autoSenderDetection,
            cloudAiEnabled = this[Keys.cloudAi] ?: defaults.cloudAiEnabled,
            cloudAiConsentAt = this[Keys.cloudAiConsent]?.let { java.time.Instant.ofEpochMilli(it) },
            onDeviceModelEnabled = this[Keys.onDeviceModel] ?: defaults.onDeviceModelEnabled,
            onDeviceModelName = this[Keys.onDeviceModelName] ?: defaults.onDeviceModelName,
            quietHoursEnabled = this[Keys.quietEnabled] ?: defaults.quietHoursEnabled,
            quietStartMinute = this[Keys.quietStart] ?: defaults.quietStartMinute,
            quietEndMinute = this[Keys.quietEnd] ?: defaults.quietEndMinute,
            reasonReminderAfterHours = this[Keys.reasonReminderHours] ?: defaults.reasonReminderAfterHours,
            dailyDigestAfterHours = this[Keys.digestHours] ?: defaults.dailyDigestAfterHours,
            notificationChannelsJson = this[Keys.channels] ?: defaults.notificationChannelsJson,
            lastBackupAt = this[Keys.lastBackup]?.let { java.time.Instant.ofEpochMilli(it) },
            nudgeStreakDays = this[Keys.streak] ?: defaults.nudgeStreakDays,
            lastZeroNeedsReasonAt = this[Keys.lastZero]?.let { java.time.Instant.ofEpochMilli(it) },
        )
    }
}
