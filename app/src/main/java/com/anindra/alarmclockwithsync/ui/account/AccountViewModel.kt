package com.anindra.alarmclockwithsync.ui.account

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.anindra.alarmclockwithsync.auth.AuthRepository
import com.anindra.alarmclockwithsync.auth.AuthUser
import com.anindra.alarmclockwithsync.auth.SignInResult
import com.anindra.alarmclockwithsync.data.settings.SettingsRepository
import com.anindra.alarmclockwithsync.sync.SyncManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AccountViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val syncManager: SyncManager,
    private val settings: SettingsRepository,
) : ViewModel() {

    val isConfigured: Boolean = auth.isConfigured

    val user: StateFlow<AuthUser?> = auth.user.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val lastSyncAt: StateFlow<Long?> = settings.lastSyncAt.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val syncing: StateFlow<Boolean> = syncManager.isSyncing().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    fun signIn(activityContext: Context) {
        if (_busy.value) return
        viewModelScope.launch {
            _busy.value = true
            _error.value = null
            when (val result = auth.signIn(activityContext)) {
                is SignInResult.Success -> {
                    // A fresh sign-in pulls everything: this is how alarms come back on a new phone.
                    settings.resetSyncState()
                    syncManager.onSignedIn()
                }
                SignInResult.Cancelled -> Unit
                is SignInResult.Error -> _error.value = result.message
            }
            _busy.value = false
        }
    }

    fun signOut() {
        viewModelScope.launch {
            syncManager.onSignedOut()
            auth.signOut()
            settings.resetSyncState()
        }
    }

    fun syncNow() = syncManager.syncNow()
}
