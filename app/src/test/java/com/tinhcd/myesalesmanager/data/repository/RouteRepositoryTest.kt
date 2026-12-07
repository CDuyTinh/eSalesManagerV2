package com.tinhcd.myesalesmanager.data.repository

import com.tinhcd.myesalesmanager.data.FunctionServer
import com.tinhcd.myesalesmanager.data.field
import com.tinhcd.myesalesmanager.data.json
import com.tinhcd.myesalesmanager.data.remote.service.RouteService
import com.tinhcd.myesalesmanager.domain.AppError
import com.tinhcd.myesalesmanager.domain.DataResult
import com.tinhcd.myesalesmanager.domain.model.StaffBrief
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Routes, through mgr-routes. A route's detail is three database functions
 * joined by the Edge Function (mgr_route_detail, mgr_route_pending,
 * mgr_route_sales); writes are one POST with an action, in snake_case, as the
 * function reads them.
 */
class RouteRepositoryTest {

    @get:Rule
    val functions = FunctionServer()

    private val repository by lazy { RouteRepositoryImpl(functions.service(RouteService::class.java)) }

    private val nam = StaffBrief("s1", "nvbh01", "Trần Văn Nam")
    private val namJson = """{"id":"s1","code":"nvbh01","name":"Trần Văn Nam"}"""

    @Test
    fun `the team's routes keep how many outlets each weekday calls on`() = runTest {
        functions.reply(
            """
            [{"id":"r1","code":"T2-01","name":"Thứ 2 - Phú Hòa","is_active":true,"salesperson":$namJson,
              "customer_count":24,"per_weekday":[12,0,6,0,6,0,0]},
             {"id":"r2","code":"OLD","name":"Tuyến cũ","is_active":false,"customer_count":0}]
            """,
        )

        val routes = (repository.routes() as DataResult.Success).data

        assertEquals("/functions/v1/mgr-routes", functions.request().target)
        assertEquals(listOf(12, 0, 6, 0, 6, 0, 0), routes[0].perWeekday)
        assertEquals(nam, routes[0].rep)
        assertFalse(routes[1].isActive)
        assertNull(routes[1].rep)
    }

    @Test
    fun `a route's detail joins its outlets, a hand-over waiting for its date, and its sales`() = runTest {
        functions.reply(
            """
            {"id":"r1","code":"T2-01","name":"Thứ 2 - Phú Hòa","salesperson":$namJson,
             "customers":[{"customer_id":"c1","code":"KH001","name":"Tạp hóa Minh Anh","address":"45 Nguyễn Trãi",
                           "lat":10.98,"lng":106.65,"visit_order":1,"visit_weekdays":[1,4],"visit_weeks":[1,3],
                           "last_visit":"2026-12-01","last_order":"2026-11-24"}],
             "history":[{"at":"2026-11-18T02:00:00Z","text":"Thêm KH001","actor":"Nguyễn Văn Giám"}],
             "pending_assignment":{"to":{"id":"s2","code":"nvbh02","name":"Lê Thị Hoa"},"effective_date":"2026-12-15","note":"Chia lại tuyến"},
             "sales":[{"month":"2026-11","revenue":45000000,"orders":30,
                       "by_salesperson":[{"salesperson":$namJson,"revenue":45000000,"orders":30}]}]}
            """,
        )

        val route = (repository.detail("r1") as DataResult.Success).data

        assertEquals("/functions/v1/mgr-routes?id=r1", functions.request().target)
        val outlet = route.outlets.single()
        assertEquals(listOf(1, 4), outlet.weekdays)
        assertEquals(listOf(1, 3), outlet.weeks)
        assertEquals(10.98, outlet.lat!!, 0.0)
        assertEquals("Lê Thị Hoa", route.pending!!.to!!.name)
        assertEquals("2026-12-15", route.pending!!.effectiveDate)
        assertEquals(listOf(nam to 45_000_000L), route.sales.single().bySalesperson)
    }

    @Test
    fun `no hand-over waiting reads as none`() = runTest {
        functions.reply("""{"id":"r1","code":"T2-01","name":"Thứ 2","pending_assignment":null,"sales":[]}""")

        val route = (repository.detail("r1") as DataResult.Success).data

        assertNull(route.pending)
        assertTrue(route.outlets.isEmpty())
    }

    @Test
    fun `outlets to add are searched by what was typed, trimmed`() = runTest {
        functions.reply("""[{"customer_id":"c9","code":"KH009","name":"Quán Cô Tư","on_routes":"T5-01"}]""")
        functions.reply("[]")

        val found = (repository.candidates("r1", "  Cô Tư ") as DataResult.Success).data
        repository.candidates("r1", "   ")

        val first = functions.request().url
        assertEquals("r1", first.queryParameter("candidates"))
        assertEquals("Cô Tư", first.queryParameter("query"))
        assertNull(functions.request().url.queryParameter("query"))
        assertEquals("T5-01", found.single().onRoutes)
    }

    @Test
    fun `an outlet is put on a route with its weekdays and weeks`() = runTest {
        functions.reply("{}")

        repository.setOutlet("r1", "c9", weekdays = listOf(2, 5), weeks = emptyList())

        val body = functions.request().json
        assertEquals("set", body.field("action"))
        assertEquals("r1", body.field("route_id"))
        assertEquals("c9", body.field("customer_id"))
        assertEquals(listOf("2", "5"), body.getValue("weekdays").jsonArray.map { it.jsonPrimitive.content })
        assertTrue("an empty week list means every week, and is sent", body.getValue("weeks").jsonArray.isEmpty())
    }

    @Test
    fun `a new visit order is sent as the outlets in order`() = runTest {
        functions.reply("{}")

        repository.reorder("r1", listOf("c3", "c1", "c2"))

        val body = functions.request().json
        assertEquals("reorder", body.field("action"))
        assertEquals(listOf("c3", "c1", "c2"), body.getValue("customer_ids").jsonArray.map { it.jsonPrimitive.content })
    }

    @Test
    fun `a hand-over names the new rep and the day it takes effect`() = runTest {
        functions.reply("{}")

        repository.assign("r1", "s2", note = "   ", effectiveDate = "2026-12-15")

        val body = functions.request().json
        assertEquals("assign", body.field("action"))
        assertEquals("s2", body.field("salesperson_id"))
        assertEquals("2026-12-15", body.field("effective_date"))
        assertFalse("a blank note is left out: $body", "note" in body)
    }

    @Test
    fun `a new route is created for a rep and its id comes back`() = runTest {
        functions.reply("""{"id":"r9"}""")

        val result = repository.create("s1", "  Thứ 7 - Chợ  ", code = " ")

        assertEquals(DataResult.Success("r9"), result)
        val body = functions.request().json
        assertEquals("create", body.field("action"))
        assertEquals("Thứ 7 - Chợ", body.field("name"))
        assertFalse("no route yet, no route_id: $body", "route_id" in body)
        assertFalse("a blank code is left for the database to make: $body", "code" in body)
    }

    @Test
    fun `a reply to create without an id is a failure, not a route with no id`() = runTest {
        functions.reply("{}")

        val result = repository.create("s1", "Thứ 7", code = null)

        assertTrue("$result", (result as DataResult.Failure).error is AppError.Unknown)
    }

    @Test
    fun `an outlet another route already calls on that day comes back as the database's sentence`() = runTest {
        functions.reply("""{"code":"P0001","message":"KH009 đã có trên tuyến T5-01"}""", code = 409)

        val result = repository.setOutlet("r1", "c9", listOf(4), emptyList())

        assertEquals(DataResult.Failure(AppError.Rule("server", "KH009 đã có trên tuyến T5-01")), result)
    }
}
