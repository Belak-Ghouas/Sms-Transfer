package com.sms.pipe.domain.usecases

import android.text.format.DateUtils.DAY_IN_MILLIS
import com.sms.pipe.domain.repositories.SecureDataStoreRepository
import com.sms.pipe.utils.KEY_IN_APP_REVIEW
import java.util.*

class NeedToShowInAppReview(private val dataStoreRepository: SecureDataStoreRepository) {

    operator fun invoke(): Boolean {
        val lastReview = dataStoreRepository.getString(KEY_IN_APP_REVIEW)
        if (lastReview.isNotEmpty()) {
            return if (Date().time - lastReview.toLong() >= DAY_IN_MILLIS) {
                dataStoreRepository.store(
                    KEY_IN_APP_REVIEW,
                    (Date().time + DAY_IN_MILLIS).toString()
                )
                true
            } else {
                false
            }
        }

        dataStoreRepository.store(KEY_IN_APP_REVIEW, Date().time.toString())
        return false
    }

}
