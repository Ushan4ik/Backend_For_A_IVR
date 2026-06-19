package com.example.demo.player

data class PlayerProfileResponse(
    val id: String,
    val email: String,
    val nickname: String,
    val level: Int,
    val finLiteracyScore: Int,
    val interests: List<String>
)

data class SetInterestsRequest(val text: String)

data class UpdateProgressRequest(
    val finLiteracyScore: Int? = null,
    val level: Int? = null
)
