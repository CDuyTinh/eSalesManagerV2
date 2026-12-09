package com.tinhcd.myesalesmanager.data.remote.service

import com.tinhcd.myesalesmanager.data.remote.dto.AskAnswerDto
import com.tinhcd.myesalesmanager.data.remote.dto.AskRequestDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST

/** `mgr-ask`: a question about the team, answered by a model from the team's figures. */
interface AskService {

    @POST(PATH)
    suspend fun ask(@Body body: AskRequestDto): Response<AskAnswerDto>

    companion object {
        const val PATH = "mgr-ask"
    }
}
