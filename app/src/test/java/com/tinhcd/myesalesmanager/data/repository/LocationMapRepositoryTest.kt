package com.tinhcd.myesalesmanager.data.repository

import com.tinhcd.myesalesmanager.data.FunctionServer
import com.tinhcd.myesalesmanager.data.remote.service.LocationMapService
import com.tinhcd.myesalesmanager.domain.DataResult
import com.tinhcd.myesalesmanager.domain.model.RepDay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * The staff map, through mgr-location-map (the mgr_location_map database
 * function's keys): each rep's path and calls, and which fixes the rep's
 * phone said came from a mock location app.
 */
class LocationMapRepositoryTest {

    @get:Rule
    val functions = FunctionServer()

    private val repository by lazy { LocationMapRepository(functions.service(LocationMapService::class.java)) }

    private suspend fun day(): RepDay =
        (repository.day("2026-12-08", "s1") as DataResult.Success).data.single()

    @Test
    fun `a rep's day comes with its path and calls`() = runTest {
        functions.reply(
            """
            {"date":"2026-12-08","reps":[{"rep":{"id":"s1","code":"nvbh01","name":"Trần Văn Nam"},"position":"sr",
              "clock_in":"2026-12-08T01:02:00+00:00","clock_in_mock":false,"clock_out":null,
              "path":[[10.77,106.70,"2026-12-08T01:10:00+00:00"],[10.78,106.71,"2026-12-08T01:20:00+00:00"]],
              "visits":[{"customer_code":"KH001","customer_name":"Tạp hóa Hoa","lat":10.78,"lng":106.71,
                         "check_in_at":"2026-12-08T02:00:00+00:00","check_out_at":null,"status":"in_progress",
                         "distance_m":12.5,"mock":false}]}]}
            """,
        )

        val day = day()

        val url = functions.request().url
        assertEquals("2026-12-08", url.queryParameter("date"))
        assertEquals("s1", url.queryParameter("salespersonId"))
        assertEquals(2, day.path.size)
        assertEquals("KH001", day.visits.single().customerCode)
        assertEquals(0, day.mockCount)
    }

    @Test
    fun `fixes the phone said were mocked are flagged, the clock-in and each call`() = runTest {
        functions.reply(
            """
            {"date":"2026-12-08","reps":[{"rep":{"id":"s1","code":"nvbh01","name":"Trần Văn Nam"},"position":"sr",
              "clock_in":"2026-12-08T01:02:00+00:00","clock_in_mock":true,"path":[],
              "visits":[{"customer_code":"KH001","customer_name":"Tạp hóa Hoa","check_in_at":"2026-12-08T02:00:00+00:00","mock":true},
                        {"customer_code":"KH002","customer_name":"Quán Cô Tư","check_in_at":"2026-12-08T03:00:00+00:00","mock":false}]}]}
            """,
        )

        val day = day()

        assertTrue(day.clockInMock)
        assertEquals(listOf(true, false), day.visits.map { it.mock })
        assertEquals(2, day.mockCount)
    }

    @Test
    fun `a reply from before the flags reads as nothing mocked`() = runTest {
        functions.reply(
            """
            {"date":"2026-12-08","reps":[{"rep":{"id":"s1","code":"nvbh01","name":"Trần Văn Nam"},"position":"sr",
              "clock_in":"2026-12-08T01:02:00+00:00","path":[],
              "visits":[{"customer_code":"KH001","customer_name":"Tạp hóa Hoa","check_in_at":"2026-12-08T02:00:00+00:00"}]}]}
            """,
        )

        val day = day()

        assertFalse(day.clockInMock)
        assertFalse(day.visits.single().mock)
    }
}
