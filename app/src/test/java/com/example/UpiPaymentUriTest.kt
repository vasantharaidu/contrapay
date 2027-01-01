package com.example

import com.example.domain.ContraPaiseEngine
import com.example.domain.ScanExpenseParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UpiPaymentUriTest {

    @Test
    fun signedMerchantQrPreservesAllParamsWhenAmountUnchanged() {
        val rawQr = "upi://pay?pa=merchant@okaxis&pn=Test%20Store&mc=5411&mode=02&orgid=159002&tr=TXN123&am=250.00&cu=INR&sign=ABC123XYZ"
        val draft = ScanExpenseParser.parseUpiQr(rawQr)
        assertNotNull(draft)
        assertEquals(rawQr, draft!!.rawUpiUri)

        val uri = ContraPaiseEngine.buildUpiPaymentUriFromScannedQr(
            rawUpiUri = draft.rawUpiUri,
            payeeUpiId = draft.payeeUpiId!!,
            payeeName = draft.title,
            amountPaise = 250_00L,
            transactionNote = draft.note ?: "Payment"
        ).getOrThrow()

        assertEquals("5411", uri.getQueryParameter("mc"))
        assertEquals("02", uri.getQueryParameter("mode"))
        assertEquals("159002", uri.getQueryParameter("orgid"))
        assertEquals("TXN123", uri.getQueryParameter("tr"))
        assertEquals("ABC123XYZ", uri.getQueryParameter("sign"))
        assertEquals("250.00", uri.getQueryParameter("am"))
    }

    @Test
    fun staticMerchantQrPreservesMerchantParamsAndDropsStaleSignWhenAmountChanges() {
        val rawQr = "upi://pay?pa=shop@ybl&pn=Fresh%20Mart&mc=5411&tr=REF9&sign=OLDSIG"
        val uri = ContraPaiseEngine.buildUpiPaymentUriFromScannedQr(
            rawUpiUri = rawQr,
            payeeUpiId = "shop@ybl",
            payeeName = "Fresh Mart",
            amountPaise = 125_50L,
            transactionNote = "Payment • UPI: shop@ybl"
        ).getOrThrow()

        assertEquals("5411", uri.getQueryParameter("mc"))
        assertEquals("REF9", uri.getQueryParameter("tr"))
        assertEquals("125.50", uri.getQueryParameter("am"))
        assertEquals("INR", uri.getQueryParameter("cu"))
        assertNull(uri.getQueryParameter("sign"))
    }

    @Test
    fun buildUpiPaymentUriSanitizesSpecialCharsAndRejectsEmails() {
        val uri = ContraPaiseEngine.buildUpiPaymentUri(
            payeeUpiId = "alice@oksbi",
            payeeName = "Alice: Store",
            amountPaise = 100_00L,
            transactionNote = "Paid • UPI: alice@oksbi"
        ).getOrThrow()

        val tn = uri.getQueryParameter("tn").orEmpty()
        assertFalse(tn.contains("•"))
        assertFalse(tn.contains(":"))
        assertFalse(tn.contains("@"))

        assertFalse(ContraPaiseEngine.isLikelyValidUpiId("support@gmail.com"))
        assertFalse(ContraPaiseEngine.isLikelyValidUpiId("support@gmail"))
        assertTrue(ContraPaiseEngine.isLikelyValidUpiId("merchant.1@okaxis"))
        assertTrue(ScanExpenseParser.parseReceiptOcrText("Total Rs 500\nContact support@gmail.com").payeeUpiId == null)
    }

    @Test
    fun parseUpiPaymentStatusDistinguishesOutcomes() {
        assertEquals(
            ContraPaiseEngine.UpiPaymentOutcome.SUCCESS,
            ContraPaiseEngine.parseUpiPaymentStatus("txnId=1&responseCode=00&Status=SUCCESS&txnRef=R1")
        )
        assertEquals(
            ContraPaiseEngine.UpiPaymentOutcome.PENDING,
            ContraPaiseEngine.parseUpiPaymentStatus("Status=SUBMITTED")
        )
        assertEquals(
            ContraPaiseEngine.UpiPaymentOutcome.FAILURE,
            ContraPaiseEngine.parseUpiPaymentStatus(null, "Failure")
        )
        assertEquals(
            ContraPaiseEngine.UpiPaymentOutcome.CANCELLED,
            ContraPaiseEngine.parseUpiPaymentStatus(null, null)
        )
    }
}
