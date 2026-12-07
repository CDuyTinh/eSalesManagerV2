package com.tinhcd.myesalesmanager.data.repository

import com.tinhcd.myesalesmanager.core.photo.PhotoStore
import com.tinhcd.myesalesmanager.data.FunctionServer
import com.tinhcd.myesalesmanager.data.di.NetworkModule
import com.tinhcd.myesalesmanager.data.field
import com.tinhcd.myesalesmanager.data.json
import com.tinhcd.myesalesmanager.data.remote.service.EdacService
import com.tinhcd.myesalesmanager.data.remote.storage.PhotoUploader
import com.tinhcd.myesalesmanager.data.session.SessionStore
import com.tinhcd.myesalesmanager.domain.AppError
import com.tinhcd.myesalesmanager.domain.DataResult
import com.tinhcd.myesalesmanager.domain.model.EdacAnswer
import com.tinhcd.myesalesmanager.domain.model.EdacKind
import com.tinhcd.myesalesmanager.domain.model.EdacObserved
import com.tinhcd.myesalesmanager.domain.model.EdacStep
import com.tinhcd.myesalesmanager.domain.model.Manager
import com.tinhcd.myesalesmanager.domain.model.Position
import io.mockk.coEvery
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
 * EDAC coaching, through mgr-edac: the day's sessions, each step's form, and
 * saving a step. The answers travel to mgr_edac_save as they are, so they use
 * its keys (criterion_id, value, yes, text, note). Finishing uploads the two
 * photos first: mgr_edac_finish checks both are in storage.
 */
class EdacRepositoryTest {

    @get:Rule
    val functions = FunctionServer()

    private val uploader = mockk<PhotoUploader>()
    private val photos = mockk<PhotoStore>()
    private val session = SessionStore()

    private val repository by lazy {
        EdacRepositoryImpl(
            service = functions.service(EdacService::class.java),
            uploader = uploader,
            photos = photos,
            session = session,
            json = NetworkModule.provideJson(),
        )
    }

    private val rep = """{"id":"s1","code":"nvbh01","name":"Trần Văn Nam"}"""

    @Test
    fun `a session not begun starts at the first step, a finished one says so`() = runTest {
        functions.reply(
            """
            [{"plan_id":"w1","content":"Huấn luyện bán hàng","from_at":"2026-12-07T01:00:00Z","to_at":"2026-12-07T09:00:00Z",
              "rep":$rep,"training":null},
             {"plan_id":"w2","from_at":"2026-12-07T01:00:00Z","to_at":"2026-12-07T09:00:00Z","rep":$rep,
              "training":{"id":"t2","current_step":8,"status":"completed"}}]
            """,
        )

        val (notBegun, finished) = (repository.sessions("2026-12-07") as DataResult.Success).data

        assertEquals("2026-12-07", functions.request().url.queryParameter("date"))
        assertNull(notBegun.trainingId)
        assertEquals(0, notBegun.currentStep)
        assertFalse(notBegun.completed)
        assertEquals("t2", finished.trainingId)
        assertTrue(finished.completed)
    }

    @Test
    fun `starting a session sends the plan it belongs to and returns the training`() = runTest {
        functions.reply("""{"id":"t1"}""")

        val result = repository.start(repId = "s1", planId = "w1")

        assertEquals(DataResult.Success("t1"), result)
        val body = functions.request().json
        assertEquals("start", body.field("action"))
        assertEquals("w1", body.field("plan_id"))
        assertEquals("s1", body.field("rep_id"))
    }

    @Test
    fun `a step's form reads each kind of criterion, its answer, and what was observed`() = runTest {
        functions.reply(
            """
            {"step":1,"customer":{"id":"c1","code":"KH001","name":"Tạp hóa Minh Anh","address":"45 Nguyễn Trãi"},
             "note":"Chào hỏi tốt",
             "criteria":[{"id":"k1","content":"Chào hỏi","kind":"yes_no","required":true,"answer":{"yes":true}},
                         {"id":"k2","content":"Trưng bày","kind":"scale","kpi":"≥ 3",
                          "options":[{"value":1,"label":"Kém"},{"value":3,"label":"Tốt"}],"answer":{"value":3,"note":"Đủ hàng"}},
                         {"id":"k3","content":"Ghi chú","kind":"text","required":false}],
             "observed":[{"content":"Chào hỏi","yes":2,"no":1}]}
            """,
        )

        val form = (repository.form("t1", EdacStep.OBSERVE, "c1") as DataResult.Success).data

        val url = functions.request().url
        assertEquals("1", url.queryParameter("step"))
        assertEquals("c1", url.queryParameter("customer"))
        assertEquals(listOf(EdacKind.YES_NO, EdacKind.SCALE, EdacKind.TEXT), form.criteria.map { it.kind })
        assertEquals(EdacAnswer(value = 3, note = "Đủ hàng"), form.criteria[1].answer)
        assertNull(form.criteria[2].answer)
        assertEquals("KH001", form.customer!!.code)
        assertEquals(listOf(EdacObserved("Chào hỏi", 2, 1)), form.observed)
    }

    @Test
    fun `the outlets of a step say which steps each has done`() = runTest {
        functions.reply(
            """{"step":4,"outlets":[{"customer_id":"c1","code":"KH001","name":"Tạp hóa Minh Anh","due":true,"done_steps":[1,3]}]}""",
        )

        val outlet = (repository.outlets("t1", EdacStep.APPLY) as DataResult.Success).data.single()

        assertNull("the list is asked for no outlet", functions.request().url.queryParameter("customer"))
        assertEquals(setOf(1, 3), outlet.doneSteps)
    }

    @Test
    fun `saving a step sends its answers in the database's keys, trimmed, and returns the step reached`() = runTest {
        functions.reply("""{"current_step":5}""")

        val result = repository.save(
            id = "t1",
            step = EdacStep.APPLY,
            customerId = "c1",
            answers = mapOf(
                "k1" to EdacAnswer(yes = true, note = "   "),
                "k3" to EdacAnswer(text = "  Cần luyện thêm phần chốt đơn  "),
            ),
            note = "  Tiến bộ  ",
            finish = true,
        )

        assertEquals(DataResult.Success(5), result)
        val body = functions.request().json
        assertEquals("save", body.field("action"))
        assertEquals("4", body.field("step"))
        assertEquals("true", body.field("finish"))
        assertEquals("Tiến bộ", body.field("note"))
        val answers = body.getValue("answers").jsonArray.map { it.jsonObject }
        assertEquals(listOf("k1", "k3"), answers.map { it.field("criterion_id") })
        assertFalse("a blank note on an answer is left out", "note" in answers[0])
        assertEquals("Cần luyện thêm phần chốt đơn", answers[1].field("text"))
    }

    @Test
    fun `a step not yet open comes back as the database's sentence`() = runTest {
        functions.reply("""{"code":"P0001","message":"Chưa tới bước này"}""", code = 409)

        val result = repository.save("t1", EdacStep.FINISH, null, emptyMap(), null, finish = false)

        assertEquals(DataResult.Failure(AppError.Rule("server", "Chưa tới bước này")), result)
    }

    // --- Finishing the day ------------------------------------------------------------

    private fun photosUpload() {
        session.current.value = Manager("m1", "gs01", "Nguyễn Văn Giám", Position.SS, "b0", "NPP01", "NPP Trung Tâm")
        coEvery { photos.compress(any()) } returns 100_000L
        coEvery { uploader.upload("m1", "edac-t1", "/cache/me.jpg", any()) } returns "m1/edac-t1/me.jpg"
        coEvery { uploader.upload("m1", "edac-t1", "/cache/rep.jpg", any()) } returns "m1/edac-t1/rep.jpg"
        every { uploader.deleteLocal(any()) } just runs
    }

    @Test
    fun `finishing uploads both photos into the training's folder first, then sends their paths`() = runTest {
        photosUpload()
        functions.reply("""{"ok":true}""")

        val result = repository.finish("t1", "  Đạt yêu cầu  ", supervisorPhoto = "/cache/me.jpg", salespersonPhoto = "/cache/rep.jpg")

        assertEquals(DataResult.Success(Unit), result)
        coVerifyOrder {
            uploader.upload("m1", "edac-t1", "/cache/me.jpg", any())
            uploader.upload("m1", "edac-t1", "/cache/rep.jpg", any())
            uploader.deleteLocal("/cache/me.jpg")
            uploader.deleteLocal("/cache/rep.jpg")
        }
        val body = functions.request().json
        assertEquals("finish", body.field("action"))
        assertEquals("Đạt yêu cầu", body.field("result"))
        assertEquals("m1/edac-t1/me.jpg", body.field("supervisor_photo"))
        assertEquals("m1/edac-t1/rep.jpg", body.field("salesperson_photo"))
    }

    @Test
    fun `a finish refused keeps both photos on the phone`() = runTest {
        photosUpload()
        functions.reply("""{"code":"P0001","message":"Chưa xong bước Đánh giá"}""", code = 409)

        val result = repository.finish("t1", "Đạt", "/cache/me.jpg", "/cache/rep.jpg")

        assertEquals(DataResult.Failure(AppError.Rule("server", "Chưa xong bước Đánh giá")), result)
        verify(exactly = 0) { uploader.deleteLocal(any()) }
    }
}
