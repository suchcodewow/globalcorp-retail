package com.globalcorp.retail.api

import com.globalcorp.retail.domain.RetailJson
import com.globalcorp.retail.domain.RetailService
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.request.receiveText
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.RoutingCall
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private val ProblemJson = ContentType("application", "problem+json")

/** The HTTP API from the shared Globalcorp contract (globalcorp-heritage/docs/api-contracts.md). */
fun Application.retailApi(service: RetailService, storage: String) {
    install(ContentNegotiation) { json(RetailJson) }

    routing {
        get("/") {
            call.respond(buildJsonObject { put("service", "globalcorp-retail"); put("storage", storage) })
        }
        get("/health/live") { call.respond(health("Healthy")) }
        get("/health/ready") {
            if (blocking { service.ready() }) {
                call.respond(health("Healthy"))
            } else {
                call.respond(
                    HttpStatusCode.ServiceUnavailable,
                    health("Unhealthy", "Database unreachable or schema not applied (run the Liquibase changelog)."),
                )
            }
        }

        route("/api/v1") {
            get("/products") { call.respond(blocking { service.catalog() }) }

            route("/users/{username}") {
                get("/profile") {
                    val username = call.username() ?: return@get
                    call.respond(blocking { service.profile(username) })
                }
                get("/orders") {
                    val username = call.username() ?: return@get
                    call.respond(blocking { service.orders(username) })
                }
                get("/orders/{id}") {
                    val username = call.username() ?: return@get
                    val order = blocking { service.order(username, call.parameters["id"].orEmpty()) }
                    if (order != null) call.respond(order) else call.problem(HttpStatusCode.NotFound, "Order not found")
                }
                // Business failures are 200 with success: false, per the contract, including a
                // body that isn't JSON at all.
                post("/orders") {
                    val username = call.username() ?: return@post
                    val body = runCatching { RetailJson.parseToJsonElement(call.receiveText()) }.getOrNull()
                    call.respond(blocking { service.placeOrder(username, body) })
                }
            }
        }
    }
}

/** The validated, lower-cased username, or null after answering 400 problem+json. */
private suspend fun RoutingCall.username(): String? {
    RetailService.normalizeUsername(parameters["username"])?.let { return it }
    problem(HttpStatusCode.BadRequest, "Invalid username", "Usernames are 1-64 characters: letters, numbers and . _ @ -")
    return null
}

private suspend fun RoutingCall.problem(status: HttpStatusCode, title: String, detail: String? = null) {
    val body = buildJsonObject {
        put("type", "about:blank")
        put("title", title)
        put("status", status.value)
        detail?.let { put("detail", it) }
    }
    respondText(body.toString(), ProblemJson, status)
}

private fun health(status: String, detail: String? = null) = buildJsonObject {
    put("status", status)
    detail?.let { put("detail", it) }
}

/** JDBC is blocking, so keep it off Ktor's event-loop threads. */
private suspend fun <T> blocking(block: () -> T): T = withContext(Dispatchers.IO) { block() }
