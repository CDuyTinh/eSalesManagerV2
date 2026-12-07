package com.tinhcd.myesalesmanager.data

import com.tinhcd.myesalesmanager.data.di.NetworkModule
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.MediaType.Companion.toMediaType
import org.junit.rules.ExternalResource
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

/**
 * A stand-in for the Edge Functions, for testing a service and the repository
 * over it together: what request goes out, and what the app makes of the reply.
 *
 * Retrofit is built as NetworkModule builds it, with the app's own Json, so a
 * field the app would fail to decode fails here too. Replies are shaped after
 * what the functions return (the mgr_* database functions they pass through),
 * not after the DTOs, so a rename on either side shows up as a failing test.
 */
class FunctionServer : ExternalResource() {

    private lateinit var server: MockWebServer
    private lateinit var retrofit: Retrofit

    override fun before() {
        server = MockWebServer().apply { start() }
        retrofit = Retrofit.Builder()
            .baseUrl(server.url("/functions/v1/"))
            .addConverterFactory(NetworkModule.provideJson().asConverterFactory("application/json".toMediaType()))
            .build()
    }

    override fun after() = server.close()

    fun <T> service(type: Class<T>): T = retrofit.create(type)

    /** The next reply, in the order requests arrive. */
    fun reply(json: String, code: Int = 200) {
        server.enqueue(
            MockResponse.Builder()
                .code(code)
                .addHeader("Content-Type", "application/json")
                .body(json)
                .build(),
        )
    }

    /** Nothing answers any more: what a manager in a dead zone gets, an IOException. */
    fun goOffline() = server.close()

    fun request(): RecordedRequest = server.takeRequest()

    /** How many requests reached the server: zero for one the app refused to send. */
    val requestCount: Int get() = server.requestCount
}

/** The request body, as the JSON object the function reads. */
val RecordedRequest.json: JsonObject get() = Json.parseToJsonElement(body?.utf8().orEmpty()).jsonObject

/** A field of a request body as text: "customer", 2, false, or null when absent. */
fun JsonObject.field(name: String): String? = this[name]?.jsonPrimitive?.content

/** A nested object of a request body, such as the plan inside a work-plan action. */
fun JsonObject.obj(name: String): JsonObject = getValue(name).jsonObject
