package com.tinhcd.myesalesmanager.data.repository

import com.tinhcd.myesalesmanager.data.FunctionServer
import com.tinhcd.myesalesmanager.data.remote.service.ReportService
import com.tinhcd.myesalesmanager.domain.AppError
import com.tinhcd.myesalesmanager.domain.DataResult
import com.tinhcd.myesalesmanager.domain.model.ActivitiesReport
import com.tinhcd.myesalesmanager.domain.model.LastActivity
import com.tinhcd.myesalesmanager.domain.model.OrdersReport
import com.tinhcd.myesalesmanager.domain.model.ReportKind
import com.tinhcd.myesalesmanager.domain.model.ReportPeriod
import com.tinhcd.myesalesmanager.domain.model.SalesReport
import com.tinhcd.myesalesmanager.domain.model.StaffBrief
import com.tinhcd.myesalesmanager.domain.model.TrackingReport
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * The reports, through mgr-reports. Replies carry the keys of the report_*_of
 * database functions the SFA app's own reports use (report_tracking_of:
 * clock_in, in_visit, last, battery_pct...).
 */
class ReportRepositoryTest {

    @get:Rule
    val functions = FunctionServer()

    private val repository by lazy { ReportRepositoryImpl(functions.service(ReportService::class.java)) }

    private val day = ReportPeriod("2026-12-05", "2026-12-05")
    private val month = ReportPeriod("2026-12-01", "2026-12-31")
    private val rep = """{"id":"s1","code":"nvbh01","name":"Trần Văn Nam"}"""

    private fun <T> DataResult<*>.value(): T {
        @Suppress("UNCHECKED_CAST")
        return (this as DataResult.Success<*>).data as T
    }

    @Test
    fun `the day's activities are asked for one rep, and read row by row`() = runTest {
        functions.reply(
            """
            {"summary":{"planned":12,"visited":8,"unplanned":1,"strike":6,"non_strike":2,"closed":1,"order_amount":4250000},
             "members":[{"code":"nvbh01","name":"Trần Văn Nam","planned":12,"visited":8,"strike":6,
                         "order_amount":4250000,"first_check_in":"07:58","last_check_out":null}],
             "rows":[{"salesperson":$rep,"customer_code":"KH012","customer_name":"Tạp hoá Bà Bảy","planned":true,
                      "status":"completed","check_in_at":"2026-12-05T03:06:00Z","check_out_at":"2026-12-05T03:34:00Z",
                      "minutes":28,"order_amount":850000}]}
            """,
        )

        val report = repository.load(ReportKind.ACTIVITIES, day, "s1", null, null).value<ActivitiesReport>()

        val url = functions.request().url
        assertEquals("activities", url.queryParameter("report"))
        assertEquals("2026-12-05", url.queryParameter("date"))
        assertEquals("s1", url.queryParameter("salespersonId"))
        assertNull("no supervisor picked, none sent", url.queryParameter("supervisorId"))
        assertEquals(2, report.summary.nonStrike)
        assertEquals(4_250_000, report.summary.orderAmount)
        val row = report.rows.single()
        assertEquals(StaffBrief("s1", "nvbh01", "Trần Văn Nam"), row.salesperson)
        assertEquals(28, row.minutes)
    }

    @Test
    fun `the branches of a region go as one list, the month as its first day`() = runTest {
        functions.reply("""{"revenue":68400000,"order_count":42,"target":null}""")

        val report = repository.load(ReportKind.SALES, month, null, "sv1", listOf("b1", "b2")).value<SalesReport>()

        val url = functions.request().url
        assertEquals("2026-12-01", url.queryParameter("month"))
        assertEquals("sv1", url.queryParameter("supervisorId"))
        assertEquals("b1,b2", url.queryParameter("branchIds"))
        assertEquals(42, report.orderCount)
        assertNull("no target set this month stays no target, not zero", report.target)
    }

    @Test
    fun `orders come a page at a time, the first page from the top`() = runTest {
        functions.reply(
            """
            {"total":120,"total_amount":96000000,"counts":{"new":20,"confirmed":100},
             "items":[{"order_no":"DH-0120","order_date":"2026-12-05","salesperson":$rep,
                       "customer_code":"KH012","customer_name":"Tạp hoá Bà Bảy","status":"new",
                       "line_count":4,"total_amount":850000}]}
            """,
        )
        functions.reply("""{"total":120,"items":[]}""")

        val first = repository.load(ReportKind.ORDERS, month, null, null, null).value<OrdersReport>()
        repository.moreOrders(month, null, null, null, offset = 50, limit = 50)

        val firstUrl = functions.request().url
        assertEquals("0", firstUrl.queryParameter("offset"))
        assertEquals("2026-12-31", firstUrl.queryParameter("toDate"))
        assertEquals("50", functions.request().url.queryParameter("offset"))
        assertEquals(mapOf("new" to 20, "confirmed" to 100), first.counts)
        assertEquals("DH-0120", first.items.single().orderNo)
    }

    @Test
    fun `tracking names the outlet a rep is in, and their last move`() = runTest {
        functions.reply(
            """
            {"members":[{"code":"nvbh01","name":"Trần Văn Nam","clock_in":"07:58","clock_out":null,"planned":12,"visited":8,
                         "in_visit":{"code":"KH013","name":"Cửa hàng tiện lợi Minh Anh","since":"03:56"},
                         "orders":6,"revenue":4250000,
                         "last":{"kind":"order","at":"2026-12-05T03:50:00Z","detail":"DH-0120"},"battery_pct":64},
                        {"code":"nvbh02","name":"Lê Thị Hoa","planned":10,"visited":0}],
             "orders":[{"order_no":"DH-0120","created_at":"2026-12-05T03:50:00Z","total_amount":850000,
                        "salesperson":$rep,"customer":"Tạp hoá Bà Bảy","status":"new"}]}
            """,
        )

        val report = repository.load(ReportKind.DAILY_TRACKING, day, null, null, null).value<TrackingReport>()

        assertEquals("tracking", functions.request().url.queryParameter("report"))
        val (inVisit, notStarted) = report.members
        assertEquals("KH013 – Cửa hàng tiện lợi Minh Anh", inVisit.inVisit)
        assertEquals("03:56", inVisit.inVisitSince)
        assertEquals(LastActivity("order", "2026-12-05T03:50:00Z", "DH-0120"), inVisit.last)
        assertEquals(64, inVisit.batteryPct)
        assertNull(notStarted.clockIn)
        assertNull(notStarted.inVisit)
        assertEquals("nvbh01", report.orders.single().salesperson.code)
    }

    @Test
    fun `a scope with no reps in it is an empty report, not an error`() = runTest {
        // mgr-reports answers {"empty": true} when the region, area or
        // distributor picked has no reps under the caller.
        functions.reply("""{"empty":true}""")

        val report = repository.load(ReportKind.ACTIVITIES, day, null, null, listOf("b9")).value<ActivitiesReport>()

        assertEquals(0, report.summary.planned)
        assertTrue(report.members.isEmpty())
        assertTrue(report.rows.isEmpty())
    }

    @Test
    fun `a rep's day of photos keeps a punch without a photo`() = runTest {
        functions.reply(
            """
            {"punches":[{"type":"check_in","at":"07:58","photo_url":"https://x/in.jpg"},
                        {"type":"check_out","at":"17:30","photo_url":null}],
             "visits":[{"customer_code":"KH012","customer_name":"Tạp hoá Bà Bảy","check_in_at":"03:06",
                        "check_out_at":"03:34","check_in_photo_url":"https://x/v.jpg"}]}
            """,
        )

        val result = repository.photos("s1", "2026-12-05")

        val photos = (result as DataResult.Success).data
        assertEquals(listOf("https://x/in.jpg", null), photos.punches.map { it.url })
        assertEquals("KH012", photos.visits.single().customerCode)
        assertEquals("s1", functions.request().url.queryParameter("salespersonId"))
    }

    @Test
    fun `a failed report keeps the function's status and message`() = runTest {
        functions.reply("""{"code":"P0001","message":"Không thuộc nhóm của bạn"}""", code = 403)

        val result = repository.load(ReportKind.SKU, month, "s9", null, null)

        assertEquals(DataResult.Failure(AppError.Server(403, "Không thuộc nhóm của bạn")), result)
    }

    @Test
    fun `no connection is a network error`() = runTest {
        functions.goOffline()

        val result = repository.load(ReportKind.WORK, month, null, null, null)

        assertTrue("$result", (result as DataResult.Failure).error is AppError.Network)
    }
}
