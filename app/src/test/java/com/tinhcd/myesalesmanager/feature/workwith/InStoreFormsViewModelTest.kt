package com.tinhcd.myesalesmanager.feature.workwith

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.navigation.testing.invoke
import com.tinhcd.myesalesmanager.R
import com.tinhcd.myesalesmanager.core.photo.PhotoStore
import com.tinhcd.myesalesmanager.core.photo.PhotoTarget
import com.tinhcd.myesalesmanager.domain.AppError
import com.tinhcd.myesalesmanager.domain.DataResult
import com.tinhcd.myesalesmanager.domain.model.FeedbackForm
import com.tinhcd.myesalesmanager.domain.model.FiledFeedback
import com.tinhcd.myesalesmanager.domain.model.PosmCheck
import com.tinhcd.myesalesmanager.domain.model.PosmCondition
import com.tinhcd.myesalesmanager.domain.model.PosmPlaced
import com.tinhcd.myesalesmanager.domain.repository.InStoreRepository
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Two forms of the supervisor's in-store call that check before they send:
 * the POSM check (a count and a photo per item) and the customer's feedback
 * (the rules submit_feedback applies, said before the round trip).
 */
@OptIn(ExperimentalCoroutinesApi::class)
// Robolectric for the Bundle that toRoute() reads the destination's arguments through.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class InStoreFormsViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = mockk<InStoreRepository>()
    private val photos = mockk<PhotoStore>().also { every { it.delete(any()) } just runs }

    private val poster = PosmPlaced(
        programId = "p1", programCode = "POSM26", itemId = "i1", itemCode = "KS01", itemName = "Kệ sắt", unitName = "Cái",
        placedQty = 2, countedQty = null, condition = null, remark = null, photoCount = 0,
    )

    private val rules = FeedbackForm(
        topics = listOf("t1" to "Giá", "t2" to "Giao hàng"),
        noteMinLength = 10, photoMin = 1, photoMax = 2, filed = null,
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        coEvery { repository.posm("v9") } returns DataResult.Success(listOf(poster))
        coEvery { repository.feedbackForm("v9") } returns DataResult.Success(rules)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.posm() =
        PosmCheckViewModel(echoStrings(), SavedStateHandle(route = Destination.WorkWithPosm("v9")), repository, photos)
            .also { advanceUntilIdle() }

    private fun TestScope.feedback() =
        CustomerFeedbackViewModel(
            echoStrings(),
            SavedStateHandle(route = Destination.WorkWithFeedback("v9")),
            repository,
            photos,
        ).also { advanceUntilIdle() }

    private fun shot(path: String) = every { photos.newTarget() } returns PhotoTarget(path, mockk())

    // POSM

    @Test
    fun `a POSM item opens with the quantity placed as the count`() = runTest(dispatcher) {
        val vm = posm()

        vm.open(poster)

        assertEquals("2", vm.state.value.draft!!.counted)
        assertEquals(PosmCondition.USABLE, vm.state.value.draft!!.condition)
    }

    @Test
    fun `a POSM check needs a count that is a number, then a photo`() = runTest(dispatcher) {
        val vm = posm()
        vm.open(poster)

        vm.edit { it.copy(counted = "") }
        vm.save()
        assertEquals(said(R.string.mgv_67), vm.state.value.message)

        vm.edit { it.copy(counted = "-1") }
        vm.save()
        assertEquals(said(R.string.mgv_67), vm.state.value.message)

        vm.edit { it.copy(counted = "1") }
        vm.save()
        assertEquals(said(R.string.mgv_68), vm.state.value.message)

        coVerify(exactly = 0) { repository.checkPosm(any()) }
    }

    @Test
    fun `a complete POSM check is sent with its condition and photos, and the list reloads`() = runTest(dispatcher) {
        coEvery { repository.checkPosm(any()) } returns DataResult.Success(Unit)
        val vm = posm()
        vm.open(poster)
        vm.edit { it.copy(counted = "1", condition = PosmCondition.REPAIRABLE, remark = "Gãy chân") }
        shot("/cache/k.jpg")
        vm.newShot()
        vm.onShot(saved = true)

        vm.save()
        advanceUntilIdle()

        coVerify {
            repository.checkPosm(PosmCheck("v9", poster, 1, PosmCondition.REPAIRABLE, "Gãy chân", listOf("/cache/k.jpg")))
        }
        assertNull(vm.state.value.draft)
        assertEquals(said(R.string.mgv_69), vm.state.value.message)
        coVerify(exactly = 2) { repository.posm("v9") }
    }

    @Test
    fun `closing a POSM check deletes the photos taken for it`() = runTest(dispatcher) {
        val vm = posm()
        vm.open(poster)
        shot("/cache/k.jpg")
        vm.newShot()
        vm.onShot(saved = true)

        vm.close()

        verify { photos.delete("/cache/k.jpg") }
        assertNull(vm.state.value.draft)
    }

    // Feedback

    @Test
    fun `feedback already filed on this call is shown to be replaced`() = runTest(dispatcher) {
        coEvery { repository.feedbackForm("v9") } returns
            DataResult.Success(rules.copy(filed = FiledFeedback("t2", "Giao trễ hai ngày", photos = 1)))

        val vm = feedback()

        assertEquals("t2", vm.state.value.topicId)
        assertEquals("Giao trễ hai ngày", vm.state.value.note)
    }

    @Test
    fun `a topic tapped again is unpicked`() = runTest(dispatcher) {
        val vm = feedback()

        vm.topic("t1")
        assertEquals("t1", vm.state.value.topicId)
        vm.topic("t1")
        assertNull(vm.state.value.topicId)
    }

    @Test
    fun `feedback is held to the note length and the photo count before it is sent`() = runTest(dispatcher) {
        val vm = feedback()

        vm.note("   ngắn      ")
        vm.save()
        assertEquals("spaces do not count", said(R.string.mgv_60, 10), vm.state.value.message)

        vm.note("Khách phàn nàn giá")
        vm.save()
        assertEquals(said(R.string.mgv_61, 1), vm.state.value.message)

        listOf("/cache/1.jpg", "/cache/2.jpg", "/cache/3.jpg").forEach {
            shot(it)
            vm.newShot()
            vm.onShot(saved = true)
        }
        vm.save()
        assertEquals(said(R.string.mgv_62, 2), vm.state.value.message)

        coVerify(exactly = 0) { repository.submitFeedback(any(), any(), any(), any()) }
    }

    @Test
    fun `feedback within the rules is sent and the screen closes`() = runTest(dispatcher) {
        coEvery { repository.submitFeedback(any(), any(), any(), any()) } returns DataResult.Success(Unit)
        val vm = feedback()
        vm.topic("t1")
        vm.note("Khách phàn nàn giá")
        shot("/cache/1.jpg")
        vm.newShot()
        vm.onShot(saved = true)

        vm.save()
        advanceUntilIdle()

        coVerify { repository.submitFeedback("v9", "t1", "Khách phàn nàn giá", listOf("/cache/1.jpg")) }
        assertTrue(vm.state.value.done)
    }

    @Test
    fun `feedback refused keeps the screen open with the reason`() = runTest(dispatcher) {
        coEvery {
            repository.submitFeedback(any(), any(), any(), any())
        } returns DataResult.Failure(AppError.Rule("server", "Lượt ghé đã đóng"))
        val vm = feedback()
        vm.note("Khách phàn nàn giá")
        shot("/cache/1.jpg")
        vm.newShot()
        vm.onShot(saved = true)

        vm.save()
        advanceUntilIdle()

        assertFalse(vm.state.value.done)
        assertEquals("Lượt ghé đã đóng", vm.state.value.message)
    }

    @Test
    fun `photos of feedback abandoned are deleted, of feedback sent kept`() = runTest(dispatcher) {
        coEvery { repository.submitFeedback(any(), any(), any(), any()) } returns DataResult.Success(Unit)
        val abandoned = feedback()
        shot("/cache/left.jpg")
        abandoned.newShot()
        abandoned.onShot(saved = true)
        val sent = feedback()
        sent.note("Khách phàn nàn giá")
        shot("/cache/sent.jpg")
        sent.newShot()
        sent.onShot(saved = true)
        sent.save()
        advanceUntilIdle()

        clear(abandoned)
        clear(sent)

        verify { photos.delete("/cache/left.jpg") }
        verify(exactly = 0) { photos.delete("/cache/sent.jpg") }
    }

    /** Clears [vm] the way leaving its screen does. */
    private fun clear(vm: ViewModel) {
        val store = ViewModelStore()
        ViewModelProvider(
            store,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = vm as T
            },
        )[vm::class.java]
        store.clear()
    }
}
