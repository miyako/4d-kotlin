package io.github.miyako.fourd.reference

import java.util.concurrent.CountDownLatch

fun main() {
    val server = ReferenceFourDServer().start()
    println("4D reference/test server listening on http://127.0.0.1:${server.boundPort}")
    println("Login with admin/admin or test/test; guest catalog access is open.")
    Runtime.getRuntime().addShutdownHook(Thread { server.close() })
    CountDownLatch(1).await()
}
