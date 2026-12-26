package io.github.miyako.fourd.core

enum class FourDLogLevel {
    NONE,
    ERROR,
    WARNING,
    INFO,
    DEBUG,
    TRACE,
}

/** Injectable logging abstraction. */
interface FourDLogger {
    fun log(level: FourDLogLevel, message: String, throwable: Throwable? = null)
}

object NoOpFourDLogger : FourDLogger {
    override fun log(level: FourDLogLevel, message: String, throwable: Throwable?) = Unit
}

/** Simple logger that can be wired into an application's existing logging system. */
class DefaultFourDLogger(
    private val minimumLevel: FourDLogLevel = FourDLogLevel.INFO,
    private val sink: (FourDLogLevel, String, Throwable?) -> Unit = { level, message, error ->
        if (error == null) println("[$level] $message") else println("[$level] $message: $error")
    },
) : FourDLogger {
    override fun log(level: FourDLogLevel, message: String, throwable: Throwable?) {
        if (level != FourDLogLevel.NONE && level.ordinal >= minimumLevel.ordinal) {
            sink(level, FourDSanitizer.redact(message), throwable)
        }
    }
}

object FourDSanitizer {
    private val bearer = Regex("(?i)(Bearer\\s+)[A-Za-z0-9._~+/=-]+")
    private val secrets = listOf(
        Regex("(?i)(password|passwd|pwd|token|secret|authorization|cookie)([\"']?\\s*[:=]\\s*[\"']?)([^,\\s\"'}]+)"),
    )

    fun redact(value: String): String {
        var result = bearer.replace(value) { match -> match.groupValues[1] + "***" }
        for (regex in secrets) {
            result = regex.replace(result) { match ->
                val groups = match.groupValues
                if (groups.size >= 4) groups[1] + groups[2] + "***" else groups[1] + "***"
            }
        }
        return result
    }
}
