package com.tinhcd.myesalesmanager.data.repository

import com.tinhcd.myesalesmanager.data.FunctionServer
import com.tinhcd.myesalesmanager.data.field
import com.tinhcd.myesalesmanager.data.json
import com.tinhcd.myesalesmanager.data.remote.service.AskService
import com.tinhcd.myesalesmanager.domain.AppError
import com.tinhcd.myesalesmanager.domain.DataResult
import com.tinhcd.myesalesmanager.domain.model.AskSource
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

/** Hỏi nhanh, through mgr-ask: the question goes up, the answer and its figures come back. */
class AskRepositoryTest {

    @get:Rule
    val functions = FunctionServer()

    private val repository by lazy { AskRepositoryImpl(functions.service(AskService::class.java)) }

    @Test
    fun `the answer comes back with the figures it was drawn from`() = runTest {
        functions.reply(
            """
            {"answer":"  Hôm nay nhóm bán 48,6 triệu đ.\n",
             "sources":[{"tool":"team_overview","date":"2026-12-09"},
                        {"tool":"team_sales","month":"2026-11-01"},
                        {"tool":"pending_approvals"},
                        {"tool":"something_new","date":"not a day"}]}
            """,
        )

        val answer = (repository.ask("Doanh số nhóm hôm nay?") as DataResult.Success).data

        val request = functions.request()
        assertEquals("POST", request.method)
        assertTrue(request.url.encodedPath.endsWith("/mgr-ask"))
        assertEquals("Doanh số nhóm hôm nay?", request.json.field("question"))
        assertEquals("Hôm nay nhóm bán 48,6 triệu đ.", answer.text)
        assertEquals(
            listOf(
                AskSource(AskSource.Kind.OVERVIEW, LocalDate.of(2026, 12, 9)),
                AskSource(AskSource.Kind.SALES, LocalDate.of(2026, 11, 1)),
                AskSource(AskSource.Kind.APPROVALS, null),
                AskSource(AskSource.Kind.OTHER, null),
            ),
            answer.sources,
        )
    }

    @Test
    fun `an answer with no figures named has no sources`() = runTest {
        functions.reply("""{"answer":"Tôi chỉ trả lời về số liệu của nhóm."}""")

        val answer = (repository.ask("Thời tiết?") as DataResult.Success).data

        assertEquals(emptyList<AskSource>(), answer.sources)
    }

    @Test
    fun `a refusal keeps its status, which says what kind it is`() = runTest {
        functions.reply("""{"message":"đã hết 30 câu hỏi hôm nay"}""", code = 429)

        val result = repository.ask("Thêm một câu?")

        assertEquals(DataResult.Failure(AppError.Server(429, "đã hết 30 câu hỏi hôm nay")), result)
    }

    @Test
    fun `no connection is a network error`() = runTest {
        functions.goOffline()

        val result = repository.ask("Doanh số?")

        assertTrue("$result", (result as DataResult.Failure).error is AppError.Network)
    }
}
