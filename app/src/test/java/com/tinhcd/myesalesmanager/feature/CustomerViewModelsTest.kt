package com.tinhcd.myesalesmanager.feature

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.testing.invoke
import com.tinhcd.myesalesmanager.R
import com.tinhcd.myesalesmanager.core.location.LocationProvider
import com.tinhcd.myesalesmanager.domain.AppError
import com.tinhcd.myesalesmanager.domain.DataResult
import com.tinhcd.myesalesmanager.domain.model.ApprovalStatus
import com.tinhcd.myesalesmanager.domain.model.CustomerApproval
import com.tinhcd.myesalesmanager.domain.model.CustomerApprovalDetail
import com.tinhcd.myesalesmanager.domain.model.CustomerEdit
import com.tinhcd.myesalesmanager.domain.model.Decision
import com.tinhcd.myesalesmanager.domain.model.GeoPoint
import com.tinhcd.myesalesmanager.domain.model.RouteOption
import com.tinhcd.myesalesmanager.domain.repository.ApprovalRepository
import com.tinhcd.myesalesmanager.domain.repository.PrepareRepository
import com.tinhcd.myesalesmanager.feature.approval.CustomerApprovalDetailViewModel
import com.tinhcd.myesalesmanager.feature.prepare.EditCustomerViewModel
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
 * The two screens over one outlet's record: approving a new outlet a rep
 * opened (and the route it goes on), and correcting an existing outlet.
 */
@OptIn(ExperimentalCoroutinesApi::class)
// Robolectric for the Bundle that toRoute() reads the destination's arguments through.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CustomerViewModelsTest {

    private val dispatcher = StandardTestDispatcher()
    private val approvals = mockk<ApprovalRepository>()
    private val prepare = mockk<PrepareRepository>()
    private val location = mockk<LocationProvider>()

    private val route1 = RouteOption("r1", "T2-01", "Thứ 2", alreadyOn = false)
    private val route2 = RouteOption("r2", "T5-01", "Thứ 5", alreadyOn = false)

    private fun opened(vararg routes: RouteOption) = CustomerApprovalDetail(
        summary = CustomerApproval(
            id = "c9", code = "KH009", name = "Quán Cô Tư", phone = null, address = null, status = ApprovalStatus.PENDING,
            note = null, decisionNote = null, createdAt = "2026-12-07T01:00:00+00:00", photoCount = 2, salesperson = null,
        ),
        contactName = null, lat = null, lng = null, ward = null, district = null, province = null,
        className = null, channelName = null, shopTypeName = null, photos = emptyList(), routes = routes.toList(),
    )

    private val outlet = CustomerEdit(
        id = "c1", code = "KH001", name = "Tạp hóa Hoa", contactName = null, phone = "0901000001", address = "12 Lê Lợi",
        lat = 10.77, lng = 106.70, classId = null, channelId = null, shopTypeId = null,
        classes = emptyList(), channels = emptyList(), shopTypes = emptyList(), history = emptyList(),
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        coEvery { approvals.decideCustomer(any(), any()) } returns DataResult.Success(Unit)
        coEvery { prepare.customer("c1") } returns DataResult.Success(outlet)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.approval(detail: CustomerApprovalDetail): CustomerApprovalDetailViewModel {
        coEvery { approvals.customerDetail("c9") } returns DataResult.Success(detail)
        return CustomerApprovalDetailViewModel(echoStrings(), SavedStateHandle(route = Destination.CustomerApproval("c9")), approvals)
            .also { advanceUntilIdle() }
    }

    private fun TestScope.editor() =
        EditCustomerViewModel(echoStrings(), SavedStateHandle(route = Destination.EditCustomer("c1")), prepare, location)
            .also { advanceUntilIdle() }

    // Approving a new outlet

    @Test
    fun `the rep's only route is picked for the new outlet, one of several is left to the supervisor`() = runTest(dispatcher) {
        assertEquals("r1", approval(opened(route1)).state.value.routeId)
        assertNull(approval(opened(route1, route2)).state.value.routeId)
    }

    @Test
    fun `a route picked survives a reload`() = runTest(dispatcher) {
        val vm = approval(opened(route1, route2))
        vm.selectRoute("r2")

        vm.load()
        advanceUntilIdle()

        assertEquals("r2", vm.state.value.routeId)
    }

    @Test
    fun `an approved outlet goes on the picked route`() = runTest(dispatcher) {
        val vm = approval(opened(route1))
        vm.ask(approve = true)
        assertEquals("Quán Cô Tư (KH009)", vm.state.value.pending!!.title)

        vm.confirm("", null)
        advanceUntilIdle()

        coVerify { approvals.decideCustomer("c9", Decision(approve = true, note = "", routeId = "r1")) }
        assertTrue(vm.state.value.done)
    }

    @Test
    fun `a refused outlet goes on no route, whatever was picked`() = runTest(dispatcher) {
        val vm = approval(opened(route1))
        vm.ask(approve = false)

        vm.confirm("Trùng khách hàng KH001", null)
        advanceUntilIdle()

        coVerify { approvals.decideCustomer("c9", Decision(approve = false, note = "Trùng khách hàng KH001", routeId = null)) }
    }

    @Test
    fun `a decision the server refuses keeps the dialog open with the reason`() = runTest(dispatcher) {
        coEvery { approvals.decideCustomer(any(), any()) } returns DataResult.Failure(AppError.Rule("server", "Đã được duyệt"))
        val vm = approval(opened(route1))
        vm.ask(approve = true)

        vm.confirm("", null)
        advanceUntilIdle()

        assertNotNull(vm.state.value.pending)
        assertFalse(vm.state.value.done)
        assertEquals("Đã được duyệt", vm.state.value.message)
    }

    // Correcting an outlet

    @Test
    fun `the pin moves to where the supervisor stands`() = runTest(dispatcher) {
        coEvery { location.currentLocation() } returns GeoPoint(10.78, 106.71, accuracyM = 8f)
        val vm = editor()

        vm.useCurrentLocation()
        advanceUntilIdle()

        assertEquals(10.78, vm.state.value.draft!!.lat!!, 0.0)
        assertEquals(106.71, vm.state.value.draft!!.lng!!, 0.0)
        assertFalse(vm.state.value.locating)
    }

    @Test
    fun `no location leaves the pin where it was, and says so`() = runTest(dispatcher) {
        coEvery { location.currentLocation() } returns null
        val vm = editor()

        vm.useCurrentLocation()
        advanceUntilIdle()

        assertEquals(outlet, vm.state.value.draft)
        assertEquals(said(R.string.mgv_31), vm.state.value.message)
    }

    @Test
    fun `saving sends the record as loaded and as edited, and says how many fields changed`() = runTest(dispatcher) {
        coEvery { prepare.updateCustomer(any(), any()) } returns DataResult.Success(2)
        val vm = editor()
        vm.edit { it.copy(phone = "0901000009", address = "14 Lê Lợi") }

        vm.save()
        advanceUntilIdle()

        coVerify { prepare.updateCustomer(outlet, outlet.copy(phone = "0901000009", address = "14 Lê Lợi")) }
        assertEquals(said(R.string.mgv_33, 2), vm.state.value.message)
        coVerify(exactly = 2) { prepare.customer("c1") }
    }

    @Test
    fun `saving with nothing changed says so and does not reload`() = runTest(dispatcher) {
        coEvery { prepare.updateCustomer(any(), any()) } returns DataResult.Success(0)
        val vm = editor()

        vm.save()
        advanceUntilIdle()

        assertEquals(said(R.string.mgv_32), vm.state.value.message)
        coVerify(exactly = 1) { prepare.customer("c1") }
    }
}
