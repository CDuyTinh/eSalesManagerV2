package com.tinhcd.myesalesmanager.feature

import com.tinhcd.myesalesmanager.core.ui.KpiThresholds
import com.tinhcd.myesalesmanager.core.ui.todayVn
import com.tinhcd.myesalesmanager.domain.AppError
import com.tinhcd.myesalesmanager.domain.DataResult
import com.tinhcd.myesalesmanager.domain.model.BranchPlace
import com.tinhcd.myesalesmanager.domain.model.EdacSession
import com.tinhcd.myesalesmanager.domain.model.PlacePick
import com.tinhcd.myesalesmanager.domain.model.Position
import com.tinhcd.myesalesmanager.domain.model.StaffBrief
import com.tinhcd.myesalesmanager.domain.model.TeamDashboard
import com.tinhcd.myesalesmanager.domain.model.TeamMember
import com.tinhcd.myesalesmanager.domain.repository.AuthRepository
import com.tinhcd.myesalesmanager.domain.repository.DashboardRepository
import com.tinhcd.myesalesmanager.domain.repository.EdacRepository
import com.tinhcd.myesalesmanager.feature.dashboard.DashboardViewModel
import com.tinhcd.myesalesmanager.feature.edac.EdacHomeViewModel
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
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/**
 * Tab Tổng quan (a day never past today, filters that let go of what they
 * cover) and the EDAC home (a plan begun is reopened, one not begun started).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class OverviewAndCoachingViewModelsTest {

    private val dispatcher = StandardTestDispatcher()
    private val dashboard = mockk<DashboardRepository>()
    private val edac = mockk<EdacRepository>()

    private fun branch(id: String, area: String, region: String) = BranchPlace(id, "NPP $id", area, "Vùng $area", region, "Miền $region")

    private val ss = TeamMember("s1", "gs01", "Giám sát Một", Position.SS, null, null, branch = branch("b1", "a1", "n"))
    private val rep1 =
        TeamMember("r1", "nv01", "Nhân viên Một", Position.SR, null, null, branch = branch("b1", "a1", "n"))
    private val rep2 =
        TeamMember("r2", "nv02", "Nhân viên Hai", Position.SR, null, null, branch = branch("b2", "a1", "n"))
    private val rep3 =
        TeamMember("r3", "nv03", "Nhân viên Ba", Position.SR, null, null, branch = branch("b3", "a2", "s"))

    private val auth = mockk<AuthRepository>().also {
        every { it.team } returns flowOf(listOf(rep1, rep2, rep3))
        every { it.supervisors } returns flowOf(listOf(ss))
        every { it.settings } returns flowOf(mapOf("dashboard_kpi_green" to "95", "dashboard_kpi_yellow" to "60"))
    }

    private fun session(trainingId: String?) = EdacSession(
        planId = "w1", content = "Huấn luyện nv01", fromAt = "", toAt = "", rep = StaffBrief("r1", "nv01", "Nhân viên Một"),
        trainingId = trainingId, currentStep = 0, completed = false,
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        coEvery { dashboard.overview(any(), any(), any(), any()) } returns DataResult.Success(mockk<TeamDashboard>())
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.overview() = DashboardViewModel(echoStrings(), dashboard, auth).also {
        advanceUntilIdle()
        it.refresh()
        advanceUntilIdle()
    }

    private fun TestScope.coaching() = EdacHomeViewModel(echoStrings(), edac, auth).also { advanceUntilIdle() }

    // Tổng quan

    @Test
    fun `the colour bands come from head office's settings`() = runTest(dispatcher) {
        assertEquals(KpiThresholds(green = 95, blue = 60), overview().state.value.kpi)
    }

    @Test
    fun `the day goes back freely but never past today`() = runTest(dispatcher) {
        val vm = overview()

        vm.shiftDay(+1)
        assertEquals(todayVn(), vm.state.value.date)

        vm.shiftDay(-3)
        advanceUntilIdle()
        assertEquals(todayVn().minusDays(3), vm.state.value.date)
        coVerify { dashboard.overview(todayVn().minusDays(3).toString(), null, null, null) }

        vm.today()
        assertEquals(todayVn(), vm.state.value.date)
    }

    @Test
    fun `an area is sent as the distributors in it that the team belongs to`() = runTest(dispatcher) {
        val vm = overview()

        vm.selectPlace(PlacePick.Area("a1"))
        advanceUntilIdle()

        coVerify { dashboard.overview(todayVn().toString(), null, null, listOf("b1", "b2")) }
    }

    @Test
    fun `a wider pick lets go of the narrower ones below it`() = runTest(dispatcher) {
        val vm = overview()
        vm.selectSupervisor("s1")
        vm.selectSalesperson("r1")

        vm.selectSupervisor("s2")
        assertNull("a rep of another SS is let go", vm.state.value.salespersonId)

        vm.selectSalesperson("r2")
        vm.selectPlace(PlacePick.Region("s"))
        assertNull(vm.state.value.supervisorId)
        assertNull(vm.state.value.salespersonId)
        advanceUntilIdle()

        coVerify { dashboard.overview(any(), null, null, listOf("b3")) }
    }

    // EDAC home

    @Test
    fun `a coaching plan already begun is reopened, not begun again`() = runTest(dispatcher) {
        val vm = coaching()

        vm.open(session(trainingId = "t1"))
        advanceUntilIdle()

        assertEquals("t1", vm.state.value.open)
        coVerify(exactly = 0) { edac.start(any(), any()) }
    }

    @Test
    fun `a coaching plan not yet begun is started from the plan`() = runTest(dispatcher) {
        coEvery { edac.start(null, "w1") } returns DataResult.Success("t2")
        val vm = coaching()

        vm.open(session(trainingId = null))
        advanceUntilIdle()

        assertEquals("t2", vm.state.value.open)
    }

    @Test
    fun `a day started for a rep with no plan closes the picker, a refusal keeps it with the reason`() = runTest(dispatcher) {
        coEvery { edac.start("r1", null) } returns DataResult.Success("t3")
        coEvery { edac.start("r2", null) } returns DataResult.Failure(AppError.Rule("server", "Nhân viên đã có buổi hôm nay"))
        val vm = coaching()

        vm.pickRep()
        vm.start("r2", null)
        advanceUntilIdle()
        assertEquals("Nhân viên đã có buổi hôm nay", vm.state.value.message)
        assertEquals(true, vm.state.value.picking)

        vm.start("r1", null)
        advanceUntilIdle()
        assertFalse(vm.state.value.picking)
        assertEquals("t3", vm.state.value.open)
    }

    @Test
    fun `today's plans and the last sixty days are loaded`() = runTest(dispatcher) {
        coEvery { edac.sessions(any()) } returns DataResult.Success(listOf(session(null)))
        coEvery { edac.history(any(), any()) } returns DataResult.Success(emptyList())
        val vm = coaching()

        vm.refresh()
        advanceUntilIdle()

        coVerify { edac.sessions(todayVn().toString()) }
        coVerify { edac.history(todayVn().minusDays(60).toString(), todayVn().toString()) }
        assertEquals(1, vm.state.value.sessions!!.size)
    }
}
