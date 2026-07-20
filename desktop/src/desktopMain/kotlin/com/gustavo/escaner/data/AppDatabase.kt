package com.gustavo.escaner.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Relation
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.compose.runtime.Immutable
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import java.util.Locale
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "products")
data class ProductEntity(
    @PrimaryKey val barcode: String,
    val name: String,
    val priceCents: Long,
)

@Entity(
    tableName = "sales",
    indices = [Index("createdAt")],
)
data class SaleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val createdAt: Long,
    val totalCents: Long,
)

@Entity(
    tableName = "sale_items",
    foreignKeys = [
        ForeignKey(
            entity = SaleEntity::class,
            parentColumns = ["id"],
            childColumns = ["saleId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("saleId")],
)
data class SaleItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val saleId: Long,
    val barcode: String,
    val productName: String,
    val unitPriceCents: Long,
    val quantity: Int,
)

/**
 * Catálogo persistente de productos vendidos manualmente. La clave es el nombre
 * normalizado para que "Inca Kola", "INCA KOLA" o " inca  kola " sean el mismo
 * producto. No se reinicia con el día: sobrevive mientras exista la base de datos.
 */
@Entity(tableName = "remembered_products")
data class RememberedProductEntity(
    @PrimaryKey val normalizedName: String,
    val displayName: String,
    val priceCents: Long,
)

private val RememberedProductNameWhitespace = "\\s+".toRegex()

/** Clave de comparación: recorta espacios, colapsa repetidos e ignora mayúsculas. */
internal fun rememberedProductKey(rawName: String): String =
    rawName.trim().replace(RememberedProductNameWhitespace, " ").lowercase(Locale.ROOT)

@Immutable
data class SaleWithItems(
    @Embedded val sale: SaleEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "saleId",
    )
    val items: List<SaleItemEntity>,
)

@Dao
interface StoreDao {
    @Query("SELECT * FROM products")
    suspend fun getAllProducts(): List<ProductEntity>

    @Query("SELECT * FROM products ORDER BY name COLLATE NOCASE ASC, barcode ASC")
    fun observeProducts(): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products WHERE barcode = :barcode LIMIT 1")
    suspend fun findProduct(barcode: String): ProductEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertProduct(product: ProductEntity)

    @Query(
        """
        UPDATE products
        SET name = :name, priceCents = :priceCents
        WHERE barcode = :barcode
        """,
    )
    suspend fun updateProduct(
        barcode: String,
        name: String,
        priceCents: Long,
    ): Int

    @Query("DELETE FROM products WHERE barcode = :barcode")
    suspend fun deleteProduct(barcode: String): Int

    @Query(
        """
        SELECT * FROM remembered_products
        ORDER BY displayName COLLATE NOCASE ASC, normalizedName ASC
        """,
    )
    fun observeRememberedProducts(): Flow<List<RememberedProductEntity>>

    @Query("SELECT * FROM remembered_products WHERE normalizedName = :normalizedName LIMIT 1")
    suspend fun findRememberedProduct(normalizedName: String): RememberedProductEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRememberedProduct(product: RememberedProductEntity)

    @Query(
        """
        UPDATE remembered_products
        SET priceCents = :priceCents
        WHERE normalizedName = :normalizedName
        """,
    )
    suspend fun updateRememberedProductPrice(normalizedName: String, priceCents: Long): Int

    @Query("DELETE FROM remembered_products WHERE normalizedName = :normalizedName")
    suspend fun deleteRememberedProduct(normalizedName: String): Int

    @Insert
    suspend fun insertSale(sale: SaleEntity): Long

    @Insert
    suspend fun insertSaleItems(items: List<SaleItemEntity>)

    @Query("DELETE FROM sales WHERE id = :saleId")
    suspend fun deleteSale(saleId: Long): Int

    @Transaction
    @Query(
        """
        SELECT * FROM sales
        WHERE createdAt >= :startInclusive AND createdAt < :endExclusive
        ORDER BY createdAt DESC
        """,
    )
    fun observeSalesBetween(
        startInclusive: Long,
        endExclusive: Long,
    ): Flow<List<SaleWithItems>>

    @Transaction
    @Query(
        """
        SELECT * FROM sales
        WHERE createdAt >= :startInclusive AND createdAt < :endExclusive
        ORDER BY createdAt DESC
        """,
    )
    suspend fun getSalesBetween(
        startInclusive: Long,
        endExclusive: Long,
    ): List<SaleWithItems>
}

@Database(
    entities = [
        ProductEntity::class,
        SaleEntity::class,
        SaleItemEntity::class,
        RememberedProductEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun storeDao(): StoreDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(connection: SQLiteConnection) {
                // Acelera la consulta diaria sin modificar ni eliminar una sola fila.
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_sales_createdAt` " +
                        "ON `sales` (`createdAt`)",
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(connection: SQLiteConnection) {
                // Crea el catálogo persistente de productos recordados; no toca ninguna fila.
                connection.execSQL(
                    "CREATE TABLE IF NOT EXISTS `remembered_products` " +
                        "(`normalizedName` TEXT NOT NULL, `displayName` TEXT NOT NULL, " +
                        "`priceCents` INTEGER NOT NULL, PRIMARY KEY(`normalizedName`))",
                )
                // Siembra el catálogo con lo ya vendido: para cada nombre distinto queda
                // el precio de su venta más reciente. Las ventas no se modifican en
                // absoluto, solo se leen. (LOWER de SQLite pliega solo ASCII; si un
                // nombre tenía mayúsculas con tilde, la primera venta nueva de ese
                // producto termina de normalizarlo.)
                connection.execSQL(
                    "INSERT INTO remembered_products " +
                        "(normalizedName, displayName, priceCents) " +
                        "SELECT LOWER(TRIM(si.productName)), TRIM(si.productName), " +
                        "si.unitPriceCents " +
                        "FROM sale_items si " +
                        "JOIN sales s ON s.id = si.saleId " +
                        "WHERE si.id = (" +
                        "SELECT si2.id FROM sale_items si2 " +
                        "JOIN sales s2 ON s2.id = si2.saleId " +
                        "WHERE LOWER(TRIM(si2.productName)) = LOWER(TRIM(si.productName)) " +
                        "ORDER BY s2.createdAt DESC, si2.id DESC LIMIT 1" +
                        ")",
                )
            }
        }
    }
}
