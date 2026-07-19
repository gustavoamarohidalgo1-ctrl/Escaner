package com.gustavo.escaner

import android.content.Intent
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gustavo.escaner.ui.createDailySalesShareIntent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DailySalesShareIntentTest {
    @Test
    fun shareIntentSendsTheReportAsPdf() {
        val pdfUri = Uri.parse(
            "content://com.gustavo.escaner.fileprovider/shared_reports/ventas-2026-07-19.pdf",
        )

        val intent = createDailySalesShareIntent(pdfUri)

        assertEquals(Intent.ACTION_SEND, intent.action)
        assertEquals("application/pdf", intent.type)
        assertEquals("Ventas de hoy", intent.getStringExtra(Intent.EXTRA_SUBJECT))
        assertEquals(pdfUri, intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
        assertTrue(
            intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0,
        )
    }
}
