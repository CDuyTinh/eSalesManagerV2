package com.tinhcd.myesalesmanager.data.repository

import com.tinhcd.myesalesmanager.data.FunctionServer
import com.tinhcd.myesalesmanager.data.field
import com.tinhcd.myesalesmanager.data.json
import com.tinhcd.myesalesmanager.data.obj
import com.tinhcd.myesalesmanager.data.remote.service.PrepareService
import com.tinhcd.myesalesmanager.domain.DataResult
import com.tinhcd.myesalesmanager.domain.model.CustomerEdit
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Outlets the team calls on, through mgr-customers. Editing one sends only
 * what changed, in the column names mgr_customer_update writes.
 */
class PrepareRepositoryTest {

    @get:Rule
    val functions = FunctionServer()

    private val repository by lazy { PrepareRepositoryImpl(functions.service(PrepareService::class.java)) }

    private val before = CustomerEdit(
        id = "c1", code = "KH001", name = "Tạp hóa Minh Anh", contactName = "Chị Minh Anh", phone = "0281234001",
        address = "45 Nguyễn Trãi", lat = 10.98, lng = 106.65, classId = "A", channelId = "GT", shopTypeId = "TH",
        classes = emptyList(), channels = emptyList(), shopTypes = emptyList(), history = emptyList(),
    )

    @Test
    fun `a rep's outlets are searched by what was typed, trimmed`() = runTest {
        functions.reply("""[{"id":"c1","code":"KH001","name":"Tạp hóa Minh Anh","routes":"T2-01, T5-01","edited_at":null}]""")

        val outlets = (repository.customers("s1", "  Minh  ") as DataResult.Success).data

        val url = functions.request().url
        assertEquals("s1", url.queryParameter("rep"))
        assertEquals("Minh", url.queryParameter("query"))
        assertEquals("T2-01, T5-01", outlets.single().routes)
    }

    @Test
    fun `an outlet's change history reads each field's old and new value as text`() = runTest {
        functions.reply(
            """
            {"id":"c1","code":"KH001","name":"Tạp hóa Minh Anh","lat":10.98,"lng":106.65,
             "options":{"classes":[{"id":"A","name":"Hạng A"}],"channels":[],"shop_types":[{"id":"TH","name":"Tạp hóa"}]},
             "history":[{"at":"2026-12-01T03:00:00Z","actor":"Nguyễn Văn Giám",
                         "changes":{"phone":{"old":"0281234000","new":"0281234001"},
                                    "lat":{"old":10.97,"new":10.98},
                                    "contact_name":{"old":null,"new":"Chị Minh Anh"}}}]}
            """,
        )

        val edit = (repository.customer("c1") as DataResult.Success).data

        assertEquals("c1", functions.request().url.queryParameter("id"))
        assertEquals("Hạng A", edit.classes.single().name)
        assertEquals("Tạp hóa", edit.shopTypes.single().name)
        val change = edit.history.single().fields
        assertEquals("0281234000" to "0281234001", change["phone"])
        assertEquals("10.97" to "10.98", change["lat"])
        assertEquals(null to "Chị Minh Anh", change["contact_name"])
    }

    @Test
    fun `an edit sends only the fields that changed, trimmed`() = runTest {
        functions.reply("""{"changed":2}""")

        val result = repository.updateCustomer(before, before.copy(name = "  Tạp hóa Minh Anh 2  ", channelId = "MT"))

        assertEquals(DataResult.Success(2), result)
        val request = functions.request().json
        assertEquals("c1", request.field("id"))
        val changes = request.obj("changes")
        assertEquals(setOf("name", "channel_id"), changes.keys)
        assertEquals("Tạp hóa Minh Anh 2", changes.field("name"))
    }

    @Test
    fun `a phone or contact cleared is sent as nothing, not as an empty string`() = runTest {
        functions.reply("""{"changed":1}""")

        repository.updateCustomer(before, before.copy(phone = "   "))

        val changes = functions.request().json.obj("changes")
        assertEquals(JsonNull, changes["phone"])
    }

    @Test
    fun `a moved pin sends latitude and longitude together, even if one is unchanged`() = runTest {
        functions.reply("""{"changed":2}""")

        repository.updateCustomer(before, before.copy(lat = 10.99))

        val changes = functions.request().json.obj("changes")
        assertEquals("10.99", changes.field("lat"))
        assertEquals("the server refuses half a position", "106.65", changes.field("lng"))
    }

    @Test
    fun `nothing changed, nothing sent`() = runTest {
        val result = repository.updateCustomer(before, before.copy(name = "  Tạp hóa Minh Anh  "))

        assertEquals(DataResult.Success(0), result)
        assertEquals(0, functions.requestCount)
    }

    @Test
    fun `the distributor's stock is read for the site asked for`() = runTest {
        functions.reply(
            """
            {"site_id":"st1","sites":[{"site_id":"st1","code":"KHO1","name":"Kho chính"}],
             "items":[{"product_code":"COLA","product_name":"Nước ngọt Cola","base_uom":"CHAI","qty_base":480}]}
            """,
        )

        val stock = (repository.stock("st1") as DataResult.Success).data

        assertEquals("st1", functions.request().url.queryParameter("site_id"))
        assertEquals(480L, stock.items.single().qtyBase)
        assertTrue(stock.sites.isNotEmpty())
    }

    @Test
    fun `no site picked asks for the default one`() = runTest {
        functions.reply("""{"sites":[],"items":[]}""")

        repository.stock(null)

        assertNull(functions.request().url.queryParameter("site_id"))
    }
}
