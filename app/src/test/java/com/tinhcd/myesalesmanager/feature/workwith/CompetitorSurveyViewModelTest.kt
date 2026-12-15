package com.tinhcd.myesalesmanager.feature.workwith

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.testing.invoke
import com.tinhcd.myesalesmanager.R
import com.tinhcd.myesalesmanager.domain.DataResult
import com.tinhcd.myesalesmanager.domain.model.CompetitorSurvey
import com.tinhcd.myesalesmanager.domain.model.SurveyCriterion
import com.tinhcd.myesalesmanager.domain.model.SurveyPairing
import com.tinhcd.myesalesmanager.domain.repository.InStoreRepository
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A competitor survey: each of our products against a rival's, on each
 * criterion; every pairing must answer every required one.
 */
@OptIn(ExperimentalCoroutinesApi::class)
// Robolectric for the Bundle that toRoute() reads the destination's arguments through.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CompetitorSurveyViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = mockk<InStoreRepository>()

    private val price = SurveyCriterion("price", "Giá bán lẻ", hint = null, required = true)
    private val shelf = SurveyCriterion("shelf", "Vị trí kệ", hint = null, required = false)

    private val survey = CompetitorSurvey(
        id = "s1", code = "DT26", name = "Đối thủ nước ngọt", criteria = listOf(price, shelf),
        pairings = listOf(
            SurveyPairing("p1", "Cola", "x1", "Cola X", "Hãng X", answers = mapOf("price" to "9000")),
            SurveyPairing("p2", "Cam", "x2", "Cam X", "Hãng X", answers = emptyMap()),
        ),
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        coEvery { repository.survey("v9", "s1") } returns DataResult.Success(survey)
        coEvery { repository.submitSurvey(any(), any(), any()) } returns DataResult.Success(Unit)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.open() =
        CompetitorSurveyViewModel(
            echoStrings(),
            SavedStateHandle(route = Destination.WorkWithSurvey(visitId = "v9", surveyId = "s1")),
            repository,
        )
            .also { advanceUntilIdle() }

    @Test
    fun `answers given earlier on this call come back under their pairing and criterion`() = runTest(dispatcher) {
        val vm = open()

        assertEquals(mapOf(Triple("p1", "x1", "price") to "9000"), vm.state.value.answers)
    }

    @Test
    fun `every pairing must answer every required criterion, the optional ones may stay blank`() = runTest(dispatcher) {
        val vm = open()

        vm.answer(Triple("p2", "x2", "price"), "  ")
        vm.save()
        advanceUntilIdle()

        assertEquals(said(R.string.mgv_66), vm.state.value.message)
        coVerify(exactly = 0) { repository.submitSurvey(any(), any(), any()) }
    }

    @Test
    fun `a complete survey is sent with every answer`() = runTest(dispatcher) {
        val vm = open()
        vm.answer(Triple("p2", "x2", "price"), "11000")
        vm.answer(Triple("p2", "x2", "shelf"), "Ngang mắt")

        vm.save()
        advanceUntilIdle()

        coVerify {
            repository.submitSurvey(
                "v9", "s1",
                mapOf(
                    Triple("p1", "x1", "price") to "9000",
                    Triple("p2", "x2", "price") to "11000",
                    Triple("p2", "x2", "shelf") to "Ngang mắt",
                ),
            )
        }
        assertTrue(vm.state.value.done)
    }
}
