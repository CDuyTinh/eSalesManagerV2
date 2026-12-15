package com.tinhcd.myesalesmanager.feature.route

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.testing.invoke
import com.tinhcd.myesalesmanager.R
import com.tinhcd.myesalesmanager.core.ui.formatDay
import com.tinhcd.myesalesmanager.core.ui.todayVn
import com.tinhcd.myesalesmanager.domain.AppError
import com.tinhcd.myesalesmanager.domain.DataResult
import com.tinhcd.myesalesmanager.domain.model.RouteCandidate
import com.tinhcd.myesalesmanager.domain.model.RouteDetail
import com.tinhcd.myesalesmanager.domain.model.RouteOutlet
import com.tinhcd.myesalesmanager.domain.repository.AuthRepository
import com.tinhcd.myesalesmanager.domain.repository.RouteRepository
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
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * One route: changing when an outlet is called on, adding and removing
 * outlets, arranging the call order, and handing the route to another rep.
 */
@OptIn(ExperimentalCoroutinesApi::class)
// Robolectric for the Bundle that toRoute() reads the destination's arguments through.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RouteDetailViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = mockk<RouteRepository>()
    private val auth = mockk<AuthRepository>().also { every { it.team } returns flowOf(emptyList()) }

    private fun outlet(id: String, days: List<Int> = listOf(1)) = RouteOutlet(
        customerId = id, code = "KH00$id", name = "Tạp hóa $id", address = null, visitOrder = id.toInt(),
        weekdays = days, weeks = emptyList(), lastVisit = null, lastOrder = null,
    )

    private val route =
        RouteDetail("r1", "T2-01", "Thứ 2", rep = null, outlets = listOf(outlet("1"), outlet("2"), outlet("3")), history = emptyList())

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        coEvery { repository.detail("r1") } returns DataResult.Success(route)
        coEvery { repository.setOutlet(any(), any(), any(), any()) } returns DataResult.Success(Unit)
        coEvery { repository.reorder(any(), any()) } returns DataResult.Success(Unit)
        coEvery { repository.assign(any(), any(), any(), any()) } returns DataResult.Success(Unit)
        coEvery { repository.removeOutlet(any(), any()) } returns DataResult.Success(Unit)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.open() =
        RouteDetailViewModel(echoStrings(), SavedStateHandle(route = Destination.RouteDetail("r1")), repository, auth).also {
            advanceUntilIdle()
        }

    @Test
    fun `the route is loaded on opening`() = runTest(dispatcher) {
        val vm = open()

        assertEquals(route, vm.state.value.route)
    }

    @Test
    fun `an outlet's days are changed and saved in order, then the route reloads`() = runTest(dispatcher) {
        val vm = open()
        vm.editOutlet(outlet("2", days = listOf(5, 1)))
        vm.toggleDay(3)
        vm.toggleDay(1)
        vm.toggleWeek(2)

        vm.saveSchedule()
        advanceUntilIdle()

        coVerify { repository.setOutlet("r1", "2", listOf(3, 5), listOf(2)) }
        assertNull("the dialog closes", vm.state.value.edit)
        assertEquals(said(R.string.mgv_41), vm.state.value.message)
        coVerify(exactly = 2) { repository.detail("r1") }
    }

    @Test
    fun `an outlet picked from the search is added, and said to be added`() = runTest(dispatcher) {
        val vm = open()
        vm.pickCandidate(RouteCandidate("9", "KH009", "Quán Cô Tư", null, onRoutes = null))
        vm.toggleDay(6)

        vm.saveSchedule()
        advanceUntilIdle()

        coVerify { repository.setOutlet("r1", "9", listOf(6), emptyList()) }
        assertEquals(said(R.string.mgv_40), vm.state.value.message)
    }

    @Test
    fun `a refused change keeps its dialog open with the reason`() = runTest(dispatcher) {
        coEvery { repository.setOutlet(any(), any(), any(), any()) } returns
            DataResult.Failure(AppError.Rule("server", "KH009 đã có trên tuyến T5-01"))
        val vm = open()
        vm.editOutlet(outlet("2"))

        vm.saveSchedule()
        advanceUntilIdle()

        assertNotNull(vm.state.value.edit)
        assertEquals("KH009 đã có trên tuyến T5-01", vm.state.value.message)
    }

    @Test
    fun `removing an outlet names it`() = runTest(dispatcher) {
        val vm = open()
        vm.askRemove(outlet("3"))

        vm.remove()
        advanceUntilIdle()

        coVerify { repository.removeOutlet("r1", "3") }
        assertEquals(said(R.string.mgv_42, "KH003"), vm.state.value.message)
        assertNull(vm.state.value.removing)
    }

    @Test
    fun `the call order is rearranged one place at a time, never past either end, and saved as ids`() = runTest(dispatcher) {
        val vm = open()
        vm.startOrdering()

        vm.move(2, -1) // 1, 3, 2
        vm.move(0, -1) // nothing above the first
        vm.move(2, +1) // nothing below the last
        vm.saveOrder()
        advanceUntilIdle()

        coVerify { repository.reorder("r1", listOf("1", "3", "2")) }
        assertNull(vm.state.value.ordering)
        assertEquals(said(R.string.mgv_43), vm.state.value.message)
    }

    @Test
    fun `a hand-over from today takes effect now, from a later day waits for it`() = runTest(dispatcher) {
        val vm = open()
        val later = todayVn().plusDays(7)

        vm.assign("s2", "Chia lại tuyến", todayVn())
        advanceUntilIdle()
        val now = vm.state.value.message
        vm.assign("s2", "", later)
        advanceUntilIdle()

        coVerify { repository.assign("r1", "s2", "Chia lại tuyến", null) }
        coVerify { repository.assign("r1", "s2", "", later.toString()) }
        assertEquals(said(R.string.mgv_45), now)
        assertEquals(said(R.string.mgv_44, formatDay(later)), vm.state.value.message)
    }

    @Test
    fun `the outlet search waits for the typing to stop`() = runTest(dispatcher) {
        coEvery { repository.candidates("r1", any()) } returns DataResult.Success(emptyList())
        val vm = open()
        vm.openCandidates()
        advanceUntilIdle()

        vm.queryCandidates("Cô")
        advanceTimeBy(100)
        vm.queryCandidates("Cô Tư")
        advanceUntilIdle()

        coVerify(exactly = 0) { repository.candidates("r1", "Cô") }
        coVerify(exactly = 1) { repository.candidates("r1", "Cô Tư") }
    }

    @Test
    fun `results arriving after the search is closed do not reopen it`() = runTest(dispatcher) {
        val reply = CompletableDeferred<DataResult<List<RouteCandidate>>>()
        coEvery { repository.candidates("r1", "") } coAnswers { reply.await() }
        val vm = open()
        vm.openCandidates()
        advanceUntilIdle()

        vm.dismiss()
        reply.complete(DataResult.Success(listOf(RouteCandidate("9", "KH009", "Quán Cô Tư", null, null))))
        advanceUntilIdle()

        assertNull(vm.state.value.candidates)
    }

    @Test
    fun `a dialog cannot be dismissed while its change is being saved`() = runTest(dispatcher) {
        val reply = CompletableDeferred<DataResult<Unit>>()
        coEvery { repository.setOutlet(any(), any(), any(), any()) } coAnswers { reply.await() }
        val vm = open()
        vm.editOutlet(outlet("2"))
        vm.saveSchedule()
        advanceUntilIdle()

        vm.dismiss()

        assertTrue(vm.state.value.busy)
        assertNotNull(vm.state.value.edit)
        reply.complete(DataResult.Success(Unit))
        advanceUntilIdle()
        assertNull(vm.state.value.edit)
    }
}
