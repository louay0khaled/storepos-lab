package com.louay.storepos.data.session

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "session")

/** Fake-auth session: shop identity kept locally in DataStore, no server at all. */
data class SessionState(
    val storeName: String = "",
    val ownerPhone: String = "",
    val pin: String = "",
    val loggedIn: Boolean = false,
    /** Owner's shop logo (v1.9): absolute path of the stored PNG, "" = none. */
    val logoPath: String = ""
) {
    val hasProfile: Boolean get() = storeName.isNotBlank()
}

class SessionRepository(private val context: Context) {

    private object Keys {
        val STORE_NAME = stringPreferencesKey("store_name")
        val OWNER_PHONE = stringPreferencesKey("owner_phone")
        val PIN = stringPreferencesKey("pin")
        val LOGGED_IN = booleanPreferencesKey("logged_in")
        val LOGO_PATH = stringPreferencesKey("logo_path")
    }

    val session: Flow<SessionState> = context.dataStore.data.map { prefs ->
        SessionState(
            storeName = prefs[Keys.STORE_NAME] ?: "",
            ownerPhone = prefs[Keys.OWNER_PHONE] ?: "",
            pin = prefs[Keys.PIN] ?: "",
            loggedIn = prefs[Keys.LOGGED_IN] ?: false,
            logoPath = prefs[Keys.LOGO_PATH] ?: ""
        )
    }

    /**
     * In-memory "unlocked during THIS process" flag (v1.9; semantics
     * changed in v1.9.2). Starts false in every fresh process — so with
     * the security switch ON a cold start demands authentication even
     * though [SessionState.loggedIn] is persisted — and flips
     * synchronously (no DataStore round-trip) from [unlock] / [lock].
     * Since v1.9.2 [lock] is called ONLY when the app is closed: the
     * Recents task is swiped away (LockOnTaskRemovedService), MainActivity
     * finishes for real, or the owner logs out. Mere backgrounding never
     * locks anymore (the v1.9 lock-on-exit observer was removed as too
     * annoying). The security gate in AppRoot consults this flag ONLY when
     * the master switch is on; with the switch off the app never locks.
     */
    private val _unlockedInProcess = MutableStateFlow(false)
    val unlockedInProcess: StateFlow<Boolean> = _unlockedInProcess

    /** Locks NOW (process keeps running, UI returns to the auth gate). */
    fun lock() {
        _unlockedInProcess.value = false
    }

    /** First-run setup: create the shop profile and start the session. */
    suspend fun setupProfile(storeName: String, ownerPhone: String, pin: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.STORE_NAME] = storeName
            prefs[Keys.OWNER_PHONE] = ownerPhone
            prefs[Keys.PIN] = pin
            prefs[Keys.LOGGED_IN] = true
        }
        _unlockedInProcess.value = true
    }

    /** Settings: edit the shop identity (name + owner phone) without touching the session. */
    suspend fun updateProfile(storeName: String, ownerPhone: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.STORE_NAME] = storeName
            prefs[Keys.OWNER_PHONE] = ownerPhone
        }
    }

    /** Settings: set or replace the PIN; an empty string removes it entirely. */
    suspend fun setPin(pin: String) {
        context.dataStore.edit { prefs -> prefs[Keys.PIN] = pin }
    }

    /** Returning shop: mark the session as active (PIN already checked in UI when set). */
    suspend fun unlock() {
        _unlockedInProcess.value = true
        context.dataStore.edit { prefs -> prefs[Keys.LOGGED_IN] = true }
    }

    suspend fun logout() {
        _unlockedInProcess.value = false
        context.dataStore.edit { prefs -> prefs[Keys.LOGGED_IN] = false }
    }

    /** Settings/backup: persist the shop logo path ("" removes the logo). */
    suspend fun setLogoPath(path: String) {
        context.dataStore.edit { prefs ->
            if (path.isBlank()) prefs.remove(Keys.LOGO_PATH) else prefs[Keys.LOGO_PATH] = path
        }
    }
}
