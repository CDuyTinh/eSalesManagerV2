package com.tinhcd.myesalesmanager.feature.personal

import com.tinhcd.myesalesmanager.R
import com.tinhcd.myesalesmanager.domain.AppError
import com.tinhcd.myesalesmanager.domain.DataResult
import com.tinhcd.myesalesmanager.domain.model.LeaveBoard
import com.tinhcd.myesalesmanager.domain.model.LeaveType
import com.tinhcd.myesalesmanager.domain.model.MyLeave
import com.tinhcd.myesalesmanager.domain.repository.PersonalRepository
import com.tinhcd.myesalesmanager.feature.echoStrings
import com.tinhcd.myesalesmanager.feature.said
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

/** Nghỉ phép của tôi: the manager's own leave requests, made and withdrawn. */
@OptIn(ExperimentalCoroutinesApi::class)
class MyLeaveViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = mockk<PersonalRepository>()

    private val annual = LeaveType("a", "NP", "Nghỉ phép năm", isPaid = true)
    private val unpaid = LeaveType("u", "KL", "Nghỉ không lương", isPaid = false)
    private val pending = MyLeave(
        id = "l1", typeName = "Nghỉ phép năm", isPaid = true, fromDate = "2026-12-24", toDate = "2026-12-25",
        reason = "Về quê", status = "pending", decisionNote = null, decidedAt = null,
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        coEvery { repository.leave() } returns DataResult.Success(LeaveBoard(listOf(annual, unpaid), listOf(pending)))
        coEvery { repository.requestLeave(any(), any(), any(), any()) } returns DataResult.Success(Unit)
        coEvery { repository.withdrawLeave(any()) } returns DataResult.Success(Unit)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.open() = MyLeaveViewModel(echoStrings(), repository).also { advanceUntilIdle() }

    @Test
    fun `a new request starts on the first kind of leave`() = runTest(dispatcher) {
        val vm = open()

        vm.newRequest()

        assertEquals("a", vm.state.value.draft!!.typeId)
    }

    @Test
    fun `a request needs a kind, a span that runs forwards, and a reason`() = runTest(dispatcher) {
        coEvery { repository.leave() } returns DataResult.Success(LeaveBoard(emptyList(), emptyList()))
        val vm = open()
        vm.newRequest()

        vm.submit()
        assertEquals(said(R.string.mgv_9), vm.state.value.message)

        vm.edit { it.copy(typeId = "a", from = LocalDate.of(2026, 12, 25), to = LocalDate.of(2026, 12, 24)) }
        vm.submit()
        assertEquals(said(R.string.mgv_10), vm.state.value.message)

        vm.edit { it.copy(to = LocalDate.of(2026, 12, 25), reason = "  ") }
        vm.submit()
        assertEquals(said(R.string.mgv_11), vm.state.value.message)

        advanceUntilIdle()
        coVerify(exactly = 0) { repository.requestLeave(any(), any(), any(), any()) }
    }

    @Test
    fun `a one-day request is sent with its dates, and the list reloads`() = runTest(dispatcher) {
        val vm = open()
        vm.newRequest()
        vm.edit { it.copy(typeId = "u", from = LocalDate.of(2027, 1, 2), to = LocalDate.of(2027, 1, 2), reason = "Việc nhà") }

        vm.submit()
        advanceUntilIdle()

        coVerify { repository.requestLeave("u", "2027-01-02", "2027-01-02", "Việc nhà") }
        assertNull(vm.state.value.draft)
        assertEquals(said(R.string.mgv_12), vm.state.value.message)
        coVerify(exactly = 2) { repository.leave() }
    }

    @Test
    fun `a pending request is withdrawn`() = runTest(dispatcher) {
        val vm = open()
        vm.askWithdraw(pending)

        vm.withdraw()
        advanceUntilIdle()

        coVerify { repository.withdrawLeave("l1") }
        assertNull(vm.state.value.withdrawing)
        assertEquals(said(R.string.mgv_13), vm.state.value.message)
    }

    @Test
    fun `the form cannot be dismissed while it is being sent, and stays open when refused`() = runTest(dispatcher) {
        val reply = CompletableDeferred<DataResult<Unit>>()
        coEvery { repository.requestLeave(any(), any(), any(), any()) } coAnswers { reply.await() }
        val vm = open()
        vm.newRequest()
        vm.edit { it.copy(reason = "Khám bệnh") }
        vm.submit()
        advanceUntilIdle()

        vm.dismiss()
        assertNotNull(vm.state.value.draft)

        reply.complete(DataResult.Failure(AppError.Rule("server", "Trùng với đơn đã gửi")))
        advanceUntilIdle()
        assertNotNull(vm.state.value.draft)
        assertEquals("Trùng với đơn đã gửi", vm.state.value.message)
    }
}
