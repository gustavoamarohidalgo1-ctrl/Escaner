package com.gustavo.escaner

import android.app.Application
import androidx.room.Room
import com.gustavo.escaner.data.AppDatabase
import com.gustavo.escaner.data.StoreRepository

class EscanerApplication : Application() {
    private val database: AppDatabase by lazy {
        // Una sola instancia por proceso; nunca se permite recrear la base destructivamente.
        Room.databaseBuilder(
            applicationContext,
            AppDatabase::class.java,
            "escaner_ventas.db",
        )
            .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3)
            .build()
    }

    val storeRepository: StoreRepository by lazy { StoreRepository(database) }
}
