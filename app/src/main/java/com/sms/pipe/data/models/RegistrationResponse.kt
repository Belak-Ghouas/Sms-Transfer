package com.sms.pipe.data.models

data class RegistrationResponse(
    val verificationRequired: Boolean,
    val verificationToken: String?
)
