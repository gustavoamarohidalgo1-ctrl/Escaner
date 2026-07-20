package com.gustavo.escaner

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gustavo.escaner.data.AppDatabase
import com.gustavo.escaner.data.StoreRepository
import com.gustavo.escaner.data.rememberedProductKey
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RememberedProductsTest {
    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var repository: StoreRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        repository = StoreRepository(database)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun manualSale_remembersFirstDisplayNameAndLatestPrice() = runBlocking {
        repository.saveManualSale(productName = "Inca Kola 500ml", priceCents = 350)
        repository.saveManualSale(productName = "  inca   kola 500ml ", priceCents = 400)

        val products = repository.observeRememberedProducts().first()
        assertEquals(1, products.size)
        assertEquals("Inca Kola 500ml", products.single().displayName)
        assertEquals(rememberedProductKey("Inca Kola 500ml"), products.single().normalizedName)
        assertEquals(400L, products.single().priceCents)
    }

    @Test
    fun rememberedCatalogIsSortedCaseInsensitively() = runBlocking {
        repository.saveManualSale(productName = "zanahoria", priceCents = 100)
        repository.saveManualSale(productName = "Agua", priceCents = 200)
        repository.saveManualSale(productName = "Pan", priceCents = 150)

        assertEquals(
            listOf("Agua", "Pan", "zanahoria"),
            repository.observeRememberedProducts().first().map { it.displayName },
        )
    }

    @Test
    fun updateRememberedProduct_renamesAndReprices() = runBlocking {
        repository.saveManualSale(productName = "Pan", priceCents = 100)
        val original = repository.observeRememberedProducts().first().single()

        repository.updateRememberedProduct(
            currentNormalizedName = original.normalizedName,
            newName = "Pan francés",
            newPriceCents = 150,
        )

        val updated = repository.observeRememberedProducts().first().single()
        assertEquals("Pan francés", updated.displayName)
        assertEquals(rememberedProductKey("Pan francés"), updated.normalizedName)
        assertEquals(150L, updated.priceCents)
    }

    @Test
    fun updateRememberedProduct_toExistingName_mergesIntoSingleEntry() = runBlocking {
        repository.saveManualSale(productName = "Gaseosa", priceCents = 300)
        repository.saveManualSale(productName = "Gaseosa grande", priceCents = 500)
        val small = repository.observeRememberedProducts().first()
            .single { it.displayName == "Gaseosa" }

        repository.updateRememberedProduct(
            currentNormalizedName = small.normalizedName,
            newName = "gaseosa GRANDE",
            newPriceCents = 550,
        )

        val products = repository.observeRememberedProducts().first()
        assertEquals(1, products.size)
        assertEquals(rememberedProductKey("Gaseosa grande"), products.single().normalizedName)
        assertEquals(550L, products.single().priceCents)
    }

    @Test
    fun failedManualSale_doesNotRememberProduct() = runBlocking {
        database.openHelper.writableDatabase.execSQL(
            """
            CREATE TRIGGER reject_manual_sale
            BEFORE INSERT ON sale_items
            BEGIN
                SELECT RAISE(ABORT, 'forced manual sale failure');
            END
            """.trimIndent(),
        )

        runCatching {
            repository.saveManualSale(productName = "No debe recordarse", priceCents = 500)
        }

        assertTrue(repository.observeRememberedProducts().first().isEmpty())
    }

    @Test
    fun migration_2_to_3_preservesSalesAndSeedsRememberedCatalog() = runBlocking {
        database.close()
        val databaseName = "migration-2-3-${UUID.randomUUID()}.db"
        try {
            createVersion2Database(databaseName)

            val migratedDatabase = Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                databaseName,
            )
                .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3)
                .build()
            val migratedRepository = StoreRepository(migratedDatabase)
            try {
                val sales = migratedRepository.observeSalesBetween(0, Long.MAX_VALUE).first()
                assertEquals(1, sales.size)
                assertEquals(275L, sales.single().sale.totalCents)
                assertEquals("Producto anterior", sales.single().items.single().productName)

                // La migración siembra el catálogo con lo vendido antes de actualizar.
                val remembered = migratedRepository.observeRememberedProducts().first()
                assertEquals(1, remembered.size)
                assertEquals("Producto anterior", remembered.single().displayName)
                assertEquals(275L, remembered.single().priceCents)

                migratedRepository.saveManualSale(productName = "Producto nuevo", priceCents = 500)
                assertEquals(
                    listOf("Producto anterior", "Producto nuevo"),
                    migratedRepository.observeRememberedProducts().first()
                        .map { it.displayName },
                )
            } finally {
                migratedDatabase.close()
            }
        } finally {
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun migration_2_to_3_keepsLatestPricePerProduct() = runBlocking {
        database.close()
        val databaseName = "migration-2-3-prices-${UUID.randomUUID()}.db"
        try {
            createVersion2DatabaseWithRepeatedProducts(databaseName)

            val migratedDatabase = Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                databaseName,
            )
                .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3)
                .build()
            val migratedRepository = StoreRepository(migratedDatabase)
            try {
                val sales = migratedRepository.observeSalesBetween(0, Long.MAX_VALUE).first()
                assertEquals(3, sales.size)

                val remembered = migratedRepository.observeRememberedProducts().first()
                assertEquals(2, remembered.size)
                assertEquals("coca", remembered[0].displayName)
                assertEquals(350L, remembered[0].priceCents)
                assertEquals("Pan", remembered[1].displayName)
                assertEquals(100L, remembered[1].priceCents)
            } finally {
                migratedDatabase.close()
            }
        } finally {
            context.deleteDatabase(databaseName)
        }
    }

    private fun createVersion2Database(databaseName: String) {
        val legacy = context.openOrCreateDatabase(databaseName, Context.MODE_PRIVATE, null)
        legacy.execSQL(
            "CREATE TABLE products (barcode TEXT NOT NULL, name TEXT NOT NULL, " +
                "priceCents INTEGER NOT NULL, PRIMARY KEY(barcode))",
        )
        legacy.execSQL(
            "CREATE TABLE sales (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "createdAt INTEGER NOT NULL, totalCents INTEGER NOT NULL)",
        )
        legacy.execSQL("CREATE INDEX index_sales_createdAt ON sales (createdAt)")
        legacy.execSQL(
            "CREATE TABLE sale_items (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "saleId INTEGER NOT NULL, barcode TEXT NOT NULL, productName TEXT NOT NULL, " +
                "unitPriceCents INTEGER NOT NULL, quantity INTEGER NOT NULL, " +
                "FOREIGN KEY(saleId) REFERENCES sales(id) ON UPDATE NO ACTION ON DELETE CASCADE)",
        )
        legacy.execSQL("CREATE INDEX index_sale_items_saleId ON sale_items (saleId)")
        legacy.execSQL("CREATE TABLE room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)")
        legacy.execSQL(
            "INSERT INTO room_master_table (id, identity_hash) VALUES(42, ?)",
            arrayOf<Any>(VERSION_2_IDENTITY_HASH),
        )
        legacy.execSQL(
            "INSERT INTO sales (id, createdAt, totalCents) VALUES(1, 5000, 275)",
        )
        legacy.execSQL(
            "INSERT INTO sale_items " +
                "(saleId, barcode, productName, unitPriceCents, quantity) " +
                "VALUES(1, '', 'Producto anterior', 275, 1)",
        )
        legacy.version = 2
        legacy.close()
    }

    private fun createVersion2DatabaseWithRepeatedProducts(databaseName: String) {
        val legacy = context.openOrCreateDatabase(databaseName, Context.MODE_PRIVATE, null)
        legacy.execSQL(
            "CREATE TABLE products (barcode TEXT NOT NULL, name TEXT NOT NULL, " +
                "priceCents INTEGER NOT NULL, PRIMARY KEY(barcode))",
        )
        legacy.execSQL(
            "CREATE TABLE sales (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "createdAt INTEGER NOT NULL, totalCents INTEGER NOT NULL)",
        )
        legacy.execSQL("CREATE INDEX index_sales_createdAt ON sales (createdAt)")
        legacy.execSQL(
            "CREATE TABLE sale_items (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "saleId INTEGER NOT NULL, barcode TEXT NOT NULL, productName TEXT NOT NULL, " +
                "unitPriceCents INTEGER NOT NULL, quantity INTEGER NOT NULL, " +
                "FOREIGN KEY(saleId) REFERENCES sales(id) ON UPDATE NO ACTION ON DELETE CASCADE)",
        )
        legacy.execSQL("CREATE INDEX index_sale_items_saleId ON sale_items (saleId)")
        legacy.execSQL("CREATE TABLE room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)")
        legacy.execSQL(
            "INSERT INTO room_master_table (id, identity_hash) VALUES(42, ?)",
            arrayOf<Any>(VERSION_2_IDENTITY_HASH),
        )
        legacy.execSQL("INSERT INTO sales (id, createdAt, totalCents) VALUES(1, 1000, 300)")
        legacy.execSQL("INSERT INTO sales (id, createdAt, totalCents) VALUES(2, 2000, 350)")
        legacy.execSQL("INSERT INTO sales (id, createdAt, totalCents) VALUES(3, 3000, 100)")
        legacy.execSQL(
            "INSERT INTO sale_items (saleId, barcode, productName, unitPriceCents, quantity) " +
                "VALUES(1, '', 'Coca', 300, 1)",
        )
        legacy.execSQL(
            "INSERT INTO sale_items (saleId, barcode, productName, unitPriceCents, quantity) " +
                "VALUES(2, '', 'coca', 350, 1)",
        )
        legacy.execSQL(
            "INSERT INTO sale_items (saleId, barcode, productName, unitPriceCents, quantity) " +
                "VALUES(3, '', 'Pan', 100, 1)",
        )
        legacy.version = 2
        legacy.close()
    }

    private companion object {
        // Hash de identidad publicado en app/schemas/.../2.json.
        const val VERSION_2_IDENTITY_HASH = "7c409c2b304faaa253931002c6a8009f"
    }
}
