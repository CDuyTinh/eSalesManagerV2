package com.tinhcd.myesalesmanager.feature.workplan

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.testing.invoke
import com.tinhcd.myesalesmanager.R
import com.tinhcd.myesalesmanager.core.ui.todayVn
import com.tinhcd.myesalesmanager.domain.DataResult
import com.tinhcd.myesalesmanager.domain.model.Position
import com.tinhcd.myesalesmanager.domain.model.TeamMember
import com.tinhcd.myesalesmanager.domain.model.TeamWorkPlan
import com.tinhcd.myesalesmanager.domain.model.WorkPlanPage
import com.tinhcd.myesalesmanager.domain.model.WorkPlanStatus
import com.tinhcd.myesalesmanager.domain.repository.AuthRepository
import com.tinhcd.myesalesmanager.domain.repository.WorkPlanRepository
import com.tinhcd.myesalesmanager.feature.approval.PendingDecision
import com.tinhcd.myesalesmanager.feature.echoStrings
import com.tinhcd.myesalesmanager.feature.said
import com.tinhcd.myesalesmanager.navigation.Destination
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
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
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.YearMonth

/**
 * The team's work plans: filtered by status and rep, as a list a month either
 * side of today or as a month calendar, and ruled on from the list.
 */
@OptIn(ExperimentalCoroutinesApi::class)
// Robolectric for the Bundle that toRoute() reads the destination's arguments through.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class TeamPlansViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = mockk<WorkPlanRepository>()
    private val ss = TeamMember("s1", "gs01", "Giám sát Một", Position.SS, null, null)
    private val rep = TeamMember("r1", "nv01", "Nhân viên Một", Position.SR, null, null, supervisorId = "s1")
    private val auth = mockk<AuthRepository>().also {
        every { it.supervisors } returns flowOf(listOf(ss))
        every { it.team } returns flowOf(listOf(rep))
    }

    /** A plan from 08:00 on [from] to 08:00 on [to], Vietnamese time. */
    private fun plan(id: String, from: String, to: String = from) = TeamWorkPlan(
        id = id, salesperson = null, author = null, assignedByMe = false, categoryName = "Viếng thăm",
        objectKind = null, content = "Kế hoạch $id", place = null, fromAt = "${from}T01:00:00+00:00", toAt = "${to}T01:00:00+00:00",
        status = WorkPlanStatus.SUBMITTED, result = null, reason = null, objectCount = 0,
    )

    private val page = WorkPlanPage(mapOf(WorkPlanStatus.SUBMITTED to 2), listOf(plan("w1", "2026-12-07")))

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        coEvery { repository.plans(any(), any(), any(), any(), any()) } returns DataResult.Success(page)
        coEvery { repository.decide(any(), any(), any()) } returns DataResult.Success(Unit)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.open(route: Destination.Plans = Destination.Plans()) =
        TeamPlansViewModel(echoStrings(), SavedStateHandle(route = route), repository, auth).also {
            it.refresh()
            advanceUntilIdle()
        }

    @Test
    fun `the list covers a month either side of today, with the status and owner the menu opened it with`() = runTest(dispatcher) {
        val vm = open(Destination.Plans(status = WorkPlanStatus.SUBMITTED.code, mine = true))
        val today = todayVn()

        coVerify {
            repository.plans(WorkPlanStatus.SUBMITTED, null, today.minusDays(30).toString(), today.plusDays(30).toString(), true)
        }
        assertEquals(page.items, vm.state.value.items)
        assertEquals(page.counts, vm.state.value.counts)
    }

    @Test
    fun `the rep filter offers the supervisors as well as the reps`() = runTest(dispatcher) {
        val vm = open()

        assertEquals(listOf(ss, rep), vm.state.value.team)
    }

    @Test
    fun `a filter clears the list and loads again with it`() = runTest(dispatcher) {
        val vm = open()

        vm.selectSalesperson("r1")
        assertEquals(emptyList<TeamWorkPlan>(), vm.state.value.items)
        advanceUntilIdle()

        coVerify { repository.plans(null, "r1", any(), any(), false) }
    }

    @Test
    fun `a slow answer for the filter just left does not overwrite the new one`() = runTest(dispatcher) {
        val slow = CompletableDeferred<DataResult<WorkPlanPage>>()
        coEvery { repository.plans(null, any(), any(), any(), any()) } coAnswers { slow.await() }
        val vm = open()

        vm.selectStatus(WorkPlanStatus.APPROVED)
        advanceUntilIdle()
        slow.complete(DataResult.Success(WorkPlanPage(emptyMap(), listOf(plan("old", "2026-12-01")))))
        advanceUntilIdle()

        assertEquals(page.items, vm.state.value.items)
    }

    @Test
    fun `the calendar loads the whole month on show`() = runTest(dispatcher) {
        val vm = open()
        val month = YearMonth.from(todayVn())

        vm.toggleCalendar()
        advanceUntilIdle()

        coVerify { repository.plans(null, null, month.atDay(1).toString(), month.atEndOfMonth().toString(), false) }
    }

    @Test
    fun `another month opens on its first day, this month on today`() = runTest(dispatcher) {
        val vm = open()
        vm.toggleCalendar()

        vm.showMonth(YearMonth.of(2025, 2))
        assertEquals(LocalDate.of(2025, 2, 1), vm.state.value.day)
        advanceUntilIdle()
        coVerify { repository.plans(null, null, "2025-02-01", "2025-02-28", false) }

        vm.showMonth(YearMonth.from(todayVn()))
        assertEquals(todayVn(), vm.state.value.day)
    }

    @Test
    fun `a plan spanning days is marked on each of them inside the month`() {
        val state = TeamPlansState(
            calendar = true,
            month = YearMonth.of(2026, 12),
            items = listOf(plan("a", "2026-11-29", "2026-12-02"), plan("b", "2026-12-02"), plan("c", "2027-01-05")),
        )

        assertEquals(
            mapOf(LocalDate.of(2026, 12, 1) to 1, LocalDate.of(2026, 12, 2) to 2),
            state.marks,
        )
    }

    @Test
    fun `the calendar lists the plans running on the picked day, the list everything`() {
        val items = listOf(plan("a", "2026-11-29", "2026-12-02"), plan("b", "2026-12-03"))
        val calendar =
            TeamPlansState(calendar = true, month = YearMonth.of(2026, 12), day = LocalDate.of(2026, 12, 2), items = items)

        assertEquals(listOf("a"), calendar.shown.map { it.id })
        assertEquals(listOf("a", "b"), calendar.copy(calendar = false).shown.map { it.id })
    }

    @Test
    fun `a plan ruled on from the list is said and the list reloads`() = runTest(dispatcher) {
        val vm = open()
        vm.ask(PendingDecision("w1", approve = false, title = "Kế hoạch w1"))

        vm.confirm("Thiếu khách hàng", null)
        advanceUntilIdle()

        coVerify { repository.decide("w1", false, "Thiếu khách hàng") }
        assertEquals(said(R.string.mgv_1), vm.state.value.message)
        assertNull(vm.state.value.pending)
        coVerify(exactly = 2) { repository.plans(any(), any(), any(), any(), any()) }
    }
}
