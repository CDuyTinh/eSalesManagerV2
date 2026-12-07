package com.tinhcd.myesalesmanager.data.repository

import com.tinhcd.myesalesmanager.data.FunctionServer
import com.tinhcd.myesalesmanager.data.field
import com.tinhcd.myesalesmanager.data.json
import com.tinhcd.myesalesmanager.data.remote.service.PersonalService
import com.tinhcd.myesalesmanager.domain.DataResult
import com.tinhcd.myesalesmanager.domain.model.GeoPoint
import com.tinhcd.myesalesmanager.domain.model.NotificationKind
import com.tinhcd.myesalesmanager.domain.model.WorkDay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * The manager's own day, through the functions the rep's app also uses:
 * work-day and submit-work-day, leave-requests, work-notes, notifications and
 * read-notification. Bodies carry the keys those functions read, which for
 * read-notification is sourceId, not source_id.
 */
class PersonalRepositoryTest {

    @get:Rule
    val functions = FunctionServer()

    private val repository by lazy { PersonalRepositoryImpl(functions.service(PersonalService::class.java)) }

    private val day = WorkDay(
        workDate = "2026-12-07", branchName = "NPP Trung Tâm", branchAddress = null,
        branchLat = 10.98, branchLng = 106.65, checkInAt = null, checkOutAt = null, openVisits = 0,
    )

    @Test
    fun `the day reads the distributor to clock in at and the calls still open`() = runTest {
        functions.reply(
            """
            {"work_date":"2026-12-07","branch":{"id":"b0","code":"NPP01","name":"NPP Trung Tâm","lat":10.98,"lng":106.65},
             "check_in_at":"2026-12-07T00:58:00Z","check_out_at":null,"open_visits":1}
            """,
        )

        val workDay = (repository.workDay("2026-12-07") as DataResult.Success).data

        assertEquals("2026-12-07", functions.request().url.queryParameter("date"))
        assertEquals("NPP Trung Tâm", workDay.branchName)
        assertEquals(10.98, workDay.branchLat!!, 0.0)
        assertEquals(1, workDay.openVisits)
    }

    @Test
    fun `clocking in sends how far the manager is from the distributor, as the server measures it`() = runTest {
        functions.reply("{}")

        // A thousandth of a degree of latitude north of the distributor: about 111 m.
        repository.punch(day, checkIn = true, at = GeoPoint(10.981, 106.65, 8f))

        val request = functions.request()
        assertEquals("/functions/v1/submit-work-day", request.target)
        val body = request.json
        assertEquals("check_in", body.field("type"))
        assertEquals("2026-12-07", body.field("work_date"))
        assertEquals(111.19, body.field("distance_m")!!.toDouble(), 0.5)
        assertEquals("8.0", body.field("accuracy_m"))
        assertTrue("the moment is the phone's, with its offset", body.field("happened_at")!!.contains("T"))
    }

    @Test
    fun `without a location, or a distributor with no coordinates, no distance is claimed`() = runTest {
        functions.reply("{}")
        functions.reply("{}")

        repository.punch(day, checkIn = false, at = null)
        repository.punch(day.copy(branchLat = null), checkIn = false, at = GeoPoint(10.981, 106.65, null))

        val noFix = functions.request().json
        assertEquals("check_out", noFix.field("type"))
        assertFalse("lat" in noFix)
        assertFalse("distance_m" in noFix)
        val noBranch = functions.request().json
        assertEquals("10.981", noBranch.field("lat"))
        assertFalse(noBranch.toString(), "distance_m" in noBranch)
    }

    @Test
    fun `leave lists its types and requests, a request goes trimmed and a withdrawal by id`() = runTest {
        functions.reply(
            """
            {"types":[{"leave_type_id":"lt1","code":"AL","name":"Nghỉ phép năm","is_paid":true},
                      {"leave_type_id":"lt2","code":"UL","name":"Nghỉ không lương","is_paid":false}],
             "requests":[{"request_id":"r1","type_name":"Nghỉ phép năm","from_date":"2026-12-24","to_date":"2026-12-24",
                          "reason":"Việc gia đình","status":"approved"}]}
            """,
        )
        functions.reply("{}")
        functions.reply("{}")

        val board = (repository.leave() as DataResult.Success).data
        repository.requestLeave("lt1", "2026-12-28", "2026-12-29", "  Về quê  ")
        repository.withdrawLeave("r1")

        assertEquals("/functions/v1/leave-requests", functions.request().target)
        assertFalse(board.types[1].isPaid)
        assertEquals("approved", board.requests.single().status)
        val request = functions.request().json
        assertEquals("lt1", request.field("leave_type_id"))
        assertEquals("Về quê", request.field("reason"))
        val withdrawal = functions.request()
        assertEquals("PATCH", withdrawal.method)
        assertEquals("r1", withdrawal.json.field("request_id"))
    }

    @Test
    fun `notes read done as done, and a new one is trimmed with a blank body left out`() = runTest {
        functions.reply(
            """
            {"notes":[{"note_id":"n1","title":"Gọi NPP","status":"done","result":"Đã gọi"},
                      {"note_id":"n2","title":"Kiểm kho","due_on":"2026-12-09"}]}
            """,
        )
        functions.reply("{}")
        functions.reply("{}")
        functions.reply("{}")

        val notes = (repository.notes() as DataResult.Success).data
        repository.addNote("  Họp NPP  ", body = "   ", dueOn = "2026-12-10")
        repository.completeNote("n2", "  Đủ hàng  ")
        repository.deleteNote("n1")

        functions.request()
        assertEquals(listOf(true, false), notes.map { it.done })
        val added = functions.request().json
        assertEquals("Họp NPP", added.field("title"))
        assertFalse("body" in added)
        assertEquals("2026-12-10", added.field("due_on"))
        val completed = functions.request()
        assertEquals("PATCH", completed.method)
        assertEquals("Đủ hàng", completed.json.field("result"))
        val deleted = functions.request()
        assertEquals("DELETE", deleted.method)
        assertEquals("n1", deleted.url.queryParameter("id"))
    }

    @Test
    fun `the unread count follows the server, on reading the feed and on marking read`() = runTest {
        functions.reply(
            """
            {"items":[{"kind":"team_leave","source_id":"l1","title":"Nghỉ phép chờ duyệt","body":"Trần Văn Nam","is_read":false},
                      {"kind":"something_new","source_id":"x","title":"Khác"}],
             "unread":2}
            """,
        )
        functions.reply("""{"marked":1,"unread":1}""")
        functions.reply("""{"marked":1,"unread":0}""")

        val feed = (repository.notifications() as DataResult.Success).data
        assertEquals(2, repository.unread.value)
        assertEquals(listOf(NotificationKind.TEAM_LEAVE, NotificationKind.OTHER), feed.items.map { it.kind })

        repository.markRead("team_leave", "l1")
        assertEquals(1, repository.unread.value)
        repository.markAllRead()
        assertEquals(0, repository.unread.value)

        functions.request()
        val one = functions.request().json
        assertEquals("team_leave", one.field("kind"))
        assertEquals("read-notification reads sourceId, in camelCase", "l1", one.field("sourceId"))
        assertEquals("true", functions.request().json.field("all"))
    }
}
