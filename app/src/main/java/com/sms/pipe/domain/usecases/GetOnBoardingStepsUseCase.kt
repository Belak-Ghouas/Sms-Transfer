package com.sms.pipe.domain.usecases

import com.sms.pipe.domain.repositories.SecureDataStoreRepository
import com.sms.pipe.utils.GsonHelper.deserialize
import com.sms.pipe.utils.KEY_STEPS
import com.sms.pipe.view.model.Step

class GetOnBoardingStepsUseCase(private val dataStoreRepository: SecureDataStoreRepository) {

    operator fun invoke(): List<Step> {
        val steps = dataStoreRepository.getString(KEY_STEPS)
        return if (steps.isEmpty()) emptyList() else steps.deserialize()
    }
}
