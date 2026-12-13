package com.sms.pipe.services

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SendEmailWorkerTest {
    @Test
    fun temporaryServerErrorsAreRetriedOnlyWithinTheAttemptLimit() {
        for (status in listOf(500, 502, 503, 504)) {
            assertTrue(SendEmailWorker.shouldRetry(status, 0))
            assertTrue(SendEmailWorker.shouldRetry(status, 3))
            assertFalse(SendEmailWorker.shouldRetry(status, 4))
        }
        for (status in listOf(400, 401, 403, 429, 501)) {
            assertFalse(SendEmailWorker.shouldRetry(status, 0))
        }
    }
}
