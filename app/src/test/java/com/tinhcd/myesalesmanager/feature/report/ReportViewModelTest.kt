package com.tinhcd.myesalesmanager.feature.report

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.testing.invoke
import com.tinhcd.myesalesmanager.R
import com.tinhcd.myesalesmanager.core.ui.AppStrings
import com.tinhcd.myesalesmanager.core.ui.todayVn
import com.tinhcd.myesalesmanager.domain.AppError
import com.tinhcd.myesalesmanager.domain.DataResult
import com.tinhcd.myesalesmanager.domain.model.ActivitiesReport
import com.tinhcd.myesalesmanager.domain.model.ActivitySummary
import com.tinhcd.myesalesmanager.domain.model.BranchPlace
import com.tinhcd.myesalesmanager.domain.model.OrderRow
import com.tinhcd.myesalesmanager.domain.model.OrdersReport
import com.tinhcd.myesalesmanager.domain.model.PlacePick
import com.tinhcd.myesalesmanager.domain.model.Position
import com.tinhcd.myesalesmanager.domain.model.ReportData
import com.tinhcd.myesalesmanager.domain.model.ReportKind
import com.tinhcd.myesalesmanager.domain.model.ReportPeriod
import com.tinhcd.myesalesmanager.domain.model.StaffDayPhotos
import com.tinhcd.myesalesmanager.domain.model.TeamMember
import com.tinhcd.myesalesmanager.domain.repository.AuthRepository
import com.tinhcd.myesalesmanager.domain.repository.ReportRepository
import com.tinhcd.myesalesmanager.navigation.Destination
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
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
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The reports screen: which period and people a report is asked for, how the
 * filters let go of one another, and getting every page of orders out.
 */
@OptIn(ExperimentalCoroutinesApi::class)
// Robolectric for the Bundle that toRoute() reads the destination's arguments through.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ReportViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = mockk<ReportRepository>()
    private val strings = mockk<AppStrings>().also {
        every { it(R.string.error_network, *anyVararg()) } returns "Không có kết nối mạng"
    }

    private val south = BranchPlace("b1", "NPP Miền Đông", "a1", "Đông Nam Bộ", "r1", "Miền Nam")
    private val dongNai = BranchPlace("b2", "NPP Đồng Nai", "a1", "Đông Nam Bộ", "r1", "Miền Nam")
    private val north = BranchPlace("b3", "NPP Hà Nội", "a2", "Hà Nội", "r2", "Miền Bắc")
    private val team = listOf(
        TeamMember("s1", "nvbh01", "Trần Văn Nam", Position.SR, null, "b1", supervisorId = "sv1", branch = south),
        TeamMember("s2", "nvbh02", "Lê Thị Hoa", Position.SR, null, "b2", supervisorId = "sv1", branch = dongNai),
        TeamMember("s3", "nvbh03", "Phạm Văn Bắc", Position.SR, null, "b3", supervisorId = "sv2", branch = north),
    )
    private val auth = mockk<AuthRepository>().also {
        every { it.team } returns flowOf(team)
        every { it.supervisors } returns flowOf(emptyList())
    }

    private val activities = ActivitiesReport(ActivitySummary(12, 8, 1, 6, 2, 1, 4_250_000), emptyList(), emptyList())

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        coEvery { repository.load(any(), any(), any(), any(), any()) } returns DataResult.Success(activities)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.open(kind: ReportKind): ReportViewModel =
        ReportViewModel(strings, SavedStateHandle(route = Destination.Report(kind)), repository, auth)
            .also { advanceUntilIdle() }

    @Test
    fun `a day report is asked for the day on screen, the whole team, no place`() = runTest(dispatcher) {
        val vm = open(ReportKind.ACTIVITIES)

        val today = todayVn().toString()
        coVerify { repository.load(ReportKind.ACTIVITIES, ReportPeriod(today, today), null, null, null) }
        assertEquals(activities, vm.state.value.data)
        assertFalse(vm.state.value.loading)
    }

    @Test
    fun `a month report covers the whole month of the day picked`() = runTest(dispatcher) {
        val vm = open(ReportKind.SALES)
        val lastMonth = todayVn().minusMonths(1).withDayOfMonth(15)

        vm.applyPeriod(anchor = lastMonth, from = lastMonth, to = lastMonth)
        advanceUntilIdle()

        val first = lastMonth.withDayOfMonth(1)
        val last = first.plusMonths(1).minusDays(1)
        coVerify { repository.load(ReportKind.SALES, ReportPeriod(first.toString(), last.toString()), null, null, null) }
    }

    @Test
    fun `a day in the future or a window ending before it starts is not taken`() = runTest(dispatcher) {
        val vm = open(ReportKind.ORDERS)
        val today = todayVn()
        val before = vm.state.value

        vm.applyPeriod(anchor = today.plusDays(1), from = today, to = today)
        vm.applyPeriod(anchor = today, from = today, to = today.minusDays(3))
        advanceUntilIdle()

        assertEquals(before.rangeFrom, vm.state.value.rangeFrom)
        assertEquals(before.rangeTo, vm.state.value.rangeTo)
        coVerify(exactly = 1) { repository.load(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `a region lets go of the supervisor and rep, and narrows to its distributors`() = runTest(dispatcher) {
        val vm = open(ReportKind.ACTIVITIES)
        vm.selectSupervisor("sv2")
        vm.selectSalesperson("s3")
        advanceUntilIdle()

        vm.selectPlace(PlacePick.Region("r1"))
        advanceUntilIdle()

        assertNull(vm.state.value.supervisorId)
        assertNull(vm.state.value.salespersonId)
        coVerify { repository.load(ReportKind.ACTIVITIES, any(), null, null, listOf("b1", "b2")) }
    }

    @Test
    fun `a supervisor lets go of the rep picked under the last one`() = runTest(dispatcher) {
        val vm = open(ReportKind.ACTIVITIES)
        vm.selectSalesperson("s1")
        advanceUntilIdle()

        vm.selectSupervisor("sv2")
        advanceUntilIdle()

        assertNull(vm.state.value.salespersonId)
        coVerify { repository.load(ReportKind.ACTIVITIES, any(), null, "sv2", null) }
    }

    @Test
    fun `a failed report shows what went wrong instead of the figures`() = runTest(dispatcher) {
        coEvery { repository.load(any(), any(), any(), any(), any()) } returns DataResult.Failure(AppError.Network())

        val vm = open(ReportKind.ACTIVITIES)

        assertEquals("Không có kết nối mạng", vm.state.value.error)
        assertNull(vm.state.value.data)
        assertFalse(vm.state.value.loading)
    }

    private fun order(no: String) = OrderRow(no, "2026-12-05", null, "KH012", "Tạp hoá Bà Bảy", "new", 3, 850_000)

    @Test
    fun `an export of orders fetches every page not yet scrolled to`() = runTest(dispatcher) {
        coEvery { repository.load(ReportKind.ORDERS, any(), any(), any(), any()) } returns
            DataResult.Success(OrdersReport(total = 3, totalAmount = 2_550_000, counts = emptyMap(), items = listOf(order("DH-1"))))
        coEvery { repository.moreOrders(any(), any(), any(), any(), offset = 1, limit = any()) } returns
            DataResult.Success(OrdersReport(3, 2_550_000, emptyMap(), listOf(order("DH-2"), order("DH-3"))))
        val vm = open(ReportKind.ORDERS)

        var exported: ReportData? = null
        vm.forExport { exported = it }
        advanceUntilIdle()

        assertEquals(listOf("DH-1", "DH-2", "DH-3"), (exported as OrdersReport).items.map { it.orderNo })
        assertFalse(vm.state.value.loadingMore)
    }

    @Test
    fun `an export is given nothing when a page cannot be fetched, rather than part of the orders`() = runTest(dispatcher) {
        coEvery { repository.load(ReportKind.ORDERS, any(), any(), any(), any()) } returns
            DataResult.Success(OrdersReport(total = 3, totalAmount = 0, counts = emptyMap(), items = listOf(order("DH-1"))))
        coEvery {
            repository.moreOrders(any(), any(), any(), any(), any(), any())
        } returns DataResult.Failure(AppError.Network())
        val vm = open(ReportKind.ORDERS)

        var called = false
        var exported: ReportData? = OrdersReport(0, 0, emptyMap(), emptyList())
        vm.forExport {
            called = true
            exported = it
        }
        advanceUntilIdle()

        assertEquals(true, called)
        assertNull(exported)
        assertFalse(vm.state.value.loadingMore)
    }

    @Test
    fun `a rep's photos are fetched for the day on screen, and a failure stays in the sheet`() = runTest(dispatcher) {
        coEvery { repository.photos("s1", any()) } returns DataResult.Failure(AppError.Network())
        val vm = open(ReportKind.ACTIVITIES)

        vm.openPhotos("s1", "Trần Văn Nam", customerCode = "KH012")
        advanceUntilIdle()

        coVerify { repository.photos("s1", todayVn().toString()) }
        val sheet = vm.state.value.photos!!
        assertEquals("KH012", sheet.customerCode)
        assertEquals("Không có kết nối mạng", sheet.error)

        vm.closePhotos()
        assertNull(vm.state.value.photos)
    }

    @Test
    fun `photos that arrive fill the sheet`() = runTest(dispatcher) {
        val day = StaffDayPhotos(punches = emptyList(), visits = emptyList())
        coEvery { repository.photos(any(), any()) } returns DataResult.Success(day)
        val vm = open(ReportKind.ACTIVITIES)

        vm.openPhotos("s1", "Trần Văn Nam")
        advanceUntilIdle()

        assertEquals(day, vm.state.value.photos?.data)
        assertFalse(vm.state.value.photos!!.loading)
    }
}
