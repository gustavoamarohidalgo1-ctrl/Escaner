package com.gustavo.escaner

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gustavo.escaner.generated.resources.Res
import com.gustavo.escaner.generated.resources.ic_launcher
import com.gustavo.escaner.ui.StoreApp
import com.gustavo.escaner.ui.StoreViewModel
import com.gustavo.escaner.ui.theme.EscanerTheme
import org.jetbrains.compose.resources.painterResource

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "Ventas del Día",
        icon = windowIcon(),
        state = rememberWindowState(width = 420.dp, height = 760.dp),
    ) {
        val storeViewModel: StoreViewModel = viewModel(
            factory = StoreViewModel.factory(EscanerDesktop.storeRepository),
        )
        EscanerTheme {
            StoreApp(storeViewModel)
        }
    }
}

@Composable
private fun windowIcon() = painterResource(Res.drawable.ic_launcher)
