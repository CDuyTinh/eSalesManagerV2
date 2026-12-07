package com.tinhcd.myesalesmanager.data.repository

import com.tinhcd.myesalesmanager.data.FunctionServer
import com.tinhcd.myesalesmanager.data.remote.service.DashboardService
import com.tinhcd.myesalesmanager.domain.AppError
import com.tinhcd.myesalesmanager.domain.DataResult
import com.tinhcd.myesalesmanager.domain.model.ChartRange
import com.tinhcd.myesalesmanager.domain.model.SalesPoint
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The Overview tab, through mgr-dashboard (the mgr_dashboard database function's keys). */
class DashboardRepositoryTest {

    @get:Rule
    val functions = FunctionServer()

    private val repository by lazy { DashboardRepositoryImpl(functions.service(DashboardService::class.java)) }

    @Test
    fun `the team's day and month are read, with every chart and the product-group targets`() = runTest {
        functions.reply(
            """
            {"date":"2026-12-07","team_size":5,
             "today":{"revenue":4250000,"order_count":6,"visit_done":8,"visit_planned":12,"sku_per_order":4.5,"active_reps":4},
             "month":{"revenue":68400000,"revenue_target":120000000,"order_count":42,"order_target":null,
                      "visit_done":150,"visit_planned":210,"sku_per_order":4.2,"vpo":456000,"new_customers":3},
             "members":[{"id":"s1","code":"nvbh01","name":"Trần Văn Nam","today_revenue":850000,"today_orders":2,
                         "today_visits":3,"today_planned":4,"month_revenue":15000000,"month_orders":12,"revenue_target":null}],
             "charts":{"this_week":[{"title":"T2","actual":3000000},{"title":"T3","actual":4250000}],
                       "last_week":[{"title":"T2","actual":2500000}],
                       "this_month":[]},
             "product_targets":[{"kind":"category","id":"g1","name":"Nước giải khát","target":50000000,"actual":21000000},
                                {"kind":"product","id":"p1","name":"Nước ngọt Cola","target":10000000,"actual":6000000}]}
            """,
        )

        val dashboard = (repository.overview("2026-12-07", null, "sv1", listOf("b1", "b2")) as DataResult.Success).data

        val url = functions.request().url
        assertEquals("2026-12-07", url.queryParameter("date"))
        assertEquals("sv1", url.queryParameter("supervisorId"))
        assertEquals("b1,b2", url.queryParameter("branchIds"))
        assertEquals(12, dashboard.today.visitPlanned)
        assertEquals(120_000_000L, dashboard.month.revenueTarget)
        assertNull("no order target this month stays no target", dashboard.month.orderTarget)
        assertNull(dashboard.members.single().revenueTarget)
        assertEquals(listOf(SalesPoint("T2", 3_000_000), SalesPoint("T3", 4_250_000)), dashboard.charts[ChartRange.THIS_WEEK])
        assertTrue(dashboard.charts.getValue(ChartRange.THIS_MONTH).isEmpty())
        assertTrue("a category target is a group", dashboard.productTargets[0].isGroup)
        assertFalse(dashboard.productTargets[1].isGroup)
    }

    @Test
    fun `a chart the server leaves out reads as no points, not a failure`() = runTest {
        functions.reply(
            """{"date":"2026-12-07","today":{},"month":{},"charts":{"this_week":[{"title":"T2","actual":1}]}}""",
        )

        val dashboard = (repository.overview("2026-12-07", null, null, null) as DataResult.Success).data

        assertTrue(dashboard.charts.getValue(ChartRange.LAST_WEEK).isEmpty())
        assertNull(functions.request().url.queryParameter("branchIds"))
    }

    @Test
    fun `a failure keeps the function's status and message`() = runTest {
        functions.reply("""{"message":"mgr_dashboard: not a manager"}""", code = 403)

        val result = repository.overview("2026-12-07", null, null, null)

        assertEquals(DataResult.Failure(AppError.Server(403, "mgr_dashboard: not a manager")), result)
    }
}
