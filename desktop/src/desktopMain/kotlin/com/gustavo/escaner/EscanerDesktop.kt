package com.gustavo.escaner

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.gustavo.escaner.data.AppDatabase
import com.gustavo.escaner.data.StoreRepository
import java.io.File
import kotlinx.coroutines.Dispatchers

/**
 * Equivalente de escritorio de EscanerApplication: no existe Application en JVM,
 * así que el contenedor es un singleton perezoso que construye Room una sola vez.
 */
object EscanerDesktop {
    /** Directorio de datos de la app: ~/Library/Application Support/EscanerDeVentas. */
    val appDataDir: File = File(
        System.getProperty("user.home"),
        "Library/Application Support/EscanerDeVentas",
    )

    /** Mismo nombre de archivo que en Android: una base copiada del teléfono abre igual. */
    private val databaseFile = File(appDataDir, "escaner_ventas.db")

    /** Reportes PDF listos para revelarse en el Finder; se limpian en cada generación. */
    val shareDir = File(appDataDir, "share")

    private val database: AppDatabase by lazy {
        // Una sola instancia por proceso; nunca se permite recrear la base destructivamente.
        appDataDir.mkdirs()
        Room.databaseBuilder<AppDatabase>(databaseFile.absolutePath)
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(Dispatchers.IO)
            .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3)
            .build()
    }

    val storeRepository: StoreRepository by lazy { StoreRepository(database) }
}
