package com.gustavo.escaner

import android.content.Context
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gustavo.escaner.data.AppDatabase
import com.gustavo.escaner.data.StoreRepository
import com.gustavo.escaner.ui.StoreApp
import com.gustavo.escaner.ui.StoreViewModel
import com.gustavo.escaner.ui.theme.EscanerTheme
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ManualSaleSuggestionUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun typingThreeMatchingLettersOffersTappableSuggestions() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val repository = StoreRepository(database)
            repository.saveManualSale(productName = "Gaseosa Inca Kola", priceCents = 350)
            repository.saveManualSale(productName = "Gaseosa Pepsi", priceCents = 400)
            repository.saveManualSale(productName = "Galleta Oreo", priceCents = 150)
            val viewModel = StoreViewModel(repository)

            composeRule.setContent {
                EscanerTheme {
                    StoreApp(viewModel)
                }
            }
            composeRule.onNodeWithText("Venta manual").performClick()
            val nameField = { composeRule.onAllNodes(hasSetTextAction())[0] }

            // Con 3 letras aparecen solo las sugerencias que coinciden.
            nameField().performTextReplacement("gas")
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule
                    .onAllNodesWithText("Gaseosa Inca Kola")
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            composeRule.onNodeWithText("Gaseosa Pepsi").assertIsDisplayed()
            composeRule.onAllNodesWithText("Galleta Oreo").assertCountEquals(0)

            // Con 2 letras las sugerencias desaparecen.
            nameField().performTextReplacement("ga")
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule
                    .onAllNodesWithText("Gaseosa Inca Kola")
                    .fetchSemanticsNodes()
                    .isEmpty()
            }

            // Al tocar una sugerencia se completa el nombre y el precio recordado.
            nameField().performTextReplacement("gas")
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule
                    .onAllNodesWithText("Gaseosa Inca Kola")
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            composeRule
                .onNode(hasText("Gaseosa Inca Kola") and hasClickAction())
                .performClick()
            composeRule
                .onNode(hasSetTextAction() and hasText("Gaseosa Inca Kola"))
                .assertIsDisplayed()
            composeRule.onNode(hasSetTextAction() and hasText("3.50")).assertIsDisplayed()
        } finally {
            database.close()
        }
    }
}
