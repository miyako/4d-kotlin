package io.github.miyako.fourd.offline

import app.cash.sqldelight.db.SqlDriver

/** Creates a platform SQLite driver. A null path selects an in-memory database. */
expect fun createOfflineSqlDriver(path: String? = null): SqlDriver

fun createFourDOfflineStore(path: String? = null): FourDOfflineStore =
    SqlDelightFourDOfflineStore(createOfflineSqlDriver(path))
