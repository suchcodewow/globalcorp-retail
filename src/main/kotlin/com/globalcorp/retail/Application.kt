package com.globalcorp.retail

import com.globalcorp.retail.api.retailApi
import com.globalcorp.retail.domain.Generator
import com.globalcorp.retail.domain.RetailService
import com.globalcorp.retail.storage.StorageSettings
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import org.slf4j.LoggerFactory

fun main() {
    val settings = StorageSettings.fromEnv(System.getenv())
    val service = RetailService(settings.createRepository(), Generator())
    val port = System.getenv("PORT")?.toIntOrNull() ?: 8080
    LoggerFactory.getLogger("globalcorp-retail").info("globalcorp-retail starting with {} storage on port {}", settings.mode.label, port)
    embeddedServer(Netty, port = port, host = "0.0.0.0") { retailApi(service, settings.mode.label) }.start(wait = true)
}
