package com.sms.pipe.domain.usecases

import com.sms.pipe.domain.repositories.UserRepository
import com.sms.pipe.utils.Result

class SignUpUseCase (private val userRepository: UserRepository) {

    suspend operator fun invoke(email:String,username:String, password:String):Result<String>{
        return userRepository.signUp(email,username,password)
    }

    suspend fun resumeVerification(email: String, password: String): Result<String> =
        userRepository.resumeRegistrationVerification(email, password)
}
