package com.tinhcd.myesalesmanager.feature.workwith

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.testing.invoke
import com.tinhcd.myesalesmanager.R
import com.tinhcd.myesalesmanager.core.location.LocationProvider
import com.tinhcd.myesalesmanager.core.photo.PhotoStore
import com.tinhcd.myesalesmanager.core.photo.PhotoTarget
import com.tinhcd.myesalesmanager.domain.AppError
import com.tinhcd.myesalesmanager.domain.DataResult
import com.tinhcd.myesalesmanager.domain.model.DisplayScore
import com.tinhcd.myesalesmanager.domain.model.DisplayToScore
import com.tinhcd.myesalesmanager.domain.model.WorkWithVisit
import com.tinhcd.myesalesmanager.domain.repository.WorkWithRepository
import com.tinhcd.myesalesmanager.feature.echoStrings
import com.tinhcd.myesalesmanager.feature.said
import com.tinhcd.myesalesmanager.navigation.Destination
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.verify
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The supervisor's own call while working with a rep: scoring a display (the
 * count, the verdict, the photos) and checking out.
 */
@OptIn(ExperimentalCoroutinesApi::class)
// Robolectric for the Bundle that toRoute() reads the destination's arguments through.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class WorkWithVisitViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = mockk<WorkWithRepository>()
    private val photos = mockk<PhotoStore>().also { every { it.delete(any()) } just runs }
    private val location = mockk<LocationProvider>()

    private val program = DisplayToScore(
        programId = "p1", programCode = "TB2609", programName = "Trưng bày Tết", levelId = "l1", levelName = "Mức 1",
        requiredFaces = 6, registered = true, myAuditId = null, myFaces = null, myAchieved = null, myPhotos = 0,
        repAuditDate = null, repFaces = null, repAchieved = null,
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        coEvery { repository.visit("v9") } returns DataResult.Success(mockk<WorkWithVisit>(relaxed = true))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.open() =
        WorkWithVisitViewModel(echoStrings(), SavedStateHandle(route = Destination.WorkWithVisit("v9")), repository, photos, location)
            .also { advanceUntilIdle() }

    private fun WorkWithVisitViewModel.shoot(path: String, saved: Boolean = true) {
        every { photos.newTarget() } returns PhotoTarget(path, mockk())
        newShot()
        onShot(saved)
    }

    @Test
    fun `a score already given is filled back in`() = runTest(dispatcher) {
        val vm = open()

        vm.openScore(program.copy(myFaces = 7, myAchieved = true))

        assertEquals("7", vm.state.value.draft!!.faces)
        assertTrue(vm.state.value.draft!!.achieved)
    }

    @Test
    fun `typing the count keeps digits only and suggests the verdict, which stays the supervisor's`() = runTest(dispatcher) {
        val vm = open()
        vm.openScore(program)

        vm.setFaces("7 mặt")
        assertEquals("7", vm.state.value.draft!!.faces)
        assertTrue("7 faces meet the 6 required", vm.state.value.draft!!.achieved)

        vm.setFaces("5")
        assertFalse(vm.state.value.draft!!.achieved)

        vm.setAchieved(true)
        assertTrue("the supervisor overrules the count", vm.state.value.draft!!.achieved)

        vm.setFaces("123456")
        assertEquals("at most four digits", "1234", vm.state.value.draft!!.faces)
    }

    @Test
    fun `a photo kept joins the score, one abandoned is deleted`() = runTest(dispatcher) {
        val vm = open()
        vm.openScore(program)

        vm.shoot("/cache/a.jpg")
        vm.shoot("/cache/b.jpg", saved = false)

        assertEquals(listOf("/cache/a.jpg"), vm.state.value.draft!!.photos)
        verify { photos.delete("/cache/b.jpg") }
    }

    @Test
    fun `closing a score deletes its photos`() = runTest(dispatcher) {
        val vm = open()
        vm.openScore(program)
        vm.shoot("/cache/a.jpg")

        vm.closeScore()

        verify { photos.delete("/cache/a.jpg") }
        assertNull(vm.state.value.draft)
    }

    @Test
    fun `a score needs a count, then at least one photo, before it is sent`() = runTest(dispatcher) {
        val vm = open()
        vm.openScore(program)

        vm.saveScore()
        assertEquals(said(R.string.mgv_75), vm.state.value.message)

        vm.setFaces("7")
        vm.saveScore()
        assertEquals(said(R.string.mgv_76), vm.state.value.message)

        coVerify(exactly = 0) { repository.scoreDisplay(any()) }
    }

    @Test
    fun `a complete score is sent, closed, said, and the visit reloaded`() = runTest(dispatcher) {
        coEvery { repository.scoreDisplay(any()) } returns DataResult.Success(Unit)
        val vm = open()
        vm.openScore(program)
        vm.setFaces("7")
        vm.setNote("Đủ hàng")
        vm.shoot("/cache/a.jpg")

        vm.saveScore()
        advanceUntilIdle()

        coVerify { repository.scoreDisplay(DisplayScore("v9", "p1", "l1", 7, true, "Đủ hàng", listOf("/cache/a.jpg"))) }
        assertNull(vm.state.value.draft)
        assertEquals(said(R.string.mgv_77, "TB2609"), vm.state.value.message)
        coVerify(exactly = 2) { repository.visit("v9") }
    }

    @Test
    fun `a refused score stays open with the reason`() = runTest(dispatcher) {
        coEvery { repository.scoreDisplay(any()) } returns DataResult.Failure(AppError.Rule("server", "Đã chấm hôm nay"))
        val vm = open()
        vm.openScore(program)
        vm.setFaces("7")
        vm.shoot("/cache/a.jpg")

        vm.saveScore()
        advanceUntilIdle()

        assertNotNull(vm.state.value.draft)
        assertFalse(vm.state.value.saving)
        assertEquals("Đã chấm hôm nay", vm.state.value.message)
    }

    @Test
    fun `checking out goes ahead without a location when none can be had`() = runTest(dispatcher) {
        coEvery { location.currentLocation() } throws SecurityException("no permission")
        coEvery { repository.checkOut("v9", "Xong", null) } returns DataResult.Success(Unit)
        val vm = open()

        vm.checkOut("Xong")
        advanceUntilIdle()

        assertTrue(vm.state.value.closed)
    }

    @Test
    fun `coming back to the screen reloads the visit, but not on the first showing`() = runTest(dispatcher) {
        val vm = open()

        vm.resumed()
        advanceUntilIdle()
        coVerify(exactly = 1) { repository.visit("v9") }

        vm.resumed()
        advanceUntilIdle()
        coVerify(exactly = 2) { repository.visit("v9") }
    }
}
