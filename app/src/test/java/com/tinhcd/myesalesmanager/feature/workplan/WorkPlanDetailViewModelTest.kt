package com.tinhcd.myesalesmanager.feature.workplan

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.testing.invoke
import com.tinhcd.myesalesmanager.R
import com.tinhcd.myesalesmanager.domain.AppError
import com.tinhcd.myesalesmanager.domain.DataResult
import com.tinhcd.myesalesmanager.domain.model.Manager
import com.tinhcd.myesalesmanager.domain.model.Position
import com.tinhcd.myesalesmanager.domain.model.SessionState
import com.tinhcd.myesalesmanager.domain.model.TeamWorkPlan
import com.tinhcd.myesalesmanager.domain.model.WorkPlanDetail
import com.tinhcd.myesalesmanager.domain.model.WorkPlanStatus
import com.tinhcd.myesalesmanager.domain.repository.AuthRepository
import com.tinhcd.myesalesmanager.domain.repository.WorkPlanRepository
import com.tinhcd.myesalesmanager.feature.echoStrings
import com.tinhcd.myesalesmanager.feature.said
import com.tinhcd.myesalesmanager.navigation.Destination
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * One work plan: ruling on a rep's, calling one off, and the manager's own
 * (sent up, reported done, called off). One dialog serves them all, so what
 * it confirms depends on how it was opened.
 */
@OptIn(ExperimentalCoroutinesApi::class)
// Robolectric for the Bundle that toRoute() reads the destination's arguments through.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class WorkPlanDetailViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = mockk<WorkPlanRepository>()
    private val me = Manager("m1", "gs01", "Nguyễn Văn Giám", Position.SS, "b0", "NPP01", "NPP Trung Tâm")
    private val auth = mockk<AuthRepository>().also { every { it.sessionState } returns flowOf(SessionState.SignedIn(me)) }

    private val detail = WorkPlanDetail(
        plan = TeamWorkPlan(
            id = "w1", salesperson = null, author = null, assignedByMe = false, categoryName = "Viếng thăm",
            objectKind = null, content = "Kiểm tra trưng bày", place = null, fromAt = "", toAt = "",
            status = WorkPlanStatus.SUBMITTED, result = null, reason = null, objectCount = 0,
        ),
        categoryId = "cat", note = null, objects = emptyList(), history = emptyList(), photos = emptyList(),
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        coEvery { repository.detail("w1") } returns DataResult.Success(detail)
        coEvery { repository.decide(any(), any(), any()) } returns DataResult.Success(Unit)
        coEvery { repository.cancel(any(), any()) } returns DataResult.Success(Unit)
        coEvery { repository.moveOwn(any(), any(), any()) } returns DataResult.Success(Unit)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.open() =
        WorkPlanDetailViewModel(echoStrings(), SavedStateHandle(route = Destination.PlanDetail("w1")), repository, auth)
            .also { advanceUntilIdle() }

    @Test
    fun `the plan and who is looking at it are loaded`() = runTest(dispatcher) {
        val vm = open()

        assertEquals(detail, vm.state.value.detail)
        assertEquals("m1", vm.state.value.meId)
    }

    @Test
    fun `approving a rep's plan is a ruling, said as approved`() = runTest(dispatcher) {
        val vm = open()
        vm.ask(approve = true)

        vm.confirm("", null)
        advanceUntilIdle()

        coVerify { repository.decide("w1", true, "") }
        assertEquals(said(R.string.status_approved), vm.state.value.message)
        assertNull(vm.state.value.pending)
    }

    @Test
    fun `refusing one sends the reason, said as refused`() = runTest(dispatcher) {
        val vm = open()
        vm.ask(approve = false)

        vm.confirm("Trùng lịch họp", null)
        advanceUntilIdle()

        coVerify { repository.decide("w1", false, "Trùng lịch họp") }
        assertEquals(said(R.string.mgv_1), vm.state.value.message)
    }

    @Test
    fun `calling a plan off cancels it rather than refusing it`() = runTest(dispatcher) {
        val vm = open()
        vm.askCancel()
        assertEquals(said(R.string.mgv_56), vm.state.value.pending!!.heading)

        vm.confirm("Đổi lịch", null)
        advanceUntilIdle()

        coVerify { repository.cancel("w1", "Đổi lịch") }
        coVerify(exactly = 0) { repository.decide(any(), any(), any()) }
        assertEquals(said(R.string.mgv_59), vm.state.value.message)
    }

    @Test
    fun `a ruling opened after a cancel is a ruling, not a cancel`() = runTest(dispatcher) {
        val vm = open()
        vm.askCancel()
        vm.dismiss()
        vm.ask(approve = true)

        vm.confirm("", null)
        advanceUntilIdle()

        coVerify { repository.decide("w1", true, "") }
        coVerify(exactly = 0) { repository.cancel(any(), any()) }
    }

    @Test
    fun `the manager's own plan is reported done or called off with words`() = runTest(dispatcher) {
        val vm = open()

        vm.askOwn(complete = true)
        assertEquals(said(R.string.mgv_54), vm.state.value.pending!!.reasonLabel)
        vm.confirm("Đã gặp NPP", null)
        advanceUntilIdle()
        val done = vm.state.value.message
        vm.askOwn(complete = false)
        vm.confirm("Bận họp", null)
        advanceUntilIdle()

        coVerify { repository.moveOwn("w1", WorkPlanStatus.COMPLETED, "Đã gặp NPP") }
        coVerify { repository.moveOwn("w1", WorkPlanStatus.CANCELLED, "Bận họp") }
        assertEquals(said(R.string.mgv_57), done)
        assertEquals(said(R.string.mgv_58), vm.state.value.message)
    }

    @Test
    fun `the manager's own draft is sent up for approval and the plan reloads`() = runTest(dispatcher) {
        val vm = open()

        vm.submitOwn()
        advanceUntilIdle()

        coVerify { repository.moveOwn("w1", WorkPlanStatus.SUBMITTED, null) }
        assertEquals(said(R.string.mgv_53), vm.state.value.message)
        coVerify(exactly = 2) { repository.detail("w1") }
    }

    @Test
    fun `a refused move keeps the dialog open with the reason`() = runTest(dispatcher) {
        coEvery {
            repository.decide(any(), any(), any())
        } returns DataResult.Failure(AppError.Rule("server", "Kế hoạch đã được duyệt"))
        val vm = open()
        vm.ask(approve = true)

        vm.confirm("", null)
        advanceUntilIdle()

        assertNotNull(vm.state.value.pending)
        assertFalse(vm.state.value.busy)
        assertEquals("Kế hoạch đã được duyệt", vm.state.value.message)
    }

    @Test
    fun `nothing is confirmed when no dialog is open`() = runTest(dispatcher) {
        val vm = open()

        vm.confirm("x", null)
        advanceUntilIdle()

        coVerify(exactly = 0) { repository.decide(any(), any(), any()) }
        coVerify(exactly = 0) { repository.moveOwn(any(), any(), any()) }
        assertTrue(vm.state.value.message == null)
    }
}
