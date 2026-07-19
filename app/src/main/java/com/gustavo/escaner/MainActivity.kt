package com.gustavo.escaner

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.gustavo.escaner.ui.StoreApp
import com.gustavo.escaner.ui.StoreViewModel
import com.gustavo.escaner.ui.theme.EscanerTheme

class MainActivity : ComponentActivity() {
    private val storeViewModel: StoreViewModel by viewModels {
        val application = application as EscanerApplication
        StoreViewModel.factory(application.storeRepository)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent {
            EscanerTheme {
                StoreApp(storeViewModel)
            }
        }
    }
}
