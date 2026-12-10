package com.relentless.music.data.account

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The signed-in YouTube session: the web cookies from the sign-in page, which channel requests act as, and the
 * account's name and picture for the UI. Kept in private preferences (backups are off for this app).
 */
data class Account(
    val cookie: String = "",
    val visitorData: String = "",
    /** "brand||user" for a brand channel, "user||" for the account's own channel. */
    val dataSyncId: String = "",
    /** Which Google account of the session (0 = the first signed in). */
    val authUser: Int = 0,
    val name: String = "",
    val email: String = "",
    val avatar: String = "",
    /** False until the user picked a channel after signing in (asked only when there is more than one). */
    val channelChosen: Boolean = false,
) {
    val signedIn: Boolean get() = cookie.contains("SAPISID=") || cookie.contains("__Secure-3PAPISID=")
}

class AccountStore(context: Context) {
    private val prefs = context.getSharedPreferences("account", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(read())
    val state: StateFlow<Account> = _state
    val current: Account get() = _state.value

    private fun read() = Account(
        cookie = prefs.getString("cookie", "")!!,
        visitorData = prefs.getString("visitorData", "")!!,
        dataSyncId = prefs.getString("dataSyncId", "")!!,
        authUser = prefs.getInt("authUser", 0),
        name = prefs.getString("name", "")!!,
        email = prefs.getString("email", "")!!,
        avatar = prefs.getString("avatar", "")!!,
        channelChosen = prefs.getBoolean("channelChosen", false),
    )

    private fun update(change: (Account) -> Account) {
        val next = change(_state.value)
        prefs.edit {
            putString("cookie", next.cookie)
            putString("visitorData", next.visitorData)
            putString("dataSyncId", next.dataSyncId)
            putInt("authUser", next.authUser)
            putString("name", next.name)
            putString("email", next.email)
            putString("avatar", next.avatar)
            putBoolean("channelChosen", next.channelChosen)
        }
        _state.value = next
    }

    fun signIn(cookie: String, visitorData: String, dataSyncId: String) = update {
        Account(cookie = cookie, visitorData = visitorData.ifBlank { it.visitorData }, dataSyncId = dataSyncId)
    }

    fun chooseChannel(authUser: Int, dataSyncId: String) = update {
        it.copy(authUser = authUser, dataSyncId = dataSyncId, channelChosen = true, name = "", avatar = "")
    }

    fun setProfile(name: String, email: String?, avatar: String?) = update {
        it.copy(name = name, email = email.orEmpty(), avatar = avatar.orEmpty())
    }

    fun setVisitorData(v: String) = update { it.copy(visitorData = v) }

    /** Forgets the session but keeps the anonymous visitor id. */
    fun signOut() = update { Account(visitorData = it.visitorData) }
}
