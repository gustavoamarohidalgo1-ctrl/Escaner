package com.gustavo.escaner.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.gustavo.escaner.data.RememberedProductEntity
import com.gustavo.escaner.data.SaleWithItems
import com.gustavo.escaner.data.StoreRepository
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.reflect.KClass
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal data class DayBounds(
    val date: LocalDate,
    val startInclusive: Long,
    val endExclusive: Long,
)

data class DailySalesState(
    val date: LocalDate,
    val sales: List<SaleWithItems>,
)

internal fun dayBoundsAt(instantMillis: Long, zone: ZoneId): DayBounds {
    val date = Instant.ofEpochMilli(instantMillis).atZone(zone).toLocalDate()
    return DayBounds(
        date = date,
        startInclusive = date.atStartOfDay(zone).toInstant().toEpochMilli(),
        endExclusive = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
    )
}

@OptIn(ExperimentalCoroutinesApi::class)
class StoreViewModel(
    private val repository: StoreRepository,
    private val currentTimeMillis: () -> Long = System::currentTimeMillis,
    private val currentZoneId: () -> ZoneId = ZoneId::systemDefault,
    private val maximumDayRefreshDelayMillis: Long = Long.MAX_VALUE,
) : ViewModel() {
    private val eventEnqueueLock = Any()

    private val _manualSaleEntryOpen = MutableStateFlow(false)
    val manualSaleEntryOpen: StateFlow<Boolean> = _manualSaleEntryOpen.asStateFlow()

    private val _isSavingManualSale = MutableStateFlow(false)
    val isSavingManualSale: StateFlow<Boolean> = _isSavingManualSale.asStateFlow()

    private val _deletingSaleId = MutableStateFlow<Long?>(null)
    val deletingSaleId: StateFlow<Long?> = _deletingSaleId.asStateFlow()

    private val messageChannel = Channel<String>(Channel.BUFFERED)
    val messages = messageChannel.receiveAsFlow()

    private val dayBounds = MutableStateFlow(currentDayBounds())

    // Catálogo persistente: se mantiene en memoria mientras haya suscriptores, así el
    // autocompletado de precio no toca la base de datos en cada tecla.
    val rememberedProducts: StateFlow<List<RememberedProductEntity>> =
        repository.observeRememberedProducts()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(
                    stopTimeoutMillis = 5_000,
                    replayExpirationMillis = 0,
                ),
                initialValue = emptyList(),
            )

    val dailySummary: StateFlow<DailySalesState> = dayBounds
        .flatMapLatest { bounds ->
            repository.observeSalesBetween(bounds.startInclusive, bounds.endExclusive)
                .map { sales -> DailySalesState(date = bounds.date, sales = sales) }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(
                stopTimeoutMillis = 5_000,
                replayExpirationMillis = 0,
            ),
            initialValue = DailySalesState(
                date = dayBounds.value.date,
                sales = emptyList(),
            ),
        )

    init {
        require(maximumDayRefreshDelayMillis > 0)

        viewModelScope.launch {
            while (isActive) {
                refreshDay()
                val millisUntilNextDay =
                    (dayBounds.value.endExclusive - currentTimeMillis()).coerceAtLeast(1L)
                delay(minOf(millisUntilNextDay + 50L, maximumDayRefreshDelayMillis))
            }
        }
    }

    fun openManualSaleEntry() {
        synchronized(eventEnqueueLock) {
            if (
                _manualSaleEntryOpen.value ||
                _isSavingManualSale.value ||
                _deletingSaleId.value != null
            ) return

            _manualSaleEntryOpen.value = true
        }
    }

    fun cancelManualSaleEntry() {
        synchronized(eventEnqueueLock) {
            if (_isSavingManualSale.value) return
            _manualSaleEntryOpen.value = false
        }
    }

    fun saveManualSale(name: String, priceCents: Long) {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) {
            messageChannel.trySend("Ingresa el nombre del producto")
            return
        }
        if (priceCents <= 0) {
            messageChannel.trySend("Ingresa un precio mayor que cero")
            return
        }

        synchronized(eventEnqueueLock) {
            if (
                !_manualSaleEntryOpen.value ||
                _isSavingManualSale.value ||
                _deletingSaleId.value != null
            ) return

            _isSavingManualSale.value = true
        }

        viewModelScope.launch {
            var saved = false
            try {
                repository.saveManualSale(
                    productName = cleanName,
                    priceCents = priceCents,
                )
                saved = true
                _manualSaleEntryOpen.value = false
                messageChannel.send("Venta manual guardada correctamente")
                refreshDay()
            } catch (error: Exception) {
                error.rethrowIfCancellation()
                messageChannel.send("No se pudo guardar la venta; inténtalo otra vez")
            } finally {
                _isSavingManualSale.value = false
                if (!saved) _manualSaleEntryOpen.value = true
            }
        }
    }

    fun deleteSale(saleId: Long) {
        if (saleId <= 0) {
            messageChannel.trySend("No se pudo eliminar la venta; la venta no es válida")
            return
        }

        synchronized(eventEnqueueLock) {
            if (
                _deletingSaleId.value != null ||
                _manualSaleEntryOpen.value ||
                _isSavingManualSale.value
            ) return

            _deletingSaleId.value = saleId
        }

        viewModelScope.launch {
            try {
                repository.deleteSale(saleId)
                messageChannel.send("Venta eliminada correctamente")
                refreshDay()
            } catch (error: Exception) {
                error.rethrowIfCancellation()
                messageChannel.send("No se pudo eliminar la venta; no se borró ningún dato")
            } finally {
                _deletingSaleId.value = null
            }
        }
    }

    fun refreshDay() {
        val newBounds = currentDayBounds()
        if (dayBounds.value != newBounds) {
            dayBounds.value = newBounds
        }
    }

    fun updateRememberedProduct(
        currentNormalizedName: String,
        newName: String,
        newPriceCents: Long,
    ) {
        val cleanName = newName.trim()
        if (cleanName.isEmpty()) {
            messageChannel.trySend("Ingresa el nombre del producto")
            return
        }
        if (newPriceCents <= 0) {
            messageChannel.trySend("Ingresa un precio mayor que cero")
            return
        }

        viewModelScope.launch {
            try {
                repository.updateRememberedProduct(
                    currentNormalizedName = currentNormalizedName,
                    newName = cleanName,
                    newPriceCents = newPriceCents,
                )
                messageChannel.send("Producto actualizado correctamente")
            } catch (error: Exception) {
                error.rethrowIfCancellation()
                messageChannel.send("No se pudo actualizar el producto; inténtalo otra vez")
            }
        }
    }

    suspend fun loadCurrentDailySales(): DailySalesState {
        val bounds = currentDayBounds()
        return DailySalesState(
            date = bounds.date,
            sales = repository.getSalesBetween(
                startInclusive = bounds.startInclusive,
                endExclusive = bounds.endExclusive,
            ),
        )
    }

    companion object {
        fun factory(repository: StoreRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                // Firma KMP de lifecycle (KClass + CreationExtras); en Android era create(Class<T>).
                override fun <T : ViewModel> create(
                    modelClass: KClass<T>,
                    extras: CreationExtras,
                ): T {
                    require(modelClass.java.isAssignableFrom(StoreViewModel::class.java))
                    return StoreViewModel(repository) as T
                }
            }
    }

    private fun currentDayBounds(): DayBounds = dayBoundsAt(
        instantMillis = currentTimeMillis(),
        zone = currentZoneId(),
    )
}

private fun Exception.rethrowIfCancellation() {
    if (this is CancellationException) throw this
}
