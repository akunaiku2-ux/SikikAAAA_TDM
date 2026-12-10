package com.drdisagree.teledrive.core.account

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Coordinates intentional multi-account login/switching flows so AppViewModel does not
 * misinterpret WaitingForPhoneNumber for a newly added account as a revoked session.
 */
object MultiAccountSessionGuard {
    private val _inAccountAuthFlow = MutableStateFlow(false)
    val inAccountAuthFlow: StateFlow<Boolean> = _inAccountAuthFlow.asStateFlow()

    fun beginAccountAuthFlow() {
        _inAccountAuthFlow.value = true
    }

    fun endAccountAuthFlow() {
        _inAccountAuthFlow.value = false
    }
}
