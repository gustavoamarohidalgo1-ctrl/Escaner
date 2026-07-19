package com.gustavo.escaner.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gustavo.escaner.data.SaleWithItems
import com.gustavo.escaner.share.writeDailySalesPdf
import com.gustavo.escaner.util.formatMoney
import com.gustavo.escaner.util.parsePriceToCents
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val PeruvianLocale by lazy(LazyThreadSafetyMode.NONE) {
    Locale.forLanguageTag("es-PE")
}
private val DailyDateFormatter by lazy(LazyThreadSafetyMode.NONE) {
    DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", PeruvianLocale)
}
private val SaleTimeFormatter by lazy(LazyThreadSafetyMode.NONE) {
    DateTimeFormatter.ofPattern("h:mm a", PeruvianLocale)
}

@Composable
fun StoreApp(viewModel: StoreViewModel) {
    val snackbarHostState = remember { SnackbarHostState() }
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refreshDay()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    DailySummaryScreen(
        viewModel = viewModel,
        snackbarHostState = snackbarHostState,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DailySummaryScreen(
    viewModel: StoreViewModel,
    snackbarHostState: SnackbarHostState,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val dailySummary by viewModel.dailySummary.collectAsStateWithLifecycle()
    val manualSaleEntryOpen by viewModel.manualSaleEntryOpen.collectAsStateWithLifecycle()
    val isSavingManualSale by viewModel.isSavingManualSale.collectAsStateWithLifecycle()
    val deletingSaleId by viewModel.deletingSaleId.collectAsStateWithLifecycle()
    val sales = dailySummary.sales
    val dailyDate = dailySummary.date
    val totalCents = remember(sales) { sales.sumOf { it.sale.totalCents } }
    val formattedTotal = remember(totalCents) { formatMoney(totalCents) }
    var isPreparingShare by remember { mutableStateOf(false) }
    var salePendingDeletionId by rememberSaveable { mutableStateOf<Long?>(null) }
    val salePendingDeletion = remember(sales, salePendingDeletionId) {
        sales.firstOrNull { it.sale.id == salePendingDeletionId }
    }
    val dateText = remember(dailyDate) {
        dailyDate
            .format(DailyDateFormatter)
            .replaceFirstChar { it.titlecase(PeruvianLocale) }
    }
    // Referencias estables: una bound reference (viewModel::x) crea una instancia nueva en
    // cada recomposición y rompe el salto de recomposición de los botones y el diálogo.
    val openManualSaleEntry = remember(viewModel) { { viewModel.openManualSaleEntry() } }
    val cancelManualSaleEntry = remember(viewModel) { { viewModel.cancelManualSaleEntry() } }
    val saveManualSale = remember(viewModel) {
        { name: String, priceCents: Long -> viewModel.saveManualSale(name, priceCents) }
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("Ventas de hoy", fontWeight = FontWeight.Bold) },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(contentType = "resumen") {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text(
                            text = dateText,
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = formattedTotal,
                            style = MaterialTheme.typography.displaySmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "${sales.size} venta${if (sales.size == 1) "" else "s"}",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            }

            item(contentType = "accion") {
                OutlinedButton(
                    onClick = openManualSaleEntry,
                    enabled = !manualSaleEntryOpen &&
                        !isSavingManualSale &&
                        deletingSaleId == null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                    )
                    Spacer(Modifier.size(8.dp))
                    Text("Venta manual", fontWeight = FontWeight.Bold)
                }
            }

            item(contentType = "accion") {
                OutlinedButton(
                    onClick = {
                        if (!isPreparingShare) {
                            isPreparingShare = true
                            coroutineScope.launch {
                                try {
                                    val currentSales = viewModel.loadCurrentDailySales()
                                    if (currentSales.sales.isEmpty()) {
                                        snackbarHostState.showSnackbar(
                                            "Todavía no hay ventas guardadas hoy",
                                        )
                                    } else {
                                        val pdfFile = withContext(Dispatchers.IO) {
                                            writeDailySalesPdf(
                                                context = context,
                                                date = currentSales.date,
                                                sales = currentSales.sales,
                                            )
                                        }
                                        if (!launchDailySalesShare(context, pdfFile)) {
                                            snackbarHostState.showSnackbar(
                                                "No hay una aplicación disponible para compartir las ventas",
                                            )
                                        }
                                    }
                                } catch (error: CancellationException) {
                                    throw error
                                } catch (_: Exception) {
                                    snackbarHostState.showSnackbar(
                                        "No se pudo preparar el PDF de ventas; inténtalo otra vez",
                                    )
                                } finally {
                                    isPreparingShare = false
                                }
                            }
                        }
                    },
                    enabled = sales.isNotEmpty() &&
                        !manualSaleEntryOpen &&
                        !isSavingManualSale &&
                        deletingSaleId == null &&
                        !isPreparingShare,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = null,
                    )
                    Spacer(Modifier.size(8.dp))
                    Text("Enviar por WhatsApp", fontWeight = FontWeight.Bold)
                }
            }

            if (sales.isEmpty()) {
                item(contentType = "texto") {
                    Text(
                        text = "Todavía no hay ventas guardadas hoy.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 28.dp),
                    )
                }
            } else {
                item(contentType = "texto") {
                    Text(
                        text = "Detalle de ventas",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                items(
                    items = sales,
                    key = { it.sale.id },
                    contentType = { "venta" },
                ) { sale ->
                    SaleHistoryCard(
                        saleWithItems = sale,
                        deleteEnabled = deletingSaleId == null &&
                            !manualSaleEntryOpen &&
                            !isSavingManualSale,
                        onRequestDelete = {
                            if (deletingSaleId == null) {
                                salePendingDeletionId = sale.sale.id
                            }
                        },
                    )
                }
            }
        }
    }

    if (manualSaleEntryOpen) {
        ManualSaleDialog(
            saving = isSavingManualSale,
            onCancel = cancelManualSaleEntry,
            onSave = saveManualSale,
        )
    }

    salePendingDeletion?.let { sale ->
        DeleteSaleConfirmationDialog(
            saleWithItems = sale,
            deleting = deletingSaleId == sale.sale.id,
            onCancel = {
                if (deletingSaleId == null) salePendingDeletionId = null
            },
            onDelete = {
                if (deletingSaleId == null) viewModel.deleteSale(sale.sale.id)
            },
        )
    }
}

internal fun createDailySalesShareIntent(pdfUri: Uri): Intent =
    Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        putExtra(Intent.EXTRA_SUBJECT, "Ventas de hoy")
        putExtra(Intent.EXTRA_STREAM, pdfUri)
        clipData = ClipData.newRawUri(null, pdfUri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

private fun launchDailySalesShare(context: Context, pdfFile: File): Boolean {
    val pdfUri = FileProvider.getUriForFile(
        context,
        "com.gustavo.escaner.fileprovider",
        pdfFile,
    )
    val chooser = Intent.createChooser(
        createDailySalesShareIntent(pdfUri),
        "Enviar ventas por WhatsApp",
    ).apply {
        if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    return try {
        context.startActivity(chooser)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}

@Composable
private fun SaleHistoryCard(
    saleWithItems: SaleWithItems,
    deleteEnabled: Boolean,
    onRequestDelete: () -> Unit,
) {
    var expanded by rememberSaveable(saleWithItems.sale.id) { mutableStateOf(false) }
    val zone = remember { ZoneId.systemDefault() }
    val time = remember(saleWithItems.sale.createdAt, zone) {
        Instant.ofEpochMilli(saleWithItems.sale.createdAt)
            .atZone(zone)
            .format(SaleTimeFormatter)
    }
    val units = remember(saleWithItems.items) {
        saleWithItems.items.sumOf { it.quantity }
    }
    val formattedTotal = remember(saleWithItems.sale.totalCents) {
        formatMoney(saleWithItems.sale.totalCents)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(role = Role.Button) { expanded = !expanded }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = time,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "$units producto${if (units == 1) "" else "s"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = formattedTotal,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Icon(
                        imageVector = if (expanded) {
                            Icons.Default.ExpandLess
                        } else {
                            Icons.Default.ExpandMore
                        },
                        contentDescription = if (expanded) {
                            "Ocultar productos"
                        } else {
                            "Ver productos"
                        },
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
                IconButton(
                    onClick = onRequestDelete,
                    enabled = deleteEnabled,
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Eliminar venta de $time",
                        tint = if (deleteEnabled) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                        },
                    )
                }
            }

            if (expanded) {
                Column(
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                ) {
                    HorizontalDivider()
                    Spacer(Modifier.height(8.dp))
                    saleWithItems.items.forEach { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                        ) {
                            Text(
                                text = "${item.productName} × ${item.quantity}",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = formatMoney(item.unitPriceCents * item.quantity),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ManualSaleDialog(
    saving: Boolean,
    onCancel: () -> Unit,
    onSave: (String, Long) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var price by rememberSaveable { mutableStateOf("") }
    var triedToSave by rememberSaveable { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val parsedPrice = remember(price) { parsePriceToCents(price) }
    val valid = name.isNotBlank() && parsedPrice != null

    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    fun submit() {
        triedToSave = true
        val cents = parsedPrice ?: return
        if (name.isBlank()) return
        onSave(name, cents)
    }

    AlertDialog(
        onDismissRequest = { if (!saving) onCancel() },
        title = { Text("Venta manual") },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 80) name = it },
                    label = { Text("Nombre") },
                    singleLine = true,
                    isError = triedToSave && name.isBlank(),
                    enabled = !saving,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = price,
                    onValueChange = { value ->
                        if (
                            value.length <= 12 &&
                            value.all { it.isDigit() || it == ',' || it == '.' }
                        ) {
                            price = value
                        }
                    },
                    label = { Text("Precio") },
                    prefix = { Text("S/ ") },
                    placeholder = { Text("0.00") },
                    singleLine = true,
                    isError = triedToSave && parsedPrice == null,
                    supportingText = {
                        if (triedToSave && parsedPrice == null) {
                            Text("Ingresa un precio mayor que cero")
                        }
                    },
                    enabled = !saving,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { if (valid && !saving) submit() },
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel, enabled = !saving) {
                Text("Cancelar")
            }
        },
        confirmButton = {
            Button(onClick = ::submit, enabled = valid && !saving) {
                if (saving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.size(8.dp))
                }
                Text(if (saving) "Guardando…" else "Guardar venta")
            }
        },
    )
}

@Composable
private fun DeleteSaleConfirmationDialog(
    saleWithItems: SaleWithItems,
    deleting: Boolean,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
) {
    val zone = remember { ZoneId.systemDefault() }
    val time = remember(saleWithItems.sale.createdAt, zone) {
        Instant.ofEpochMilli(saleWithItems.sale.createdAt)
            .atZone(zone)
            .format(SaleTimeFormatter)
    }
    val formattedTotal = remember(saleWithItems.sale.totalCents) {
        formatMoney(saleWithItems.sale.totalCents)
    }

    AlertDialog(
        onDismissRequest = { if (!deleting) onCancel() },
        title = { Text("Eliminar venta") },
        text = {
            Column {
                Text(
                    text = "¿Eliminar la venta de $time por $formattedTotal?",
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Solo se eliminará esta venta y su importe se descontará " +
                        "del total de hoy. Esta acción no se puede deshacer.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel, enabled = !deleting) {
                Text("Cancelar")
            }
        },
        confirmButton = {
            Button(
                onClick = onDelete,
                enabled = !deleting,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                ),
            ) {
                if (deleting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onError,
                    )
                    Spacer(Modifier.size(8.dp))
                }
                Text(if (deleting) "Eliminando…" else "Eliminar venta")
            }
        },
    )
}
