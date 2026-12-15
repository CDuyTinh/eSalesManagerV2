package com.tinhcd.myesalesmanager.feature.workwith

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.testing.invoke
import com.tinhcd.myesalesmanager.R
import com.tinhcd.myesalesmanager.domain.AppError
import com.tinhcd.myesalesmanager.domain.DataResult
import com.tinhcd.myesalesmanager.domain.model.ProductUnit
import com.tinhcd.myesalesmanager.domain.model.PromotionPreview
import com.tinhcd.myesalesmanager.domain.model.QtyLine
import com.tinhcd.myesalesmanager.domain.model.VisitProduct
import com.tinhcd.myesalesmanager.domain.model.VisitProducts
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Kiểm tồn and Đặt hàng hộ: one screen, a quantity per product and unit. A
 * count shows back what was already counted; an order is priced as the
 * server will price it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
// Robolectric for the Bundle that toRoute() reads the destination's arguments through.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ProductQtyViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = mockk<InStoreRepository>()

    private val products = VisitProducts(
        customerId = "c1",
        previousCountDate = null,
        products = listOf(
            VisitProduct(
                "p1", "COLA", "Nước ngọt Cola", "CHAI", null, null,
                listOf(ProductUnit("THUNG", "Thùng", 24, 180_000, countedQty = 2), ProductUnit("CHAI", "Chai", 1, 8_000, null)),
            ),
            VisitProduct("p2", "CAM", "Nước ngọt Cam", "CHAI", null, null, listOf(ProductUnit("CHAI", "Chai", 1, null, null))),
        ),
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        coEvery { repository.products("v9") } returns DataResult.Success(products)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.open(mode: QtyMode) =
        ProductQtyViewModel(echoStrings(), SavedStateHandle(route = Destination.WorkWithQty("v9", mode)), repository)
            .also { advanceUntilIdle() }

    @Test
    fun `a count shows back what was already counted on this call, an order starts empty`() = runTest(dispatcher) {
        assertEquals(mapOf("p1|THUNG" to "2"), open(QtyMode.COUNT).state.value.qty)
        assertTrue(open(QtyMode.ORDER).state.value.qty.isEmpty())
    }

    @Test
    fun `a quantity keeps digits only, at most six, and drops a stale preview`() = runTest(dispatcher) {
        val vm = open(QtyMode.ORDER)
        coEvery { repository.preview(any(), any()) } returns DataResult.Success(PromotionPreview(60_000, emptyList()))
        vm.setQty("p1", "THUNG", "5")
        vm.preview()
        advanceUntilIdle()

        vm.setQty("p1", "THUNG", "12 thùng 3456789")

        assertEquals("123456", vm.state.value.qty["p1|THUNG"])
        assertNull(vm.state.value.preview)
    }

    @Test
    fun `the gross is each line's unit price times its quantity, a unit not sold here counting nothing`() = runTest(dispatcher) {
        val vm = open(QtyMode.ORDER)

        vm.setQty("p1", "THUNG", "2")
        vm.setQty("p1", "CHAI", "3")
        vm.setQty("p2", "CHAI", "10")

        assertEquals(2 * 180_000L + 3 * 8_000L, vm.gross())
    }

    @Test
    fun `nothing to preview with no quantities, and empty or zero lines are not sent`() = runTest(dispatcher) {
        coEvery { repository.preview(any(), any()) } returns DataResult.Success(PromotionPreview(0, emptyList()))
        val vm = open(QtyMode.ORDER)

        vm.preview()
        advanceUntilIdle()
        coVerify(exactly = 0) { repository.preview(any(), any()) }

        vm.setQty("p1", "THUNG", "2")
        vm.setQty("p1", "CHAI", "0")
        vm.setQty("p2", "CHAI", "")
        vm.preview()
        advanceUntilIdle()

        coVerify { repository.preview("v9", listOf(QtyLine("p1", "THUNG", 2))) }
    }

    @Test
    fun `an empty basket is not sent, and says so`() = runTest(dispatcher) {
        val vm = open(QtyMode.ORDER)

        vm.submit()
        advanceUntilIdle()

        assertEquals(said(R.string.mgv_73), vm.state.value.message)
        coVerify(exactly = 0) { repository.order(any(), any(), any(), any()) }
    }

    @Test
    fun `an order goes with its gross and note`() = runTest(dispatcher) {
        coEvery { repository.order(any(), any(), any(), any()) } returns DataResult.Success("o1")
        val vm = open(QtyMode.ORDER)
        vm.setQty("p1", "THUNG", "2")
        vm.setNote("Giao sáng mai")

        vm.submit()
        advanceUntilIdle()

        coVerify { repository.order("v9", listOf(QtyLine("p1", "THUNG", 2)), 360_000, "Giao sáng mai") }
        assertTrue(vm.state.value.done)
    }

    @Test
    fun `a count goes as a stock count, the earlier counts included`() = runTest(dispatcher) {
        coEvery { repository.countStock(any(), any()) } returns DataResult.Success(Unit)
        val vm = open(QtyMode.COUNT)
        vm.setQty("p2", "CHAI", "30")

        vm.submit()
        advanceUntilIdle()

        coVerify {
            repository.countStock("v9", match { it.toSet() == setOf(QtyLine("p1", "THUNG", 2), QtyLine("p2", "CHAI", 30)) })
        }
        coVerify(exactly = 0) { repository.order(any(), any(), any(), any()) }
        assertTrue(vm.state.value.done)
    }

    @Test
    fun `a refused order stays on screen with the reason`() = runTest(dispatcher) {
        coEvery {
            repository.order(any(), any(), any(), any())
        } returns DataResult.Failure(AppError.Rule("server", "Vượt hạn mức công nợ"))
        val vm = open(QtyMode.ORDER)
        vm.setQty("p1", "THUNG", "2")

        vm.submit()
        advanceUntilIdle()

        assertFalse(vm.state.value.done)
        assertFalse(vm.state.value.saving)
        assertEquals("Vượt hạn mức công nợ", vm.state.value.message)
    }
}
