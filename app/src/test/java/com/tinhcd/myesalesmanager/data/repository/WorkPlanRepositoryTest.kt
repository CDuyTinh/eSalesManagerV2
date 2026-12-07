package com.tinhcd.myesalesmanager.data.repository

import com.tinhcd.myesalesmanager.data.FunctionServer
import com.tinhcd.myesalesmanager.data.field
import com.tinhcd.myesalesmanager.data.json
import com.tinhcd.myesalesmanager.data.obj
import com.tinhcd.myesalesmanager.data.remote.service.WorkPlanService
import com.tinhcd.myesalesmanager.domain.AppError
import com.tinhcd.myesalesmanager.domain.DataResult
import com.tinhcd.myesalesmanager.domain.model.AssignDraft
import com.tinhcd.myesalesmanager.domain.model.PlanRepeat
import com.tinhcd.myesalesmanager.domain.model.RepeatEvery
import com.tinhcd.myesalesmanager.domain.model.WorkObjectKind
import com.tinhcd.myesalesmanager.domain.model.WorkPlanStatus
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Team work plans, through mgr-work-plans. Writes go as one POST with an
 * action; the plan inside travels to the database functions as it is, so its
 * keys are the database's own (salesperson_id, from_at...), while the action's
 * are the function's (action, id, approve, reason, status, repeat).
 */
class WorkPlanRepositoryTest {

    @get:Rule
    val functions = FunctionServer()

    private val repository by lazy { WorkPlanRepositoryImpl(functions.service(WorkPlanService::class.java)) }

    private val draft = AssignDraft(
        salespersonId = "s1",
        categoryId = "cat-visit",
        content = "  Kiểm tra trưng bày Tết  ",
        place = "   ",
        note = null,
        fromAt = "2026-12-08T08:00:00+07:00",
        toAt = "2026-12-08T10:00:00+07:00",
        objectIds = listOf("c1", "c2"),
    )

    @Test
    fun `plans are asked for by period, status and rep, and counted by status`() = runTest {
        functions.reply(
            """
            {"counts":{"submitted":2,"approved":5,"completed":1},
             "items":[{"id":"w1","salesperson":{"id":"s1","code":"nvbh01","name":"Trần Văn Nam"},
                       "author":{"id":"m1","code":"gs01","name":"Nguyễn Văn Giám"},"assigned_by_me":true,
                       "category_name":"Viếng thăm","object_kind":"customer","content":"Kiểm tra trưng bày",
                       "from_at":"2026-12-08T01:00:00Z","to_at":"2026-12-08T03:00:00Z","status":"approved",
                       "object_count":2,"repeats":true}]}
            """,
        )

        val page = (repository.plans(WorkPlanStatus.SUBMITTED, "s1", "2026-12-01", "2026-12-31", mine = false) as DataResult.Success).data

        val url = functions.request().url
        assertEquals("2026-12-01", url.queryParameter("fromDate"))
        assertEquals("submitted", url.queryParameter("statuses"))
        assertEquals("s1", url.queryParameter("salespersonId"))
        assertNull("only the manager's own plans send mine", url.queryParameter("mine"))
        assertEquals(5, page.counts[WorkPlanStatus.APPROVED])
        val plan = page.items.single()
        assertTrue(plan.assignedByMe)
        assertTrue(plan.repeats)
        assertEquals(WorkObjectKind.of("customer"), plan.objectKind)
        assertEquals(WorkPlanStatus.APPROVED, plan.status)
    }

    @Test
    fun `the manager's own plans are asked for with mine`() = runTest {
        functions.reply("""{"counts":{},"items":[]}""")

        repository.plans(null, null, "2026-12-01", "2026-12-31", mine = true)

        val url = functions.request().url
        assertEquals("1", url.queryParameter("mine"))
        assertNull(url.queryParameter("statuses"))
    }

    @Test
    fun `assigning sends the plan in the database's keys, trimmed, and returns its id`() = runTest {
        functions.reply("""{"id":"w9"}""")

        val result = repository.assign(draft, repeat = null)

        assertEquals(DataResult.Success("w9"), result)
        val request = functions.request()
        assertEquals("POST", request.method)
        val body = request.json
        assertEquals("assign", body.field("action"))
        val plan = body.obj("plan")
        assertEquals("s1", plan.field("salesperson_id"))
        assertEquals("cat-visit", plan.field("category_id"))
        assertEquals("Kiểm tra trưng bày Tết", plan.field("content"))
        assertEquals(listOf("c1", "c2"), plan.getValue("objects").jsonArray.map { it.jsonObject.field("id") })
        assertFalse("a blank place is left out: $plan", "place" in plan)
        assertFalse("no repeat asked, none sent: $body", "repeat" in body)
    }

    @Test
    fun `a repeated plan says how often and until when, and returns how many were made`() = runTest {
        // mgr-work-plans answers { count } for a repeat: one plan per day or week.
        functions.reply("""{"count":4}""")

        val result = repository.assign(draft, PlanRepeat(RepeatEvery.WEEK, "2026-12-29"))

        assertEquals(DataResult.Success("4"), result)
        val repeat = functions.request().json.obj("repeat")
        assertEquals("week", repeat.field("every"))
        assertEquals("2026-12-29", repeat.field("until"))
    }

    @Test
    fun `a refusal sends its reason trimmed`() = runTest {
        functions.reply("""{"id":"w1","status":"rejected"}""")

        repository.decide("w1", approve = false, reason = "  Trùng lịch họp  ")

        val body = functions.request().json
        assertEquals("decide", body.field("action"))
        assertEquals("false", body.field("approve"))
        assertEquals("Trùng lịch họp", body.field("reason"))
    }

    @Test
    fun `moving the manager's own plan sends the status code, and no blank reason`() = runTest {
        functions.reply("""{"id":"w1","status":"completed"}""")

        val result = repository.moveOwn("w1", WorkPlanStatus.COMPLETED, reason = "  ")

        assertEquals(DataResult.Success(Unit), result)
        val body = functions.request().json
        assertEquals("status", body.field("action"))
        assertEquals("completed", body.field("status"))
        assertFalse("$body", "reason" in body)
    }

    @Test
    fun `a blank search for a rep's outlets is not sent as a search`() = runTest {
        functions.reply("""[{"id":"c1","code":"KH001","name":"Tạp hóa Minh Anh","address":null}]""")

        val outlets = (repository.customersOf("s1", " ") as DataResult.Success).data

        val url = functions.request().url
        assertEquals("s1", url.queryParameter("customersOf"))
        assertNull(url.queryParameter("query"))
        assertEquals("KH001", outlets.single().code)
    }

    @Test
    fun `a plan someone else already moved comes back as the database's own sentence`() = runTest {
        functions.reply("""{"code":"P0001","message":"Kế hoạch đã được duyệt"}""", code = 409)

        val result = repository.cancel("w1", "Đổi lịch")

        assertEquals(DataResult.Failure(AppError.Rule("server", "Kế hoạch đã được duyệt")), result)
    }
}
