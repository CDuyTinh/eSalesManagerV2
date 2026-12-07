package com.tinhcd.myesalesmanager.data.repository

import com.tinhcd.myesalesmanager.data.FunctionServer
import com.tinhcd.myesalesmanager.data.field
import com.tinhcd.myesalesmanager.data.json
import com.tinhcd.myesalesmanager.data.remote.service.TargetService
import com.tinhcd.myesalesmanager.domain.AppError
import com.tinhcd.myesalesmanager.domain.DataResult
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

/** A rep's monthly targets, through mgr-targets (mgr_targets and mgr_targets_save). */
class TargetRepositoryTest {

    @get:Rule
    val functions = FunctionServer()

    private val repository by lazy { TargetRepositoryImpl(functions.service(TargetService::class.java)) }

    private val december = LocalDate.of(2026, 12, 1)

    @Test
    fun `a month's sheet says whether it may still be changed, and which targets are unset`() = runTest {
        functions.reply(
            """
            {"month":"2026-12-01","can_edit":true,"revenue_target":120000000,"order_target":null,
             "categories":[{"id":"g1","code":"NGK","name":"Nước giải khát","target":50000000}],
             "products":[{"id":"p1","code":"COLA","name":"Nước ngọt Cola","target":null}]}
            """,
        )

        val sheet = (repository.sheet(december, "s1") as DataResult.Success).data

        val url = functions.request().url
        assertEquals("2026-12-01", url.queryParameter("month"))
        assertEquals("s1", url.queryParameter("salespersonId"))
        assertTrue(sheet.canEdit)
        assertEquals(120_000_000L, sheet.revenueTarget)
        assertNull(sheet.orderTarget)
        assertEquals(50_000_000L, sheet.categories.single().target)
        assertNull("a product with no target yet", sheet.products.single().target)
    }

    @Test
    fun `saving sends the month, the totals and a line per group and product`() = runTest {
        functions.reply("{}")

        repository.save(
            salespersonId = "s1", month = december, revenueTarget = 150_000_000, orderTarget = 130,
            categories = mapOf("g1" to 60_000_000L), products = mapOf("p1" to 12_000_000L),
        )

        val body = functions.request().json
        assertEquals("s1", body.field("salesperson_id"))
        assertEquals("2026-12-01", body.field("month"))
        assertEquals("150000000", body.field("revenue_target"))
        assertEquals("130", body.field("order_target"))
        val category = body.getValue("categories").jsonArray.single().jsonObject
        assertEquals("g1", category.field("id"))
        assertEquals("60000000", category.field("target"))
    }

    @Test
    fun `a total cleared is left out, which the database reads as no target`() = runTest {
        // mgr_targets_save reads payload ->> 'revenue_target': absent and null are
        // the same NULL there, so leaving it out clears it.
        functions.reply("{}")

        repository.save("s1", december, revenueTarget = null, orderTarget = null, categories = emptyMap(), products = emptyMap())

        val body = functions.request().json
        assertFalse("revenue_target" in body)
        assertTrue(body.getValue("products").jsonArray.isEmpty())
    }

    @Test
    fun `a month already closed comes back as the database's sentence`() = runTest {
        functions.reply("""{"code":"P0001","message":"Tháng 11 đã khoá chỉ tiêu"}""", code = 409)

        val result = repository.save("s1", december.minusMonths(1), 1, 1, emptyMap(), emptyMap())

        assertEquals(DataResult.Failure(AppError.Rule("server", "Tháng 11 đã khoá chỉ tiêu")), result)
    }
}
