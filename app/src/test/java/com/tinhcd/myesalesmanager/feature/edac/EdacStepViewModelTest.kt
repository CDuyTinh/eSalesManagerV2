package com.tinhcd.myesalesmanager.feature.edac

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.testing.invoke
import com.tinhcd.myesalesmanager.R
import com.tinhcd.myesalesmanager.domain.AppError
import com.tinhcd.myesalesmanager.domain.DataResult
import com.tinhcd.myesalesmanager.domain.model.EdacAnswer
import com.tinhcd.myesalesmanager.domain.model.EdacCriterion
import com.tinhcd.myesalesmanager.domain.model.EdacKind
import com.tinhcd.myesalesmanager.domain.model.EdacOutlet
import com.tinhcd.myesalesmanager.domain.model.EdacStep
import com.tinhcd.myesalesmanager.domain.model.EdacStepForm
import com.tinhcd.myesalesmanager.domain.model.EdacTraining
import com.tinhcd.myesalesmanager.domain.repository.EdacRepository
import com.tinhcd.myesalesmanager.feature.echoStrings
import com.tinhcd.myesalesmanager.feature.said
import com.tinhcd.myesalesmanager.navigation.Destination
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * One step of a coaching day (EDAC): the outlet list of a per-outlet step,
 * or the form of criteria, which must have every required one answered.
 */
@OptIn(ExperimentalCoroutinesApi::class)
// Robolectric for the Bundle that toRoute() reads the destination's arguments through.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class EdacStepViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = mockk<EdacRepository>()

    private fun criterion(id: String, kind: EdacKind, required: Boolean = true, answer: EdacAnswer? = null) =
        EdacCriterion(id, "Tiêu chí $id", kind, kpi = null, required = required, options = emptyList(), answer = answer)

    private val criteria = listOf(
        criterion("scale", EdacKind.SCALE, answer = EdacAnswer(value = 4)),
        criterion("yesno", EdacKind.YES_NO),
        criterion("text", EdacKind.TEXT),
        criterion("extra", EdacKind.TEXT, required = false),
    )

    private fun form(step: EdacStep, note: String? = null) =
        EdacStepForm(step, customer = null, customerAddress = null, note = note, criteria = criteria, observed = emptyList())

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        coEvery { repository.form(any(), any(), any()) } answers { DataResult.Success(form(secondArg(), note = "Ghi chú cũ")) }
        coEvery { repository.save(any(), any(), any(), any(), any(), any()) } returns DataResult.Success(1)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.open(step: EdacStep, customer: String? = "c1"): EdacStepViewModel {
        val route = Destination.EdacTrainingStep(trainingId = "t1", step = step.index, customerId = customer)
        return EdacStepViewModel(echoStrings(), SavedStateHandle(route = route), repository).also {
            it.refresh()
            advanceUntilIdle()
        }
    }

    /** Answers every required criterion the form left open. */
    private fun EdacStepViewModel.answerTheRest() {
        answer("yesno") { it.copy(yes = true) }
        answer("text") { it.copy(text = "Chào hỏi tốt") }
    }

    @Test
    fun `a per-outlet step opened without an outlet lists the outlets instead of a form`() = runTest(dispatcher) {
        val outlets = listOf(EdacOutlet("c1", "KH001", "Tạp hóa Hoa", null, due = true, doneSteps = setOf(1)))
        coEvery { repository.outlets("t1", EdacStep.OBSERVE) } returns DataResult.Success(outlets)

        val vm = open(EdacStep.OBSERVE, customer = null)

        assertTrue(vm.isOutletList)
        assertEquals(outlets, vm.state.value.outlets)
        coVerify(exactly = 0) { repository.form(any(), any(), any()) }
    }

    @Test
    fun `the form comes back with what was already answered, and only once`() = runTest(dispatcher) {
        val vm = open(EdacStep.OBSERVE)
        vm.answer("yesno") { it.copy(yes = false) }

        vm.refresh() // back from the keyboard or a photo
        advanceUntilIdle()

        assertEquals(mapOf("scale" to EdacAnswer(value = 4), "yesno" to EdacAnswer(yes = false)), vm.state.value.answers)
        assertEquals("Ghi chú cũ", vm.state.value.note)
        coVerify(exactly = 1) { repository.form("t1", EdacStep.OBSERVE, "c1") }
    }

    @Test
    fun `the steps judged against the rep's figures load the day's training too`() = runTest(dispatcher) {
        val training = mockk<EdacTraining>()
        coEvery { repository.training("t1") } returns DataResult.Success(training)

        val prepare = open(EdacStep.PREPARE, customer = null)
        val explain = open(EdacStep.EXPLAIN, customer = null)

        assertEquals(training, prepare.state.value.training)
        assertNull(explain.state.value.training)
        coVerify(exactly = 1) { repository.training("t1") }
    }

    @Test
    fun `a required criterion left open is named and nothing is saved`() = runTest(dispatcher) {
        val vm = open(EdacStep.OBSERVE)
        vm.answer("yesno") { it.copy(yes = true) }
        vm.answer("text") { it.copy(text = "   ") }

        vm.save(finish = false)
        advanceUntilIdle()

        assertEquals("a blank text is no answer", said(R.string.mgv_8, "Tiêu chí text"), vm.state.value.message)
        coVerify(exactly = 0) { repository.save(any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `an optional criterion may stay open, and the answers are saved for the outlet`() = runTest(dispatcher) {
        val vm = open(EdacStep.EVALUATE)
        vm.answerTheRest()

        vm.save(finish = false)
        advanceUntilIdle()

        coVerify {
            repository.save(
                "t1", EdacStep.EVALUATE, "c1",
                mapOf("scale" to EdacAnswer(value = 4), "yesno" to EdacAnswer(yes = true), "text" to EdacAnswer(text = "Chào hỏi tốt")),
                null, false,
            )
        }
        assertTrue(vm.state.value.done)
    }

    @Test
    fun `only the demonstration keeps its note`() = runTest(dispatcher) {
        val demonstrate = open(EdacStep.DEMONSTRATE)
        demonstrate.answerTheRest()
        demonstrate.setNote("Bán mẫu nước cam")
        demonstrate.save(finish = false)
        val apply = open(EdacStep.APPLY)
        apply.answerTheRest()
        apply.setNote("Không gửi")
        apply.save(finish = false)
        advanceUntilIdle()

        coVerify { repository.save("t1", EdacStep.DEMONSTRATE, "c1", any(), "Bán mẫu nước cam", false) }
        coVerify { repository.save("t1", EdacStep.APPLY, "c1", any(), null, false) }
    }

    @Test
    fun `a per-outlet step is closed from its list with no answers`() = runTest(dispatcher) {
        coEvery { repository.outlets(any(), any()) } returns DataResult.Success(emptyList())
        val vm = open(EdacStep.APPLY, customer = null)

        vm.finishStep()
        advanceUntilIdle()

        coVerify { repository.save("t1", EdacStep.APPLY, null, emptyMap(), null, true) }
        assertTrue(vm.state.value.done)
    }

    @Test
    fun `a refused save stays on the form with the reason`() = runTest(dispatcher) {
        coEvery {
            repository.save(any(), any(), any(), any(), any(), any())
        } returns DataResult.Failure(AppError.Rule("server", "Chưa xong bước Quan sát"))
        val vm = open(EdacStep.EXPLAIN, customer = null)
        vm.answerTheRest()

        vm.save(finish = true)
        advanceUntilIdle()

        assertFalse(vm.state.value.done)
        assertFalse(vm.state.value.saving)
        assertNotNull(vm.state.value.form)
        assertEquals("Chưa xong bước Quan sát", vm.state.value.message)
    }
}
