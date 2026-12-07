package com.tinhcd.myesalesmanager.feature.shell

import com.tinhcd.myesalesmanager.BuildConfig
import com.tinhcd.myesalesmanager.domain.AppError
import com.tinhcd.myesalesmanager.domain.DataResult
import com.tinhcd.myesalesmanager.domain.model.Manager
import com.tinhcd.myesalesmanager.domain.model.Position
import com.tinhcd.myesalesmanager.domain.model.SessionState
import com.tinhcd.myesalesmanager.domain.model.TeamMember
import com.tinhcd.myesalesmanager.domain.model.WorkDay
import com.tinhcd.myesalesmanager.domain.repository.AuthRepository
import com.tinhcd.myesalesmanager.domain.repository.PersonalRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The shell around every tab: who is signed in, whether a newer build must
 * or may be installed, and whether the manager's own working day is open.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ShellViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val me = Manager("m1", "gs01", "Nguyễn Văn Giám", Position.SS, "b0", "NPP01", "NPP Trung Tâm")
    private val rep = TeamMember("r1", "nv01", "Nhân viên Một", Position.SR, null, null)
    private val session = MutableStateFlow<SessionState>(SessionState.SignedIn(me))
    private val settings = MutableStateFlow(emptyMap<String, String>())
    private val auth = mockk<AuthRepository>().also {
        every { it.sessionState } returns session
        every { it.team } returns MutableStateFlow(listOf(rep))
        every { it.settings } returns settings
    }
    private val personal = mockk<PersonalRepository>().also { every { it.unread } returns MutableStateFlow(0) }

    private val now = BuildConfig.VERSION_CODE

    private fun day(checkIn: String?, checkOut: String?) =
        WorkDay("2026-12-07", "NPP Trung Tâm", null, null, null, checkInAt = checkIn, checkOutAt = checkOut, openVisits = 0)

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    /** A shell with its screen watching, as the flows only run while watched. */
    private fun TestScope.open() = ShellViewModel(auth, personal).also { vm ->
        backgroundScope.launch { vm.state.collect {} }
        backgroundScope.launch { vm.update.collect {} }
        advanceUntilIdle()
    }

    @Test
    fun `the signed-in manager and their team are shown, and signing out is noticed`() = runTest(dispatcher) {
        val vm = open()
        assertEquals(me, vm.state.value.manager)
        assertEquals(listOf(rep), vm.state.value.team)

        session.value = SessionState.SignedOut
        advanceUntilIdle()

        assertTrue(vm.state.value.signedOut)
        assertFalse(vm.state.value.loading)
    }

    @Test
    fun `this build being the latest asks for nothing`() = runTest(dispatcher) {
        settings.value = mapOf("manager_version_latest" to "$now", "manager_version_min" to "$now")

        assertNull(open().update.value)
    }

    @Test
    fun `an optional update put off stays away, until a newer one appears`() = runTest(dispatcher) {
        settings.value = mapOf("manager_version_latest" to "${now + 1}", "manager_update_note" to "Sửa lỗi bản đồ")
        val vm = open()
        assertEquals(UpdateNotice(false, now + 1, "Sửa lỗi bản đồ", null), vm.update.value)

        vm.postponeUpdate()
        advanceUntilIdle()
        assertNull(vm.update.value)

        settings.value = mapOf("manager_version_latest" to "${now + 2}")
        advanceUntilIdle()
        assertEquals(now + 2, vm.update.value?.latestCode)
    }

    @Test
    fun `a required update cannot be put off`() = runTest(dispatcher) {
        settings.value = mapOf("manager_version_latest" to "${now + 1}", "manager_version_min" to "${now + 1}")
        val vm = open()

        vm.postponeUpdate()
        advanceUntilIdle()

        assertTrue(vm.update.value!!.required)
    }

    @Test
    fun `the day is open between clocking in and out, and a failed check changes nothing`() = runTest(dispatcher) {
        val vm = open()
        assertNull("unknown until checked", vm.dayOpen.value)

        coEvery { personal.workDay(any()) } returns DataResult.Success(day("2026-12-07T01:00:00+00:00", null))
        vm.refreshDay()
        advanceUntilIdle()
        assertEquals(true, vm.dayOpen.value)

        coEvery { personal.workDay(any()) } returns DataResult.Failure(AppError.Network())
        vm.refreshDay()
        advanceUntilIdle()
        assertEquals(true, vm.dayOpen.value)

        coEvery {
            personal.workDay(any())
        } returns DataResult.Success(day("2026-12-07T01:00:00+00:00", "2026-12-07T10:00:00+00:00"))
        vm.refreshDay()
        advanceUntilIdle()
        assertEquals(false, vm.dayOpen.value)
    }
}
