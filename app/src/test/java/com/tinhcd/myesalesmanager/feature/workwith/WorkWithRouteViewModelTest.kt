package com.tinhcd.myesalesmanager.feature.workwith

import com.tinhcd.myesalesmanager.R
import com.tinhcd.myesalesmanager.core.location.LocationProvider
import com.tinhcd.myesalesmanager.core.ui.todayVn
import com.tinhcd.myesalesmanager.domain.AppError
import com.tinhcd.myesalesmanager.domain.DataResult
import com.tinhcd.myesalesmanager.domain.model.Position
import com.tinhcd.myesalesmanager.domain.model.TeamMember
import com.tinhcd.myesalesmanager.domain.model.WorkWithRoute
import com.tinhcd.myesalesmanager.domain.model.WorkWithStop
import com.tinhcd.myesalesmanager.domain.repository.AuthRepository
import com.tinhcd.myesalesmanager.domain.repository.WorkWithRepository
import com.tinhcd.myesalesmanager.feature.echoStrings
import com.tinhcd.myesalesmanager.feature.said
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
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

/**
 * Đi tuyến cùng: the supervisor picks a rep, sees their day, and checks in
 * alongside them, one call at a time.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class WorkWithRouteViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = mockk<WorkWithRepository>()
    private val location = mockk<LocationProvider>()
    private val team = MutableStateFlow(emptyList<TeamMember>())
    private val auth = mockk<AuthRepository>().also { every { it.team } returns team }

    private val rep1 = TeamMember("r1", "nv01", "Nhân viên Một", Position.SR, null, null)
    private val rep2 = TeamMember("r2", "nv02", "Nhân viên Hai", Position.SR, null, null)

    private fun stop(id: String, myVisit: String? = null) = WorkWithStop(
        customerId = id, code = "KH00$id", name = "Tạp hóa $id", address = null, lat = null, lng = null, planned = true,
        repStatus = null, repCheckIn = null, repOrderAmount = 0, myVisitId = myVisit, myStatus = null,
    )

    private fun day(openVisit: String? = null) = WorkWithRoute("2026-12-07", rep = null, openVisitId = openVisit, stops = listOf(stop("1")))

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        coEvery { repository.route(any(), any()) } returns DataResult.Success(day())
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.open() = WorkWithRouteViewModel(echoStrings(), repository, location, auth).also {
        team.value = listOf(rep1, rep2)
        advanceUntilIdle()
    }

    @Test
    fun `the screen waits for the team, then shows the first rep's day`() = runTest(dispatcher) {
        val vm = WorkWithRouteViewModel(echoStrings(), repository, location, auth)
        advanceUntilIdle()
        coVerify(exactly = 0) { repository.route(any(), any()) }

        team.value = listOf(rep1, rep2)
        advanceUntilIdle()

        assertEquals("r1", vm.state.value.repId)
        coVerify { repository.route("r1", todayVn().toString()) }
        assertEquals(day(), vm.state.value.route)
    }

    @Test
    fun `another rep clears the day shown and loads theirs`() = runTest(dispatcher) {
        val vm = open()

        vm.selectRep("r2")
        assertNull(vm.state.value.route)
        advanceUntilIdle()

        coVerify { repository.route("r2", todayVn().toString()) }
    }

    @Test
    fun `a stop with the supervisor's call already open goes straight in`() = runTest(dispatcher) {
        val vm = open()

        vm.onStop(stop("1", myVisit = "v7"))

        assertEquals("v7", vm.state.value.openVisit)
        assertNull(vm.state.value.confirm)
    }

    @Test
    fun `no second call while one is open elsewhere`() = runTest(dispatcher) {
        coEvery { repository.route(any(), any()) } returns DataResult.Success(day(openVisit = "v7"))
        val vm = open()

        vm.onStop(stop("2"))

        assertNull(vm.state.value.confirm)
        assertEquals(said(R.string.mgv_74), vm.state.value.message)
    }

    @Test
    fun `checking in goes ahead without a location and opens the new call`() = runTest(dispatcher) {
        coEvery { location.currentLocation() } returns null
        coEvery { repository.checkIn("r1", "2", null) } returns DataResult.Success("v8")
        val vm = open()
        vm.onStop(stop("2"))

        vm.checkIn()
        advanceUntilIdle()

        assertEquals("v8", vm.state.value.openVisit)
        assertNull(vm.state.value.confirm)
    }

    @Test
    fun `a refused check-in closes the question and says why`() = runTest(dispatcher) {
        coEvery { location.currentLocation() } throws SecurityException("no permission")
        coEvery {
            repository.checkIn(any(), any(), any())
        } returns DataResult.Failure(AppError.Rule("server", "Nhân viên chưa vào ca"))
        val vm = open()
        vm.onStop(stop("2"))

        vm.checkIn()
        advanceUntilIdle()

        assertNull(vm.state.value.confirm)
        assertNull(vm.state.value.openVisit)
        assertEquals("Nhân viên chưa vào ca", vm.state.value.message)
    }
}
