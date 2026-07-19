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
import androidx.sqlite.db.SupportSQLiteDatabase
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
    entities = [ProductEntity::class, SaleEntity::class, SaleItemEntity::class],
    version = 2,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun storeDao(): StoreDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Acelera la consulta diaria sin modificar ni eliminar una sola fila.
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_sales_createdAt` " +
                        "ON `sales` (`createdAt`)",
                )
            }
        }
    }
}
