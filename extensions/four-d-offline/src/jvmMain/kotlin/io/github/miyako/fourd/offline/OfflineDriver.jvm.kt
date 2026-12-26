package io.github.miyako.fourd.offline

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.github.miyako.fourd.offline.db.FourDOfflineDatabase

actual fun createOfflineSqlDriver(path: String?): SqlDriver {
    val driver = if (path == null) {
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
    } else {
        JdbcSqliteDriver("jdbc:sqlite:$path")
    }
    FourDOfflineDatabase.Schema.create(driver)
    return driver
}
