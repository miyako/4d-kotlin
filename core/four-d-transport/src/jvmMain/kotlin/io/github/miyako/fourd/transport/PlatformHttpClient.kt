package io.github.miyako.fourd.transport

import io.github.miyako.fourd.core.FourDHttpConfig
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout

actual fun createPlatformHttpClient(config: FourDHttpConfig): HttpClient = HttpClient(CIO) {
    expectSuccess = false
    followRedirects = config.followRedirects
    install(HttpTimeout) {
        connectTimeoutMillis = config.connectTimeoutMillis
        requestTimeoutMillis = config.requestTimeoutMillis
        socketTimeoutMillis = config.requestTimeoutMillis
    }
}
