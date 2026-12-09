package com.tinhcd.myesalesmanager.data.remote.dto

import kotlinx.serialization.Serializable

@Serializable
data class AskRequestDto(val question: String)

@Serializable
data class AskAnswerDto(
    val answer: String,
    val sources: List<AskSourceDto> = emptyList(),
)

/** A tool the model called, with the day or month it read (YYYY-MM-DD). */
@Serializable
data class AskSourceDto(
    val tool: String,
    val date: String? = null,
    val month: String? = null,
)
