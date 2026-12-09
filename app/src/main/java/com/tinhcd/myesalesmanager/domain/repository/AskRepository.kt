package com.tinhcd.myesalesmanager.domain.repository

import com.tinhcd.myesalesmanager.domain.DataResult
import com.tinhcd.myesalesmanager.domain.model.AskAnswer

/** Hỏi nhanh: questions about the team, answered from its figures. */
interface AskRepository {
    suspend fun ask(question: String): DataResult<AskAnswer>
}
