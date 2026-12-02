package com.sms.pipe.view

import com.sms.pipe.view.MainActivity.AdRequestGate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdRequestGateTest {
    @Test
    fun deniedConsentDoesNotStartAdsOrBlockALaterPermittedRequest() {
        val gate = AdRequestGate()

        assertNull(gate.begin(canRequestAds = false))
        assertNotNull(gate.begin(canRequestAds = true))
    }

    @Test
    fun repeatedConsentCallbacksDoNotStartDuplicateRequests() {
        val gate = AdRequestGate()
        val request = requireNotNull(gate.begin(canRequestAds = true))

        assertNull(gate.begin(canRequestAds = true))
        assertTrue(gate.isCurrent(request))
    }

    @Test
    fun changingPrivacyChoicesInvalidatesPendingRequestsAndAllowsAFreshRequest() {
        val gate = AdRequestGate()
        val oldRequest = requireNotNull(gate.begin(canRequestAds = true))

        gate.reset()

        assertFalse(gate.isCurrent(oldRequest))
        assertNull(gate.begin(canRequestAds = false))
        val newRequest = requireNotNull(gate.begin(canRequestAds = true))
        assertTrue(gate.isCurrent(newRequest))
        assertFalse(gate.isCurrent(oldRequest))
    }
}
