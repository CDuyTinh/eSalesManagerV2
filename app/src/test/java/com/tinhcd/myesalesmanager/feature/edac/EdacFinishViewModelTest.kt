package com.tinhcd.myesalesmanager.feature.edac

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.testing.invoke
import com.tinhcd.myesalesmanager.R
import com.tinhcd.myesalesmanager.core.photo.PhotoStore
import com.tinhcd.myesalesmanager.core.photo.PhotoTarget
import com.tinhcd.myesalesmanager.domain.AppError
import com.tinhcd.myesalesmanager.domain.DataResult
import com.tinhcd.myesalesmanager.domain.repository.EdacRepository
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
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Hoàn tất: closing a coaching day needs what came of it and a photo of each person. */
@OptIn(ExperimentalCoroutinesApi::class)
// Robolectric for the Bundle that toRoute() reads the destination's arguments through.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class EdacFinishViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = mockk<EdacRepository>()
    private val photos = mockk<PhotoStore>().also { every { it.delete(any()) } just runs }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun open() = EdacFinishViewModel(echoStrings(), SavedStateHandle(route = Destination.EdacFinish("t1")), repository, photos)

    private fun EdacFinishViewModel.shoot(path: String, supervisor: Boolean, saved: Boolean = true) {
        every { photos.newTarget() } returns PhotoTarget(path, mockk())
        newShot(supervisor)
        onShot(saved)
    }

    @Test
    fun `closing the day needs what came of it, then both photos`() = runTest(dispatcher) {
        val vm = open()

        vm.finish()
        assertEquals(said(R.string.mgv_6), vm.state.value.message)

        vm.setResult("Nhân viên nắm được 8 bước")
        vm.shoot("/cache/me.jpg", supervisor = true)
        vm.finish()
        assertEquals(said(R.string.mgv_7), vm.state.value.message)

        advanceUntilIdle()
        coVerify(exactly = 0) { repository.finish(any(), any(), any(), any()) }
    }

    @Test
    fun `a new photo of the same person replaces the earlier one, which is deleted`() = runTest(dispatcher) {
        val vm = open()

        vm.shoot("/cache/me1.jpg", supervisor = true)
        vm.shoot("/cache/rep.jpg", supervisor = false)
        vm.shoot("/cache/me2.jpg", supervisor = true)

        assertEquals("/cache/me2.jpg", vm.state.value.supervisorPhoto)
        assertEquals("/cache/rep.jpg", vm.state.value.salespersonPhoto)
        verify { photos.delete("/cache/me1.jpg") }
        verify(exactly = 0) { photos.delete("/cache/rep.jpg") }
    }

    @Test
    fun `a shot abandoned is deleted and keeps the earlier photo`() = runTest(dispatcher) {
        val vm = open()
        vm.shoot("/cache/me1.jpg", supervisor = true)

        vm.shoot("/cache/me2.jpg", supervisor = true, saved = false)

        assertEquals("/cache/me1.jpg", vm.state.value.supervisorPhoto)
        verify { photos.delete("/cache/me2.jpg") }
    }

    @Test
    fun `the day closes with both photos`() = runTest(dispatcher) {
        coEvery { repository.finish(any(), any(), any(), any()) } returns DataResult.Success(Unit)
        val vm = open()
        vm.setResult("Nhân viên nắm được 8 bước")
        vm.shoot("/cache/me.jpg", supervisor = true)
        vm.shoot("/cache/rep.jpg", supervisor = false)

        vm.finish()
        advanceUntilIdle()

        coVerify { repository.finish("t1", "Nhân viên nắm được 8 bước", "/cache/me.jpg", "/cache/rep.jpg") }
        assertTrue(vm.state.value.done)
    }

    @Test
    fun `a day the server will not close stays open with the reason`() = runTest(dispatcher) {
        coEvery {
            repository.finish(any(), any(), any(), any())
        } returns DataResult.Failure(AppError.Rule("server", "Chưa đánh giá cuối ngày"))
        val vm = open()
        vm.setResult("Xong")
        vm.shoot("/cache/me.jpg", supervisor = true)
        vm.shoot("/cache/rep.jpg", supervisor = false)

        vm.finish()
        advanceUntilIdle()

        assertFalse(vm.state.value.done)
        assertFalse(vm.state.value.saving)
        assertEquals("Chưa đánh giá cuối ngày", vm.state.value.message)
    }
}
