package com.tinhcd.myesalesmanager.data.repository

import com.tinhcd.myesalesmanager.data.FunctionServer
import com.tinhcd.myesalesmanager.data.field
import com.tinhcd.myesalesmanager.data.json
import com.tinhcd.myesalesmanager.data.remote.service.ApprovalService
import com.tinhcd.myesalesmanager.domain.AppError
import com.tinhcd.myesalesmanager.domain.DataResult
import com.tinhcd.myesalesmanager.domain.model.ApprovalCounts
import com.tinhcd.myesalesmanager.domain.model.ApprovalStatus
import com.tinhcd.myesalesmanager.domain.model.Decision
import com.tinhcd.myesalesmanager.domain.model.DisplayReward
import com.tinhcd.myesalesmanager.domain.model.StaffBrief
import com.tinhcd.myesalesmanager.domain.model.TradeKind
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * The approval lists and decisions, through mgr-approvals. Replies carry the
 * keys the mgr_* database functions build (mgr_leave_list, mgr_trade_list,
 * mgr_display_results, staff_brief), with pending / approved / rejected.
 */
class ApprovalRepositoryTest {

    @get:Rule
    val functions = FunctionServer()

    private val repository by lazy { ApprovalRepositoryImpl(functions.service(ApprovalService::class.java)) }

    private val rep = """{"id":"s1","code":"nvbh01","name":"Trần Văn Nam"}"""

    @Test
    fun `the counts cover every kind, work plans and display results too`() = runTest {
        functions.reply("""{"leave":2,"customer":1,"display":3,"loyalty":0,"posm":1,"work_plan":4,"display_result":2}""")

        val counts = (repository.counts() as DataResult.Success).data

        assertEquals("/functions/v1/mgr-approvals", functions.request().target)
        assertEquals(ApprovalCounts(2, 1, 3, 0, 1, 4, 2), counts)
        assertEquals(13, counts.total)
        assertEquals(3, counts.of(TradeKind.DISPLAY))
    }

    @Test
    fun `leaves are asked for by status, and keep the counts of every status`() = runTest {
        functions.reply(
            """
            {"counts":{"pending":1,"approved":3,"rejected":0},
             "items":[{"id":"l1","salesperson":$rep,"type_name":"Nghỉ phép năm","is_paid":true,
                       "from_date":"2026-12-08","to_date":"2026-12-09","days":2,"reason":"Việc gia đình",
                       "status":"pending","decision_note":null,"decided_at":null,
                       "created_at":"2026-12-05T08:00:00+07:00"}]}
            """,
        )

        val page = (repository.leaves(ApprovalStatus.PENDING) as DataResult.Success).data

        assertEquals("/functions/v1/mgr-approvals?kind=leave&statuses=pending", functions.request().target)
        assertEquals(mapOf(ApprovalStatus.PENDING to 1, ApprovalStatus.APPROVED to 3, ApprovalStatus.REJECTED to 0), page.counts)
        val leave = page.items.single()
        assertEquals(StaffBrief("s1", "nvbh01", "Trần Văn Nam"), leave.salesperson)
        assertEquals(2, leave.days)
        assertEquals(ApprovalStatus.PENDING, leave.status)
    }

    @Test
    fun `no status asks for every status`() = runTest {
        functions.reply("""{"counts":{},"items":[]}""")

        repository.leaves(null)

        assertEquals("/functions/v1/mgr-approvals?kind=leave", functions.request().target)
    }

    @Test
    fun `a blank search is not sent as a search`() = runTest {
        functions.reply("""{"counts":{},"items":[]}""")
        functions.reply("""{"counts":{},"items":[]}""")

        repository.customers(ApprovalStatus.PENDING, "   ")
        repository.customers(null, "Minh Anh")

        assertEquals("/functions/v1/mgr-approvals?kind=customer&statuses=pending", functions.request().target)
        assertEquals("/functions/v1/mgr-approvals?kind=customer&query=Minh%20Anh", functions.request().target)
    }

    @Test
    fun `a customer's detail counts its photos and says which routes already have it`() = runTest {
        functions.reply(
            """
            {"id":"c1","code":"KHM001","name":"Tạp hoá Cô Ba","status":"pending","created_at":"2026-12-05",
             "salesperson":$rep,"lat":10.77,"lng":106.69,
             "photos":[{"type_name":"Mặt tiền","url":"https://x/1.jpg"},{"type_name":"Bên trong","url":null}],
             "routes":[{"id":"r1","code":"T2-01","name":"Thứ 2","already_on":false},
                       {"id":"r2","code":"T5-01","name":"Thứ 5","already_on":true}]}
            """,
        )

        val detail = (repository.customerDetail("c1") as DataResult.Success).data

        assertEquals("/functions/v1/mgr-approvals?kind=customer&id=c1", functions.request().target)
        assertEquals(2, detail.summary.photoCount)
        assertEquals(listOf(false, true), detail.routes.map { it.alreadyOn })
        assertEquals(null, detail.photos[1].url)
    }

    @Test
    fun `trade sign-ups are asked for by kind and keep their outlet`() = runTest {
        functions.reply(
            """
            {"counts":{"pending":1},
             "items":[{"kind":"posm","id":"p1","status":"pending","registered_at":"2026-12-04",
                       "program_code":"POSM-Q4","program_name":"Kệ trưng bày","detail_name":"Kệ 3 tầng",
                       "qty":3,"approved_qty":null,"reason":"Cửa hàng mới",
                       "customer":{"id":"c1","code":"KH001","name":"Tạp hóa Minh Anh","address":"45 Nguyễn Trãi"},
                       "salesperson":$rep}]}
            """,
        )

        val trade = (repository.trades(TradeKind.POSM, ApprovalStatus.PENDING) as DataResult.Success).data.items.single()

        assertEquals("/functions/v1/mgr-approvals?kind=trade&types=posm&statuses=pending", functions.request().target)
        assertEquals(TradeKind.POSM, trade.kind)
        assertEquals(3, trade.qty)
        assertEquals("KH001", trade.customerCode)
    }

    @Test
    fun `display results join the undecided and the decided, counted by status`() = runTest {
        functions.reply(
            """
            [{"registration_id":"g1","program_code":"TB2609","level_name":"Mức 1","reward_type":"amount",
              "reward_amount":300000,"customer_code":"KH001","audits":3,"achieved":3,"decision":null}]
            """,
        )
        functions.reply(
            """
            [{"registration_id":"g2","level_name":"Mức 2","reward_type":"percent","reward_percent":2.5,"decision":"confirmed"},
             {"registration_id":"g3","level_name":"Mức 3","reward_type":"goods","reward_qty":2,
              "reward_product":"Nước ngọt Cola","decision":"rejected","decision_note":"Thiếu ảnh"}]
            """,
        )

        val page = (repository.displayResults(ApprovalStatus.APPROVED) as DataResult.Success).data

        assertEquals("/functions/v1/mgr-approvals?kind=display_result&decided=false", functions.request().target)
        assertEquals("/functions/v1/mgr-approvals?kind=display_result&decided=true", functions.request().target)
        assertEquals(mapOf(ApprovalStatus.PENDING to 1, ApprovalStatus.APPROVED to 1, ApprovalStatus.REJECTED to 1), page.counts)
        assertEquals(DisplayReward.Percent(2.5), page.items.single().reward)
    }

    @Test
    fun `each reward type is read as what it pays`() = runTest {
        functions.reply(
            """
            [{"registration_id":"a","reward_type":"amount","reward_amount":300000},
             {"registration_id":"g","reward_type":"goods","reward_qty":2,"reward_product":"Nước ngọt Cola"}]
            """,
        )
        functions.reply("[]")

        val items = (repository.displayResults(ApprovalStatus.PENDING) as DataResult.Success).data.items

        assertEquals(DisplayReward.Amount(300_000), items[0].reward)
        assertEquals(DisplayReward.Goods(2, "Nước ngọt Cola"), items[1].reward)
    }

    @Test
    fun `what a model made of the audits comes with the result`() = runTest {
        functions.reply(
            """
            [{"registration_id":"a","ai_checked":3,"ai_disagreed":1,"ai_last_summary":"Thiếu một mặt Cola"},
             {"registration_id":"b","ai_last_summary":"  "}]
            """,
        )
        functions.reply("[]")

        val items = (repository.displayResults(ApprovalStatus.PENDING) as DataResult.Success).data.items

        assertEquals(3, items[0].aiChecked)
        assertEquals(1, items[0].aiDisagreed)
        assertEquals("Thiếu một mặt Cola", items[0].aiLastSummary)
        assertEquals(0, items[1].aiChecked)
        assertNull(items[1].aiLastSummary)
    }

    @Test
    fun `a refusal without a reason is not sent`() = runTest {
        val result = repository.decideLeave("l1", Decision(approve = false, note = "   "))

        assertEquals(DataResult.Failure(AppError.Rule("reject_needs_note")), result)
        assertEquals(0, functions.requestCount)
    }

    @Test
    fun `a decision names its kind and sends the reason trimmed`() = runTest {
        functions.reply("""{"id":"c1","status":"approved"}""")

        val result = repository.decideCustomer("c1", Decision(approve = true, note = "  Khách mới tốt  ", routeId = "r1"))

        assertEquals(DataResult.Success(Unit), result)
        val request = functions.request()
        assertEquals("POST", request.method)
        val body = request.json
        assertEquals("customer", body.field("kind"))
        assertEquals("Khách mới tốt", body.field("note"))
        // The function reads routeId and approvedQty in camelCase (DecideBody).
        assertEquals("r1", body.field("routeId"))
        assertFalse("an absent quantity is left out, not sent as null: $body", "approvedQty" in body)
    }

    @Test
    fun `a POSM grant sends the quantity under the trade kind`() = runTest {
        functions.reply("""{"id":"p1","status":"approved"}""")

        repository.decideTrade(TradeKind.POSM, "p1", Decision(approve = true, approvedQty = 2))

        val body = functions.request().json
        assertEquals("posm", body.field("kind"))
        assertEquals("2", body.field("approvedQty"))
    }

    @Test
    fun `a request already decided by someone else comes back as the database's own sentence`() = runTest {
        functions.reply("""{"code":"P0001","message":"Đơn này đã được xử lý"}""", code = 409)

        val result = repository.decideLeave("l1", Decision(approve = true))

        assertEquals(DataResult.Failure(AppError.Rule("server", "Đơn này đã được xử lý")), result)
    }

    @Test
    fun `any other server failure keeps its status and message`() = runTest {
        functions.reply("""{"message":"mgr_leave_list failed"}""", code = 500)

        val result = repository.leaves(null)

        assertEquals(DataResult.Failure(AppError.Server(500, "mgr_leave_list failed")), result)
    }

    @Test
    fun `no connection is a network error`() = runTest {
        functions.goOffline()

        val result = repository.counts()

        assertTrue("$result", (result as DataResult.Failure).error is AppError.Network)
    }
}
