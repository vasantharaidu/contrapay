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
    fun buildUpiPaymentUriKeepsLiteralAtAndEncodesSpacesAsPercent20() {
        val uri = ContraPaiseEngine.buildUpiPaymentUri(
            payeeUpiId = "merchant@okaxis",
            payeeName = "Fresh Mart Store",
            amountPaise = 125_50L,
            transactionNote = "Tea and Snacks"
        ).getOrThrow()

        val raw = uri.toString()
        assertTrue("Expected literal @ in pa=, got: $raw", raw.contains("pa=merchant@okaxis"))
        assertFalse("Must not percent-encode @ as %40 in pa=, got: $raw", raw.contains("%40"))
        assertTrue("Expected %20 space encoding in pn=, got: $raw", raw.contains("pn=Fresh%20Mart%20Store"))
        assertFalse("Must not encode spaces as + in UPI URI, got: $raw", raw.contains("+"))
        assertEquals("125.50", uri.getQueryParameter("am"))
        assertEquals("INR", uri.getQueryParameter("cu"))
    }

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

        assertTrue(uri.toString().contains("pa=merchant@okaxis"))
        assertEquals("5411", uri.getQueryParameter("mc"))
        assertEquals("02", uri.getQueryParameter("mode"))
        assertEquals("159002", uri.getQueryParameter("orgid"))
        assertEquals("TXN123", uri.getQueryParameter("tr"))
        assertEquals("ABC123XYZ", uri.getQueryParameter("sign"))
        assertEquals("250.00", uri.getQueryParameter("am"))
    }

    @Test
    fun staticOrEditedMerchantQrKeepsMcAndDropsStaleSignModeOrgidTr() {
        val rawQr = "upi://pay?pa=shop%40ybl&pn=Fresh%20Mart&mc=5411&mode=02&orgid=159002&tr=REF9&sign=OLDSIG"
        val uri = ContraPaiseEngine.buildUpiPaymentUriFromScannedQr(
            rawUpiUri = rawQr,
            payeeUpiId = "shop@ybl",
            payeeName = "Fresh Mart",
            amountPaise = 125_50L,
            transactionNote = "Payment • UPI: shop@ybl"
        ).getOrThrow()

        assertTrue(uri.toString().contains("pa=shop@ybl"))
        assertFalse(uri.toString().contains("%40"))
        assertEquals("5411", uri.getQueryParameter("mc"))
        assertEquals("125.50", uri.getQueryParameter("am"))
        assertEquals("INR", uri.getQueryParameter("cu"))
        assertNull(uri.getQueryParameter("mode"))
        assertNull(uri.getQueryParameter("orgid"))
        assertNull(uri.getQueryParameter("tr"))
        assertNull(uri.getQueryParameter("sign"))
    }

    @Test
    fun buildOriginalQrUriNormalizesPercent40AndPreservesSignature() {
        val rawQr = "upi://pay?pa=paytmqr281005050101%40paytm&pn=Kirana&mc=5411&mode=02&sign=SIG99"
        val orig = ContraPaiseEngine.buildOriginalQrUri(rawQr).getOrThrow()
        assertTrue(orig.toString().contains("pa=paytmqr281005050101@paytm"))
        assertFalse(orig.toString().contains("%40"))
        assertEquals("SIG99", orig.getQueryParameter("sign"))
    }

    @Test
    fun detectsMerchantAndSignedQrsAccurately() {
        assertTrue(ContraPaiseEngine.isMerchantOrSignedQr("upi://pay?pa=shop@ybl&mc=5411", "shop@ybl"))
        assertTrue(ContraPaiseEngine.isMerchantOrSignedQr("upi://pay?pa=shop@ybl&mode=02", "shop@ybl"))
        assertTrue(ContraPaiseEngine.isMerchantOrSignedQr(null, "paytmqr281005050101@paytm"))
        assertTrue(ContraPaiseEngine.isMerchantOrSignedQr(null, "bharatpe.900123@fbpe"))
        assertTrue(ContraPaiseEngine.isMerchantOrSignedQr(null, "q123456789@ybl"))
        assertTrue(ContraPaiseEngine.isMerchantOrSignedQr(null, "store@okbizaxis"))
        assertFalse(ContraPaiseEngine.isMerchantOrSignedQr("upi://pay?pa=alice@oksbi&pn=Alice", "alice@oksbi"))
    }

    @Test
    fun buildUpiPaymentUriSanitizesSpecialCharsAndRejectsEmails() {
        val uri = ContraPaiseEngine.buildUpiPaymentUri(
            payeeUpiId = "alice@oksbi.",
            payeeName = "Alice: Store",
            amountPaise = 100_00L,
            transactionNote = "Paid • UPI: alice@oksbi"
        ).getOrThrow()

        assertTrue(uri.toString().contains("pa=alice@oksbi&"))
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
    fun parseUpiQrHandlesPlusSignAndCaseInsensitiveKeysWithoutDoubleDecode() {
        val raw = "upi://pay?PA=tea.shop%40okaxis&PN=Tea%2BCoffee%20Shop&am=45\n"
        val draft = ScanExpenseParser.parseUpiQr(raw)
        assertNotNull(draft)
        assertEquals("tea.shop@okaxis", draft!!.payeeUpiId)
        assertEquals("Tea+Coffee Shop", draft.title)
        assertEquals(45_00L, draft.amountPaise)
    }

    @Test
    fun parseUpiPaymentStatusAndDescribeFailureHandleNpciCodes() {
        assertEquals(
            ContraPaiseEngine.UpiPaymentOutcome.SUCCESS,
            ContraPaiseEngine.parseUpiPaymentStatus("txnId=1&responseCode=00&status=success&txnRef=R1")
        )
        assertEquals(
            ContraPaiseEngine.UpiPaymentOutcome.PENDING,
            ContraPaiseEngine.parseUpiPaymentStatus("Status=SUBMITTED")
        )
        assertEquals(
            ContraPaiseEngine.UpiPaymentOutcome.FAILURE,
            ContraPaiseEngine.parseUpiPaymentStatus("responseCode=U17&Status=FAILURE")
        )
        assertEquals(
            ContraPaiseEngine.UpiPaymentOutcome.FAILURE,
            ContraPaiseEngine.parseUpiPaymentStatus("responseCode=U16")
        )
        assertEquals(
            ContraPaiseEngine.UpiPaymentOutcome.CANCELLED,
            ContraPaiseEngine.parseUpiPaymentStatus(null, null)
        )
        assertTrue(ContraPaiseEngine.describeUpiFailure("responseCode=U17&Status=FAILURE").contains("U17"))
        assertTrue(ContraPaiseEngine.describeUpiFailure("responseCode=U16").contains("U16"))
    }
}
