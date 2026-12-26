package io.github.miyako.fourd.offline

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import io.github.miyako.fourd.offline.db.FourDOfflineDatabase

actual fun createOfflineSqlDriver(path: String?): SqlDriver =
    NativeSqliteDriver(FourDOfflineDatabase.Schema, path ?: "fourd-offline.db")
