package com.tinhcd.myesalesmanager.feature.personal

import com.tinhcd.myesalesmanager.R
import com.tinhcd.myesalesmanager.core.location.LocationProvider
import com.tinhcd.myesalesmanager.domain.AppError
import com.tinhcd.myesalesmanager.domain.DataResult
import com.tinhcd.myesalesmanager.domain.model.WorkDay
import com.tinhcd.myesalesmanager.domain.model.WorkNote
import com.tinhcd.myesalesmanager.domain.repository.AuthRepository
import com.tinhcd.myesalesmanager.domain.repository.PersonalRepository
import com.tinhcd.myesalesmanager.feature.echoStrings
import com.tinhcd.myesalesmanager.feature.said
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

/** The manager's own pages: work notes, clocking in and out, and the password. */
@OptIn(ExperimentalCoroutinesApi::class)
class PersonalViewModelsTest {

    private val dispatcher = StandardTestDispatcher()
    private val personal = mockk<PersonalRepository>()
    private val auth = mockk<AuthRepository>()
    private val location = mockk<LocationProvider>()

    private val note =
        WorkNote("n1", "Gọi NPP về hàng cận date", body = null, dueOn = null, done = false, result = null, doneAt = null, createdAt = null)

    private fun day(checkIn: String? = null) =
        WorkDay("2026-12-07", "NPP Trung Tâm", null, null, null, checkInAt = checkIn, checkOutAt = null, openVisits = 0)

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        coEvery { personal.notes() } returns DataResult.Success(listOf(note))
        coEvery { personal.addNote(any(), any(), any()) } returns DataResult.Success(Unit)
        coEvery { personal.completeNote(any(), any()) } returns DataResult.Success(Unit)
        coEvery { personal.deleteNote(any()) } returns DataResult.Success(Unit)
        coEvery { personal.punch(any(), any(), any()) } returns DataResult.Success(Unit)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.notes() = WorkNotesViewModel(echoStrings(), personal).also { advanceUntilIdle() }

    private fun TestScope.workDay(today: WorkDay): WorkDayViewModel {
        coEvery { personal.workDay(any()) } returns DataResult.Success(today)
        return WorkDayViewModel(echoStrings(), personal, location).also {
            it.refresh()
            advanceUntilIdle()
        }
    }

    // Work notes

    @Test
    fun `a note needs a title, and goes with its due day`() = runTest(dispatcher) {
        val vm = notes()
        vm.newNote()

        vm.add()
        assertEquals(said(R.string.mgv_25), vm.state.value.message)

        vm.edit { it.copy(title = "Họp giao ban", body = "Phòng 2", dueOn = LocalDate.of(2026, 12, 9)) }
        vm.add()
        advanceUntilIdle()

        coVerify(exactly = 1) { personal.addNote(any(), any(), any()) }
        coVerify { personal.addNote("Họp giao ban", "Phòng 2", "2026-12-09") }
        assertNull(vm.state.value.draft)
        assertEquals(said(R.string.mgv_26), vm.state.value.message)
    }

    @Test
    fun `a note is done only with what came of it`() = runTest(dispatcher) {
        val vm = notes()
        vm.askComplete(note)

        vm.complete("  ")
        assertEquals(said(R.string.mgv_27), vm.state.value.message)

        vm.complete("NPP giao bù thứ Năm")
        advanceUntilIdle()

        coVerify(exactly = 1) { personal.completeNote(any(), any()) }
        coVerify { personal.completeNote("n1", "NPP giao bù thứ Năm") }
        assertEquals(said(R.string.mgv_28), vm.state.value.message)
        assertNull(vm.state.value.completing)
    }

    @Test
    fun `a deleted note is gone after the list reloads`() = runTest(dispatcher) {
        val vm = notes()
        vm.askDelete(note)
        coEvery { personal.notes() } returns DataResult.Success(emptyList())

        vm.delete()
        advanceUntilIdle()

        coVerify { personal.deleteNote("n1") }
        assertEquals(emptyList<WorkNote>(), vm.state.value.notes)
        assertEquals(said(R.string.mgv_29), vm.state.value.message)
    }

    // The working day

    @Test
    fun `before clocking in the punch clocks in, after it clocks out`() = runTest(dispatcher) {
        coEvery { location.currentLocation() } returns null
        val morning = workDay(day())

        morning.punch()
        advanceUntilIdle()
        assertEquals(said(R.string.mgv_23), morning.state.value.message)

        val evening = workDay(day(checkIn = "2026-12-07T01:00:00+00:00"))
        evening.punch()
        advanceUntilIdle()
        assertEquals(said(R.string.mgv_24), evening.state.value.message)

        coVerify { personal.punch(day(), true, null) }
        coVerify { personal.punch(day(checkIn = "2026-12-07T01:00:00+00:00"), false, null) }
    }

    @Test
    fun `a punch refused says why and leaves the day as it was`() = runTest(dispatcher) {
        coEvery { location.currentLocation() } throws SecurityException("no permission")
        coEvery {
            personal.punch(any(), any(), any())
        } returns DataResult.Failure(AppError.Rule("server", "Còn 1 lượt ghé chưa đóng"))
        val vm = workDay(day(checkIn = "2026-12-07T01:00:00+00:00"))

        vm.punch()
        advanceUntilIdle()

        assertFalse(vm.state.value.punching)
        assertEquals("Còn 1 lượt ghé chưa đóng", vm.state.value.message)
        coVerify(exactly = 1) { personal.workDay(any()) }
    }

    // The password

    @Test
    fun `a new password must meet every rule, match its confirmation, and differ from the current one`() {
        val good = PasswordState(current = "Cu@12345", new = "Moi#2026x", confirm = "Moi#2026x")
        assertTrue(good.canSubmit)

        assertFalse("too short", good.copy(new = "Mo#1x", confirm = "Mo#1x").canSubmit)
        assertFalse("no capital", good.copy(new = "moi#2026x", confirm = "moi#2026x").canSubmit)
        assertFalse("no digit", good.copy(new = "Moi#abcdx", confirm = "Moi#abcdx").canSubmit)
        assertFalse("no symbol", good.copy(new = "Moi2026xx", confirm = "Moi2026xx").canSubmit)
        assertFalse("not confirmed", good.copy(confirm = "Moi#2026y").canSubmit)
        assertTrue(good.copy(confirm = "Moi#2026y").confirmMismatch)
        assertFalse("the current one again", good.copy(current = "Moi#2026x").canSubmit)
        assertFalse("no current one", good.copy(current = "").canSubmit)
    }

    @Test
    fun `a changed password leaves no password in the fields`() = runTest(dispatcher) {
        coEvery { auth.changePassword("Cu@12345", "Moi#2026x") } returns DataResult.Success(Unit)
        val vm = PasswordViewModel(echoStrings(), auth)
        vm.edit { it.copy(current = "Cu@12345", new = "Moi#2026x", confirm = "Moi#2026x") }

        vm.save()
        advanceUntilIdle()

        assertEquals(PasswordState(changed = true), vm.state.value)
    }

    @Test
    fun `a wrong current password is said as such, and typing again clears it`() = runTest(dispatcher) {
        coEvery { auth.changePassword(any(), any()) } returns DataResult.Failure(AppError.Auth("invalid_credentials"))
        val vm = PasswordViewModel(echoStrings(), auth)
        vm.edit { it.copy(current = "Sai@12345", new = "Moi#2026x", confirm = "Moi#2026x") }

        vm.save()
        advanceUntilIdle()
        assertEquals(said(R.string.err_current_password_wrong), vm.state.value.error)
        assertFalse(vm.state.value.saving)

        vm.edit { it.copy(current = "Cu@12345") }
        assertNull(vm.state.value.error)
    }
}
