package com.tinhcd.myesalesmanager.feature.workplan

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.testing.invoke
import com.tinhcd.myesalesmanager.R
import com.tinhcd.myesalesmanager.core.ui.AppStrings
import com.tinhcd.myesalesmanager.domain.AppError
import com.tinhcd.myesalesmanager.domain.DataResult
import com.tinhcd.myesalesmanager.domain.model.AssignDraft
import com.tinhcd.myesalesmanager.domain.model.Manager
import com.tinhcd.myesalesmanager.domain.model.PlanRepeat
import com.tinhcd.myesalesmanager.domain.model.PlannableCustomer
import com.tinhcd.myesalesmanager.domain.model.Position
import com.tinhcd.myesalesmanager.domain.model.RepeatEvery
import com.tinhcd.myesalesmanager.domain.model.SessionState
import com.tinhcd.myesalesmanager.domain.model.StaffBrief
import com.tinhcd.myesalesmanager.domain.model.TeamMember
import com.tinhcd.myesalesmanager.domain.model.TeamWorkPlan
import com.tinhcd.myesalesmanager.domain.model.WorkCategory
import com.tinhcd.myesalesmanager.domain.model.WorkObjectKind
import com.tinhcd.myesalesmanager.domain.model.WorkPlanDetail
import com.tinhcd.myesalesmanager.domain.model.WorkPlanObject
import com.tinhcd.myesalesmanager.domain.model.WorkPlanStatus
import com.tinhcd.myesalesmanager.domain.repository.AuthRepository
import com.tinhcd.myesalesmanager.domain.repository.WorkPlanRepository
import com.tinhcd.myesalesmanager.navigation.Destination
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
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
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalTime

/**
 * Giao việc: what must be filled in before a task can go, what it can be
 * about, and which of the three ways it is saved: handed down (once or as a
 * series), the manager's own plan sent up, or a change to one already given.
 */
@OptIn(ExperimentalCoroutinesApi::class)
// Robolectric for the Bundle that toRoute() reads the destination's arguments through.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AssignWorkPlanViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = mockk<WorkPlanRepository>(relaxed = true)
    private val strings = mockk<AppStrings>(relaxed = true)

    private val me = Manager("m1", "gs01", "Nguyễn Văn Giám", Position.SS, "b0", "NPP01", "NPP Trung Tâm")
    private val nam = TeamMember("s1", "nvbh01", "Trần Văn Nam", Position.SR, null, branchId = "b1")
    private val hoa = TeamMember("s2", "nvbh02", "Lê Thị Hoa", Position.SR, null, branchId = "b2")

    private val visit = WorkCategory("cat-visit", "VISIT", "Viếng thăm", WorkObjectKind.CUSTOMER, fieldTraining = false)
    private val atDistributor =
        WorkCategory("cat-npp", "NPP", "Làm việc với NPP", WorkObjectKind.BRANCH, fieldTraining = false)
    private val meeting = WorkCategory("cat-meet", "MEET", "Họp", null, fieldTraining = false)

    private fun auth(team: List<TeamMember>) = mockk<AuthRepository>().also {
        every { it.sessionState } returns flowOf(SessionState.SignedIn(me))
        every { it.team } returns flowOf(team)
        every { it.supervisors } returns flowOf(emptyList())
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        coEvery { repository.categories() } returns DataResult.Success(listOf(visit, atDistributor, meeting))
        coEvery { repository.customersOf(any(), any()) } returns DataResult.Success(
            listOf(PlannableCustomer("c1", "KH001", "Tạp hóa Minh Anh", null)),
        )
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.open(
        team: List<TeamMember> = listOf(nam, hoa),
        self: Boolean = false,
        editId: String? = null,
    ): AssignWorkPlanViewModel {
        val route = Destination.AssignPlan(self = self, editId = editId)
        return AssignWorkPlanViewModel(strings, SavedStateHandle(route = route), repository, auth(team))
            .also { advanceUntilIdle() }
    }

    // --- The form on its own ------------------------------------------------------

    @Test
    fun `nothing goes until it says who, what, when, and about which objects`() {
        val ready = AssignState(
            team = listOf(nam), categories = listOf(visit), salespersonId = "s1", categoryId = "cat-visit",
            content = "Kiểm tra trưng bày", selected = setOf("c1"),
        )

        assertTrue(ready.canSave)
        assertFalse(ready.copy(content = "   ").canSave)
        assertFalse("an outlet visit needs outlets", ready.copy(selected = emptySet()).canSave)
        assertFalse("ending before it starts", ready.copy(from = LocalTime.of(14, 0), to = LocalTime.of(9, 0)).canSave)
        assertFalse(ready.copy(salespersonId = null).canSave)
        assertFalse(ready.copy(saving = true).canSave)
        assertTrue(
            "a meeting is about no objects",
            ready.copy(categories = listOf(meeting), categoryId = "cat-meet", selected = emptySet()).canSave,
        )
    }

    @Test
    fun `a task about people offers the manager first, then the team but not its own rep`() {
        val state = AssignState(
            me = me, team = listOf(nam, hoa), categories = listOf(WorkCategory("p", "P", "Kèm", WorkObjectKind.SALESPERSON, false)),
            categoryId = "p", salespersonId = "s1",
        )

        assertEquals(listOf("m1", "s2"), state.options.map { it.id })
        assertEquals(R.string.option_me, state.options.first().titleRes)
    }

    // --- The view model -----------------------------------------------------------

    @Test
    fun `a team of one is picked for you`() = runTest(dispatcher) {
        val vm = open(team = listOf(nam))

        assertEquals("s1", vm.state.value.salespersonId)
    }

    @Test
    fun `the manager's own plan is theirs, and is sent up rather than handed down`() = runTest(dispatcher) {
        coEvery { repository.planOwn(any()) } returns DataResult.Success("w1")
        val vm = open(self = true)
        vm.selectCategory("cat-meet")
        vm.setContent("Họp giao ban")

        vm.save()
        advanceUntilIdle()

        assertEquals("m1", vm.state.value.salespersonId)
        coVerify { repository.planOwn(match { it.salespersonId == "m1" && it.content == "Họp giao ban" }) }
        coVerify(exactly = 0) { repository.assign(any(), any()) }
        assertTrue(vm.state.value.done)
    }

    @Test
    fun `a task about outlets lists the rep's outlets, and a new rep starts the choice over`() = runTest(dispatcher) {
        val vm = open()
        vm.selectRep("s1")
        vm.selectCategory("cat-visit")
        advanceUntilIdle()
        vm.toggle("c1")

        vm.selectRep("s2")
        advanceUntilIdle()

        coVerify { repository.customersOf("s1", "") }
        coVerify { repository.customersOf("s2", "") }
        assertTrue(vm.state.value.selected.isEmpty())
        assertEquals("KH001 – Tạp hóa Minh Anh", vm.state.value.options.single().title)
    }

    @Test
    fun `a task at the distributor picks the rep's own distributor by itself`() = runTest(dispatcher) {
        val vm = open()
        vm.selectRep("s2")

        vm.selectCategory("cat-npp")

        assertEquals(setOf("b2"), vm.state.value.selected)
    }

    @Test
    fun `searching outlets waits for the typing to stop`() = runTest(dispatcher) {
        val vm = open()
        vm.selectRep("s1")
        vm.selectCategory("cat-visit")
        advanceUntilIdle()

        vm.onQuery("Min")
        advanceTimeBy(100)
        vm.onQuery("Minh")
        advanceUntilIdle()

        coVerify(exactly = 0) { repository.customersOf("s1", "Min") }
        coVerify(exactly = 1) { repository.customersOf("s1", "Minh") }
    }

    @Test
    fun `a start moved past the end pushes the end an hour later`() = runTest(dispatcher) {
        val vm = open()

        vm.setFrom(LocalTime.of(13, 0))

        assertEquals(LocalTime.of(14, 0), vm.state.value.to)
    }

    @Test
    fun `a series always ends after its first day`() = runTest(dispatcher) {
        val vm = open()
        val day = LocalDate.of(2026, 12, 8)
        vm.setDate(day)

        vm.setRepeatUntil(day.minusDays(2))

        assertEquals(day.plusDays(1), vm.state.value.repeatUntil)
    }

    @Test
    fun `a series is handed down saying how often and until when, at Vietnamese times`() = runTest(dispatcher) {
        val draft = slot<AssignDraft>()
        val repeat = slot<PlanRepeat>()
        coEvery { repository.assign(capture(draft), capture(repeat)) } returns DataResult.Success("4")
        val vm = open()
        vm.selectRep("s1")
        vm.selectCategory("cat-meet")
        vm.setContent("Họp đầu tuần")
        vm.setDate(LocalDate.of(2026, 12, 7))
        vm.setRepeat(RepeatEvery.WEEK)
        vm.setRepeatUntil(LocalDate.of(2026, 12, 28))

        vm.save()
        advanceUntilIdle()

        assertEquals("2026-12-07T08:00+07:00", draft.captured.fromAt)
        assertEquals("2026-12-07T12:00+07:00", draft.captured.toAt)
        assertEquals(PlanRepeat(RepeatEvery.WEEK, "2026-12-28"), repeat.captured)
        assertTrue(vm.state.value.done)
    }

    @Test
    fun `a refused save keeps the form and says why`() = runTest(dispatcher) {
        coEvery {
            repository.assign(any(), any())
        } returns DataResult.Failure(AppError.Rule("server", "Nhân viên đã có lịch giờ này"))
        val vm = open()
        vm.selectRep("s1")
        vm.selectCategory("cat-meet")
        vm.setContent("Họp")

        vm.save()
        advanceUntilIdle()

        assertEquals("Nhân viên đã có lịch giờ này", vm.state.value.message)
        assertFalse(vm.state.value.done)
        assertFalse(vm.state.value.saving)
        assertEquals("Họp", vm.state.value.content)
    }

    @Test
    fun `a task being changed is filled in from what it was, and saved as a change`() = runTest(dispatcher) {
        coEvery { repository.detail("w1") } returns DataResult.Success(
            WorkPlanDetail(
                plan = TeamWorkPlan(
                    id = "w1", salesperson = StaffBrief("s1", "nvbh01", "Trần Văn Nam"), author = null,
                    assignedByMe = true, categoryName = "Viếng thăm", objectKind = WorkObjectKind.CUSTOMER,
                    content = "Kiểm tra trưng bày", place = null,
                    fromAt = "2026-12-08T01:30:00Z", toAt = "2026-12-08T04:00:00Z",
                    status = WorkPlanStatus.APPROVED, result = null, reason = null, objectCount = 1,
                ),
                categoryId = "cat-visit",
                note = null,
                objects = listOf(WorkPlanObject(WorkObjectKind.CUSTOMER, "c1", "KH001", "Tạp hóa Minh Anh", null)),
                history = emptyList(),
                photos = emptyList(),
            ),
        )
        coEvery { repository.update(any(), any()) } returns DataResult.Success(Unit)
        val vm = open(editId = "w1")

        val s = vm.state.value
        assertEquals("s1", s.salespersonId)
        assertEquals(LocalDate.of(2026, 12, 8), s.date)
        assertEquals("the server's UTC is shown as Vietnamese time", LocalTime.of(8, 30), s.from)
        assertEquals(LocalTime.of(11, 0), s.to)
        assertEquals(setOf("c1"), s.selected)
        assertNull(s.message)

        vm.save()
        advanceUntilIdle()

        coVerify { repository.update("w1", match { it.fromAt == "2026-12-08T08:30+07:00" }) }
        coVerify(exactly = 0) { repository.assign(any(), any()) }
    }
}
