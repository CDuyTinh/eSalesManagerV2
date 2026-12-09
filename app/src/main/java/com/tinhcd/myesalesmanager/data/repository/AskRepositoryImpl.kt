package com.tinhcd.myesalesmanager.data.repository

import com.tinhcd.myesalesmanager.data.remote.dto.AskRequestDto
import com.tinhcd.myesalesmanager.data.remote.dto.AskSourceDto
import com.tinhcd.myesalesmanager.data.remote.http.PostgrestException
import com.tinhcd.myesalesmanager.data.remote.http.orThrow
import com.tinhcd.myesalesmanager.data.remote.service.AskService
import com.tinhcd.myesalesmanager.domain.AppError
import com.tinhcd.myesalesmanager.domain.DataResult
import com.tinhcd.myesalesmanager.domain.model.AskAnswer
import com.tinhcd.myesalesmanager.domain.model.AskSource
import com.tinhcd.myesalesmanager.domain.repository.AskRepository
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AskRepositoryImpl @Inject constructor(
    private val service: AskService,
) : AskRepository {

    override suspend fun ask(question: String): DataResult<AskAnswer> = try {
        val answer = service.ask(AskRequestDto(question)).orThrow()
        DataResult.Success(AskAnswer(answer.answer.trim(), answer.sources.map { it.toDomain() }))
    } catch (e: PostgrestException) {
        // 503: not switched on; 429: today's questions used up; 403: not a manager;
        // 502/504: the model is busy or slow. The screen words each.
        DataResult.Failure(AppError.Server(e.status, e.message))
    } catch (e: Exception) {
        DataResult.Failure(e.toAppError())
    }

    private fun AskSourceDto.toDomain() = AskSource(
        kind = when (tool) {
            "team_overview" -> AskSource.Kind.OVERVIEW
            "team_visits" -> AskSource.Kind.VISITS
            "team_sales" -> AskSource.Kind.SALES
            "pending_approvals" -> AskSource.Kind.APPROVALS
            else -> AskSource.Kind.OTHER
        },
        date = (date ?: month)?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
    )
}
