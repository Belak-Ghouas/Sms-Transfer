package com.sms.pipe.view

import android.os.SystemClock
import android.widget.Button
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.sms.pipe.R
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

const val EMAIL_VERIFICATION_RESEND_DELAY_MS = 60_000L

fun Button.updateEmailVerificationResend(availableAt: Long, isLoading: Boolean) {
    val remaining = (availableAt - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
    isEnabled = !isLoading && remaining == 0L
    text = if (remaining > 0L) {
        context.getString(R.string.email_forward_resend_countdown, (remaining + 999L) / 1000L)
    } else {
        context.getString(R.string.email_forward_send_code)
    }
}

fun LifecycleOwner.startEmailVerificationResend(
    availableAt: Long,
    onTick: () -> Unit
): Job = lifecycleScope.launch {
    while (true) {
        onTick()
        val remaining = availableAt - SystemClock.elapsedRealtime()
        if (remaining <= 0L) break
        delay(minOf(1000L, remaining))
    }
}
