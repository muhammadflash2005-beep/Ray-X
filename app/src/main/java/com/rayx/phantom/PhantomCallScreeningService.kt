package com.rayx.phantom

import android.telecom.Call
import android.telecom.CallScreeningService
import android.util.Log

class PhantomCallScreeningService : CallScreeningService() {
    override fun onScreenCall(details: Call.Details) {
        val direction = details.callDirection
        val hasNumber = !details.handle?.schemeSpecificPart.isNullOrBlank()
        val account = details.accountHandle?.id ?: "unknown"
        val enabled = getSharedPreferences("phantom_settings", MODE_PRIVATE)
            .getBoolean("ghost_mode_enabled", false)

        if (direction != Call.Details.DIRECTION_INCOMING) {
            Log.i(TAG, "Screening callback ignored: direction=$direction account=$account")
            return
        }

        val response = if (enabled) {
            Log.i(TAG, "Incoming call screened: numberPresent=$hasNumber account=$account decision=REJECT")
            CallResponse.Builder()
                .setDisallowCall(true)
                .setRejectCall(true)
                .setSkipCallLog(false)
                .setSkipNotification(true)
                .build()
        } else {
            Log.i(TAG, "Incoming call screened: numberPresent=$hasNumber account=$account decision=ALLOW_GHOST_MODE_OFF")
            CallResponse.Builder().build()
        }

        try {
            respondToCall(details, response)
        } catch (error: Exception) {
            Log.e(TAG, "Failed to submit call-screening response", error)
            throw error
        }
    }

    companion object {
        private const val TAG = "PHANTOM"
    }
}
