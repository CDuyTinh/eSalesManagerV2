package com.tinhcd.myesalesmanager.feature.ask

import com.tinhcd.myesalesmanager.R
import com.tinhcd.myesalesmanager.domain.AppError
import com.tinhcd.myesalesmanager.domain.DataResult
import com.tinhcd.myesalesmanager.domain.model.AskAnswer
import com.tinhcd.myesalesmanager.domain.model.AskSource
import com.tinhcd.myesalesmanager.domain.repository.AskRepository
import com.tinhcd.myesalesmanager.feature.echoStrings
import com.tinhcd.myesalesmanager.feature.said
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

/** Hỏi nhanh: one question at a time, each answered or told why not, in the order asked. */
@OptIn(ExperimentalCoroutinesApi::class)
class AskViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = mockk<AskRepository>()
    private val today = AskSource(AskSource.Kind.OVERVIEW, LocalDate.of(2026, 12, 9))

    private fun viewModel() = AskViewModel(echoStrings(), repository)

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `a typed question is sent trimmed, the field cleared, and the answer shown under it`() = runTest(dispatcher) {
        val reply = CompletableDeferred<DataResult<AskAnswer>>()
        coEvery { repository.ask("Doanh số hôm nay?") } coAnswers { reply.await() }
        val vm = viewModel()

        vm.edit("  Doanh số hôm nay?  ")
        vm.send()
        advanceUntilIdle()

        val asking = vm.state.value
        assertEquals("", asking.input)
        assertEquals("Doanh số hôm nay?", asking.exchanges.single().question)
        assertTrue("waiting for the answer", asking.exchanges.single().pending)
        assertTrue(asking.busy)

        reply.complete(DataResult.Success(AskAnswer("48,6 triệu đ.", listOf(today))))
        advanceUntilIdle()

        val answered = vm.state.value.exchanges.single()
        assertEquals("48,6 triệu đ.", answered.answer)
        assertEquals(listOf(today), answered.sources)
        assertFalse(vm.state.value.busy)
    }

    @Test
    fun `nothing is sent for a blank field, or while a question is out`() = runTest(dispatcher) {
        coEvery { repository.ask(any()) } coAnswers { CompletableDeferred<DataResult<AskAnswer>>().await() }
        val vm = viewModel()

        vm.edit("   ")
        vm.send()
        assertTrue(vm.state.value.exchanges.isEmpty())

        vm.ask("Doanh số hôm nay?")
        vm.edit("Còn câu nữa")
        vm.send()
        vm.ask("Ai chưa ghé điểm nào?")
        advanceUntilIdle()

        assertEquals(1, vm.state.value.exchanges.size)
        assertEquals("the second question waits in the field", "Còn câu nữa", vm.state.value.input)
        coVerify(exactly = 1) { repository.ask(any()) }
    }

    @Test
    fun `a question is cut at what the server takes`() {
        val vm = viewModel()

        vm.edit("x".repeat(MAX_QUESTION + 20))

        assertEquals(MAX_QUESTION, vm.state.value.input.length)
    }

    @Test
    fun `each refusal is worded for what the manager can do about it`() = runTest(dispatcher) {
        val cases = listOf(
            AppError.Server(503, "hỏi nhanh chưa được bật") to R.string.ask_err_off,
            AppError.Server(429, "đã hết 30 câu hỏi hôm nay") to R.string.ask_err_limit,
            AppError.Server(403, "chỉ dành cho quản lý") to R.string.ask_err_forbidden,
            AppError.Server(502, "the AI is busy") to R.string.ask_err_busy,
            AppError.Server(504, "the AI took too long") to R.string.ask_err_busy,
            AppError.Server(500, "boom") to R.string.ask_err_other,
            AppError.Network() to R.string.error_network,
            AppError.Auth() to R.string.error_session_expired,
            AppError.Unknown() to R.string.ask_err_other,
        )
        for ((error, message) in cases) {
            coEvery { repository.ask(any()) } returns DataResult.Failure(error)
            val vm = viewModel()

            vm.ask("Doanh số?")
            advanceUntilIdle()

            val exchange = vm.state.value.exchanges.single()
            assertEquals("$error", said(message), exchange.error)
            assertNull(exchange.answer)
        }
    }

    @Test
    fun `a question that got no answer is asked again in its place`() = runTest(dispatcher) {
        coEvery { repository.ask("Top 3 khách hàng?") } returnsMany listOf(
            DataResult.Failure(AppError.Server(502, "busy")),
            DataResult.Success(AskAnswer("KH Bình An, 12 triệu đ.", emptyList())),
        )
        val vm = viewModel()
        vm.ask("Top 3 khách hàng?")
        advanceUntilIdle()
        val failed = vm.state.value.exchanges.single()

        vm.retry(failed.id)
        advanceUntilIdle()

        val retried = vm.state.value.exchanges.single()
        assertEquals(failed.id, retried.id)
        assertNull(retried.error)
        assertEquals("KH Bình An, 12 triệu đ.", retried.answer)
    }

    @Test
    fun `an answered question is not asked again`() = runTest(dispatcher) {
        coEvery { repository.ask(any()) } returns DataResult.Success(AskAnswer("Có.", emptyList()))
        val vm = viewModel()
        vm.ask("Có ai nghỉ phép không?")
        advanceUntilIdle()

        vm.retry(vm.state.value.exchanges.single().id)
        advanceUntilIdle()

        coVerify(exactly = 1) { repository.ask(any()) }
    }

    @Test
    fun `answers stay in the order the questions were asked`() = runTest(dispatcher) {
        coEvery { repository.ask(any()) } answers { DataResult.Success(AskAnswer("Đáp: ${firstArg<String>()}", emptyList())) }
        val vm = viewModel()

        listOf("Một?", "Hai?", "Ba?").forEach {
            vm.ask(it)
            advanceUntilIdle()
        }

        assertEquals(listOf("Đáp: Một?", "Đáp: Hai?", "Đáp: Ba?"), vm.state.value.exchanges.map { it.answer })
        assertEquals(listOf(0, 1, 2), vm.state.value.exchanges.map { it.id })
    }
}
