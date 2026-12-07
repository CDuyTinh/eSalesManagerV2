package com.tinhcd.myesalesmanager.data.repository

import com.tinhcd.myesalesmanager.core.photo.PhotoStore
import com.tinhcd.myesalesmanager.data.FunctionServer
import com.tinhcd.myesalesmanager.data.field
import com.tinhcd.myesalesmanager.data.json
import com.tinhcd.myesalesmanager.data.obj
import com.tinhcd.myesalesmanager.data.remote.service.WorkWithService
import com.tinhcd.myesalesmanager.data.remote.storage.PhotoUploader
import com.tinhcd.myesalesmanager.data.session.SessionStore
import com.tinhcd.myesalesmanager.domain.AppError
import com.tinhcd.myesalesmanager.domain.DataResult
import com.tinhcd.myesalesmanager.domain.model.DisplayScore
import com.tinhcd.myesalesmanager.domain.model.GeoPoint
import com.tinhcd.myesalesmanager.domain.model.Manager
import com.tinhcd.myesalesmanager.domain.model.Position
import com.tinhcd.myesalesmanager.domain.model.VisitStatus
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.verify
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
 * Working with a rep, through mgr-work-with: their route, the supervisor's
 * own call at an outlet, and scoring a display. A score goes to the same
 * submit_display_audit the rep's app uses, so it carries that function's keys
 * and photos already in storage.
 */
class WorkWithRepositoryTest {

    @get:Rule
    val functions = FunctionServer()

    private val uploader = mockk<PhotoUploader>()
    private val photos = mockk<PhotoStore>()
    private val session = SessionStore()

    private val repository by lazy {
        WorkWithRepositoryImpl(functions.service(WorkWithService::class.java), uploader, photos, session)
    }

    private val me = Manager("m1", "gs01", "Nguyễn Văn Giám", Position.SS, "b0", "NPP01", "NPP Trung Tâm")

    @Test
    fun `a rep's route shows where each of the two has been`() = runTest {
        functions.reply(
            """
            {"date":"2026-12-07","rep":{"id":"s1","code":"nvbh01","name":"Trần Văn Nam"},"open_visit_id":"v9",
             "stops":[{"customer_id":"c1","code":"KH001","name":"Tạp hóa Minh Anh","lat":10.98,"lng":106.65,"planned":true,
                       "rep_status":"completed","rep_check_in":"08:10","rep_order_amount":850000,
                       "my_visit_id":"v9","my_status":"in_progress"},
                      {"customer_id":"c2","code":"KH002","name":"Quán Cô Ba","planned":false}]}
            """,
        )

        val route = (repository.route("s1", "2026-12-07") as DataResult.Success).data

        val url = functions.request().url
        assertEquals("s1", url.queryParameter("rep"))
        assertEquals("2026-12-07", url.queryParameter("date"))
        assertEquals("v9", route.openVisitId)
        val (visited, notYet) = route.stops
        assertEquals(VisitStatus.COMPLETED, visited.repStatus)
        assertEquals(850_000L, visited.repOrderAmount)
        assertEquals(VisitStatus.IN_PROGRESS, visited.myStatus)
        assertNull("not visited by either reads as no status", notYet.repStatus)
        assertFalse(notYet.planned)
    }

    @Test
    fun `checking in at an outlet sends where the supervisor is and returns the new visit`() = runTest {
        functions.reply("""{"visit_id":"v10"}""")

        val result = repository.checkIn("s1", "c1", GeoPoint(10.98, 106.65, 12f))

        assertEquals(DataResult.Success("v10"), result)
        val body = functions.request().json
        assertEquals("check_in", body.field("action"))
        assertEquals("s1", body.field("rep_id"))
        assertEquals("c1", body.field("customer_id"))
        assertEquals("12.0", body.field("accuracy_m"))
    }

    @Test
    fun `a check-in without a location sends none, and the server decides`() = runTest {
        functions.reply("""{"visit_id":"v10"}""")

        repository.checkIn("s1", "c1", at = null)

        val body = functions.request().json
        assertFalse("lat" in body)
        assertFalse("accuracy_m" in body)
    }

    @Test
    fun `a reply to check-in without a visit is a failure`() = runTest {
        functions.reply("{}")

        val result = repository.checkIn("s1", "c1", at = null)

        assertTrue("$result", (result as DataResult.Failure).error is AppError.Unknown)
    }

    @Test
    fun `a visit reads the outlet, the rep's day there, the displays to score, and what was done`() = runTest {
        functions.reply(
            """
            {"visit_id":"v9","status":"in_progress","check_in_at":"2026-12-07T02:00:00Z","distance_m":35,
             "customer":{"id":"c1","code":"KH001","name":"Tạp hóa Minh Anh","phone":"0281234001"},
             "rep_today":{"status":"completed","check_in_at":"08:10","order_amount":850000},
             "programs":[{"program_id":"p1","program_code":"TB2609","level_id":"l1","level_name":"Mức 1","required_faces":6,
                          "registered":true,"my_audit_id":null,"my_photos":0,
                          "rep_audit":{"audit_date":"2026-12-05","counted_faces":7,"achieved":true}}],
             "tasks":{"stock_count":{"at":"2026-12-07T02:10:00Z","lines":12},
                      "orders":[{"id":"o1","order_no":"DH-0121","total_amount":1200000,"discount_amount":60000}],
                      "posm_checked":2,"surveys_done":1,"feedback":false,"min_minutes":10}}
            """,
        )

        val visit = (repository.visit("v9") as DataResult.Success).data

        assertEquals("v9", functions.request().url.queryParameter("visit"))
        assertEquals(VisitStatus.IN_PROGRESS, visit.status)
        assertEquals(35, visit.distanceM)
        assertEquals("0281234001", visit.customerPhone)
        assertEquals(VisitStatus.COMPLETED, visit.repStatus)
        val display = visit.programs.single()
        assertEquals(6, display.requiredFaces)
        assertEquals(7, display.repFaces)
        assertEquals(12, visit.tasks!!.stockCountLines)
        assertEquals("DH-0121", visit.tasks!!.orders.single().orderNo)
    }

    @Test
    fun `checking out leaves a blank note out`() = runTest {
        functions.reply("""{"ok":true}""")

        repository.checkOut("v9", note = "  ", at = GeoPoint(10.98, 106.65, null))

        val body = functions.request().json
        assertEquals("check_out", body.field("action"))
        assertEquals("v9", body.field("visit_id"))
        assertFalse("note" in body)
        assertEquals("10.98", body.field("lat"))
    }

    // --- Scoring a display ----------------------------------------------------------

    private val score = DisplayScore(
        visitId = "v9", programId = "p1", levelId = "l1", countedFaces = 7, achieved = true,
        note = "  Đủ mặt hàng  ", photoPaths = listOf("/cache/a.jpg", "/cache/b.jpg"),
    )

    private fun photosUpload() {
        session.current.value = me
        coEvery { photos.compress(any()) } returns 120_000L
        coEvery { uploader.upload("m1", "v9", "/cache/a.jpg", any()) } returns "m1/v9/a.jpg"
        coEvery { uploader.upload("m1", "v9", "/cache/b.jpg", any()) } returns "m1/v9/b.jpg"
        every { uploader.deleteLocal(any()) } just runs
    }

    @Test
    fun `a score uploads its photos first, under the supervisor, then sends them with the score`() = runTest {
        photosUpload()
        functions.reply("""{"id":"a1"}""")

        val result = repository.scoreDisplay(score)

        assertEquals(DataResult.Success(Unit), result)
        coVerifyOrder {
            photos.compress("/cache/a.jpg")
            uploader.upload("m1", "v9", "/cache/a.jpg", any())
            photos.compress("/cache/b.jpg")
            uploader.upload("m1", "v9", "/cache/b.jpg", any())
            uploader.deleteLocal("/cache/a.jpg")
            uploader.deleteLocal("/cache/b.jpg")
        }
        val audit = functions.request().json.obj("audit")
        assertEquals("v9", audit.field("visit_id"))
        assertEquals("7", audit.field("counted_faces"))
        assertEquals("Đủ mặt hàng", audit.field("note"))
        val sent = audit.getValue("photos").jsonArray.map { it.jsonObject }
        assertEquals(listOf("m1/v9/a.jpg", "m1/v9/b.jpg"), sent.map { it.field("storage_path") })
        assertEquals("120000", sent.first().field("file_size"))
    }

    @Test
    fun `a refused score keeps the photos on the phone, to be sent again`() = runTest {
        photosUpload()
        functions.reply("""{"code":"P0001","message":"Đã chấm hôm nay"}""", code = 409)

        val result = repository.scoreDisplay(score)

        assertEquals(DataResult.Failure(AppError.Rule("server", "Đã chấm hôm nay")), result)
        verify(exactly = 0) { uploader.deleteLocal(any()) }
    }

    @Test
    fun `no profile loaded, nothing is uploaded or sent`() = runTest {
        val result = repository.scoreDisplay(score)

        assertEquals(DataResult.Failure(AppError.Auth("profile_not_loaded")), result)
        coVerify(exactly = 0) { uploader.upload(any(), any(), any(), any()) }
        assertEquals(0, functions.requestCount)
    }
}
