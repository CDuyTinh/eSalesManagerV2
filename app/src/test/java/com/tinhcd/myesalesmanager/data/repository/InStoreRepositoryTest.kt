package com.tinhcd.myesalesmanager.data.repository

import com.tinhcd.myesalesmanager.core.photo.PhotoStore
import com.tinhcd.myesalesmanager.core.ui.todayVn
import com.tinhcd.myesalesmanager.data.FunctionServer
import com.tinhcd.myesalesmanager.data.field
import com.tinhcd.myesalesmanager.data.json
import com.tinhcd.myesalesmanager.data.obj
import com.tinhcd.myesalesmanager.data.remote.service.InStoreService
import com.tinhcd.myesalesmanager.data.remote.storage.PhotoUploader
import com.tinhcd.myesalesmanager.data.session.SessionStore
import com.tinhcd.myesalesmanager.domain.AppError
import com.tinhcd.myesalesmanager.domain.DataResult
import com.tinhcd.myesalesmanager.domain.model.Manager
import com.tinhcd.myesalesmanager.domain.model.Position
import com.tinhcd.myesalesmanager.domain.model.PosmCheck
import com.tinhcd.myesalesmanager.domain.model.PosmCondition
import com.tinhcd.myesalesmanager.domain.model.PosmPlaced
import com.tinhcd.myesalesmanager.domain.model.QtyLine
import io.mockk.coEvery
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * What the supervisor does inside an outlet, through mgr-work-with: count the
 * stock, take an order on the rep's behalf, check POSM, a competitor survey,
 * the customer's feedback. Each write goes to the same database function the
 * rep's app writes to (submit_order, submit_posm_check...), so it carries that
 * function's keys; those with photos upload them first.
 */
class InStoreRepositoryTest {

    @get:Rule
    val functions = FunctionServer()

    private val uploader = mockk<PhotoUploader>()
    private val photos = mockk<PhotoStore>()
    private val session = SessionStore().apply {
        current.value = Manager("m1", "gs01", "Nguyễn Văn Giám", Position.SS, "b0", "NPP01", "NPP Trung Tâm")
    }

    private val repository by lazy {
        InStoreRepositoryImpl(functions.service(InStoreService::class.java), uploader, photos, session)
    }

    private val lines = listOf(QtyLine("p1", "THUNG", 5), QtyLine("p2", "CHAI", 12))

    private fun JsonObject.items(name: String) = getValue(name).jsonArray.map { it.jsonObject }

    @Test
    fun `the outlet's products come with each unit's price and the last count`() = runTest {
        functions.reply(
            """
            {"customer_id":"c1","previous_count_date":"2026-12-01",
             "products":[{"id":"p1","code":"COLA","name":"Nước ngọt Cola","base_uom":"CHAI","category":"Nước giải khát",
                          "previous_base_qty":48,
                          "units":[{"uom_code":"THUNG","uom_name":"Thùng","conversion_rate":24,"price":180000,"counted_qty":2},
                                   {"uom_code":"CHAI","uom_name":"Chai","conversion_rate":1,"price":null}]}]}
            """,
        )

        val result = (repository.products("v9") as DataResult.Success).data

        val url = functions.request().url
        assertEquals("1", url.queryParameter("products"))
        assertEquals("v9", url.queryParameter("visit"))
        val cola = result.products.single()
        assertEquals(48, cola.previousBaseQty)
        assertEquals(24, cola.units[0].conversionRate)
        assertNull("a unit not sold at this outlet has no price", cola.units[1].price)
    }

    @Test
    fun `an order taken for the rep numbers its lines from one, in submit_order's keys`() = runTest {
        functions.reply("""{"id":"o1"}""")

        val result = repository.order("v9", lines, clientTotal = 1_140_000, note = "  Giao sáng mai  ")

        val id = (result as DataResult.Success).data
        val order = functions.request().json.also { assertEquals("order", it.field("action")) }.obj("order")
        assertEquals("the app's own id, so a retry is the same order", id, order.field("id"))
        assertEquals("v9", order.field("visit_id"))
        assertEquals(todayVn().toString(), order.field("order_date"))
        assertEquals("1140000", order.field("client_total_amount"))
        assertEquals("Giao sáng mai", order.field("note"))
        val sent = order.items("lines")
        assertEquals(listOf("1", "2"), sent.map { it.field("line_no") })
        assertEquals(listOf("THUNG", "CHAI"), sent.map { it.field("uom_code") })
    }

    @Test
    fun `a stock count is dated today and lists each counted line`() = runTest {
        functions.reply("""{"id":"sc1"}""")

        repository.countStock("v9", lines)

        val count = functions.request().json.obj("count")
        assertEquals(todayVn().toString(), count.field("count_date"))
        assertEquals(listOf("5", "12"), count.items("lines").map { it.field("qty") })
    }

    @Test
    fun `a preview lists only the gifts an order here would take, by programme and level`() = runTest {
        functions.reply(
            """
            {"total_discount":60000,
             "earned":[{"sequence_name":"Mua thùng tặng thùng","break_name":"Mức 5 thùng","is_default":true},
                       {"sequence_name":"Mua thùng tặng thùng","break_name":"Quà thay thế","is_default":false},
                       {"sequence_name":"Giảm trên tổng đơn","break_name":"","is_default":true}]}
            """,
        )

        val preview = (repository.preview("v9", lines) as DataResult.Success).data

        assertEquals("preview", functions.request().json.field("action"))
        assertEquals(60_000L, preview.totalDiscount)
        assertEquals(listOf("Mua thùng tặng thùng – Mức 5 thùng", "Giảm trên tổng đơn"), preview.earned)
    }

    @Test
    fun `a survey sends only the answers given, trimmed`() = runTest {
        functions.reply("""{"saved":1}""")

        repository.submitSurvey(
            "v9", "ks1",
            mapOf(
                Triple("p1", "cp1", "price") to "  15.000  ",
                Triple("p1", "cp1", "shelf") to "   ",
            ),
        )

        val survey = functions.request().json.obj("survey")
        assertEquals("ks1", survey.field("survey_id"))
        val answer = survey.items("answers").single()
        assertEquals("cp1", answer.field("competitor_product_id"))
        assertEquals("price", answer.field("criteria_id"))
        assertEquals("15.000", answer.field("content"))
    }

    // --- Writes with photos -----------------------------------------------------------

    private val banner = PosmPlaced(
        programId = "pr1", programCode = "POSM-Q4", itemId = "i1", itemCode = "KE3T", itemName = "Kệ 3 tầng",
        unitName = "Cái", placedQty = 2, countedQty = null, condition = null, remark = null, photoCount = 0,
    )

    private fun photosUpload() {
        coEvery { photos.compress(any()) } returns 90_000L
        coEvery { uploader.upload("m1", "v9", "/cache/k.jpg", any()) } returns "m1/v9/k.jpg"
        every { uploader.deleteLocal(any()) } just runs
    }

    @Test
    fun `a POSM check uploads its photo first, then names the item and its state`() = runTest {
        photosUpload()
        functions.reply("""{"id":"pc1"}""")

        val result = repository.checkPosm(
            PosmCheck(
                visitId = "v9",
                item = banner,
                countedQty = 1,
                condition = PosmCondition.REPAIRABLE,
                remark = " ",
                photoPaths = listOf("/cache/k.jpg"),
            ),
        )

        assertEquals(DataResult.Success(Unit), result)
        coVerifyOrder {
            uploader.upload("m1", "v9", "/cache/k.jpg", any())
            uploader.deleteLocal("/cache/k.jpg")
        }
        val check = functions.request().json.obj("check")
        assertEquals("i1", check.field("posm_item_id"))
        assertEquals("repairable", check.field("condition"))
        assertFalse("a blank remark is left out", "remark" in check)
        assertEquals("m1/v9/k.jpg", check.items("photos").single().field("storage_path"))
    }

    @Test
    fun `feedback refused by the database keeps its photos on the phone`() = runTest {
        photosUpload()
        functions.reply("""{"code":"P0001","message":"Ghi chú quá ngắn"}""", code = 409)

        val result = repository.submitFeedback("v9", topicId = null, note = "  Ok  ", photoPaths = listOf("/cache/k.jpg"))

        assertEquals(DataResult.Failure(AppError.Rule("server", "Ghi chú quá ngắn")), result)
        verify(exactly = 0) { uploader.deleteLocal(any()) }
        val feedback = functions.request().json.obj("feedback")
        assertEquals("Ok", feedback.field("note"))
        assertFalse("no topic picked, none sent", "topic_id" in feedback)
    }

    @Test
    fun `the feedback form keeps its rules and what was already filed`() = runTest {
        functions.reply(
            """
            {"topics":[{"id":"t1","name":"Giá"},{"id":"t2","name":"Giao hàng"}],"note_min_length":10,
             "photo_min":1,"photo_max":3,"filed":{"topic_id":"t2","note":"Giao trễ","photos":1}}
            """,
        )

        val form = (repository.feedbackForm("v9") as DataResult.Success).data

        assertEquals(listOf("t1" to "Giá", "t2" to "Giao hàng"), form.topics)
        assertEquals(10, form.noteMinLength)
        assertEquals(1, form.photoMin)
        assertTrue(form.filed != null)
        assertEquals("t2", form.filed!!.topicId)
    }
}
