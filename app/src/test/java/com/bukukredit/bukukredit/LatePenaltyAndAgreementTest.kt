package com.bukukredit.bukukredit

import com.bukukredit.bukukredit.data.model.CashflowEntry
import com.bukukredit.bukukredit.data.model.CreditContract
import com.bukukredit.bukukredit.data.model.CreditStatus
import com.bukukredit.bukukredit.data.model.EntryType
import com.bukukredit.bukukredit.data.model.InstallmentFrequency
import com.bukukredit.bukukredit.data.model.LatePenaltyEngine
import com.bukukredit.bukukredit.data.model.UserProfile
import com.bukukredit.bukukredit.data.model.endOfDayMillis
import com.bukukredit.bukukredit.data.model.generateInstallmentSchedule
import com.bukukredit.bukukredit.service.ThermalReceiptFormatter
import com.bukukredit.bukukredit.ui.screens.CreditAgreementHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class LatePenaltyAndAgreementTest {

    private fun dateMillis(year: Int, monthZeroBased: Int, day: Int, hour: Int = 10): Long {
        return Calendar.getInstance().apply {
            set(year, monthZeroBased, day, hour, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun sampleContract(
        totalPrice: Long = 1_200_000L,
        downPayment: Long = 200_000L,
        principal: Long = 1_000_000L,
        totalInstallments: Long = 10L,
        installmentAmount: Long = 100_000L,
        paidInstallments: Long = 8L,
        paidAmount: Long = 800_000L,
        remaining: Long = 200_000L,
        finalDueMillis: Long = dateMillis(2026, Calendar.DECEMBER, 20),
        status: CreditStatus = CreditStatus.ACTIVE,
        latePenaltyEnabled: Boolean = true,
        latePenaltyAmount: Long = 0L,
        latePenaltyAppliedAtMillis: Long = 0L
    ): CreditContract = CreditContract(
        id = "cred_auto_penalty_1",
        userId = "ws_1",
        customerId = "cust_1",
        customerName = "Budi Santoso",
        productId = "prod_1",
        productName = "Kulkas 2 Pintu",
        totalPrice = totalPrice,
        downPayment = downPayment,
        principalFinanced = principal,
        frequency = InstallmentFrequency.MONTHLY.name,
        totalInstallments = totalInstallments,
        installmentAmount = installmentAmount,
        paidInstallments = paidInstallments,
        paidInstallmentsAmount = paidAmount,
        remainingBalance = remaining,
        startDateMillis = dateMillis(2026, Calendar.FEBRUARY, 20),
        nextDueDateMillis = dateMillis(2026, Calendar.NOVEMBER, 20),
        finalDueDateMillis = finalDueMillis,
        status = status.name,
        latePenaltyEnabled = latePenaltyEnabled,
        latePenaltyPercent = 10L,
        latePenaltyAmount = latePenaltyAmount,
        latePenaltyAppliedAtMillis = latePenaltyAppliedAtMillis
    )

    @Test
    fun `does not trigger before or on final due date`() {
        val finalDue = dateMillis(2026, Calendar.DECEMBER, 20, hour = 9)
        val contract = sampleContract(finalDueMillis = finalDue)

        val beforeFinal = dateMillis(2026, Calendar.DECEMBER, 19, hour = 15)
        assertFalse(LatePenaltyEngine.isPastFinalDueDate(contract, beforeFinal))
        assertNull(LatePenaltyEngine.evaluate(contract, beforeFinal))

        val endOfFinalDay = endOfDayMillis(finalDue)
        assertFalse(LatePenaltyEngine.isPastFinalDueDate(contract, endOfFinalDay))
        assertNull(LatePenaltyEngine.evaluate(contract, endOfFinalDay))
    }

    @Test
    fun `triggers strictly after final due date and adds 10 percent to remaining cicilan`() {
        val finalDue = dateMillis(2026, Calendar.DECEMBER, 20)
        val contract = sampleContract(
            totalPrice = 1_200_000L,
            downPayment = 200_000L,
            principal = 1_000_000L,
            totalInstallments = 10L,
            installmentAmount = 100_000L,
            paidInstallments = 8L,
            paidAmount = 800_000L,
            remaining = 200_000L,
            finalDueMillis = finalDue
        )

        val afterFinalDue = endOfDayMillis(finalDue) + 1_000L
        val calc = LatePenaltyEngine.evaluate(contract, afterFinalDue)
        assertNotNull(calc)
        calc!!

        // 10% of Rp 200.000 = Rp 20.000
        assertEquals(10L, calc.penaltyPercent)
        assertEquals(20_000L, calc.penaltyAmount)
        assertEquals(220_000L, calc.newRemainingBalance)
        assertEquals(1_020_000L, calc.newPrincipalFinanced)
        assertEquals(1_220_000L, calc.newTotalPrice)
        assertEquals(10L, calc.newTotalInstallments)

        val updated = LatePenaltyEngine.applyToContract(contract, calc)
        assertTrue(updated.hasAppliedLatePenalty())
        assertEquals(220_000L, updated.remainingBalance)

        // Schedule unpaid rows must sum exactly to 220_000 (100_000 + 120_000)
        val schedule = generateInstallmentSchedule(
            anchorDueDateMillis = updated.nextDueDateMillis,
            frequency = updated.frequencyEnum(),
            totalInstallments = updated.totalInstallments,
            principalFinanced = updated.principalFinanced,
            installmentAmount = updated.installmentAmount,
            paidInstallments = updated.paidInstallments,
            isPaidOff = false,
            remainingBalanceOverride = updated.remainingBalance
        )
        val unpaidSum = schedule.drop(8).sumOf { it.amount }
        assertEquals(220_000L, unpaidSum)
        assertEquals(120_000L, schedule.last().amount)

        // Strict idempotency: second evaluation returns null!
        assertNull(LatePenaltyEngine.evaluate(updated, afterFinalDue + 86_400_000L))
    }

    @Test
    fun `adds extra installment slot if paidInstallments already reached totalInstallments`() {
        val finalDue = dateMillis(2026, Calendar.DECEMBER, 20)
        val contract = sampleContract(
            totalInstallments = 10L,
            paidInstallments = 10L,
            paidAmount = 900_000L,
            remaining = 100_000L,
            finalDueMillis = finalDue
        )

        val afterFinalDue = endOfDayMillis(finalDue) + 60_000L
        val calc = LatePenaltyEngine.evaluate(contract, afterFinalDue)
        assertNotNull(calc)
        calc!!

        assertEquals(10_000L, calc.penaltyAmount)
        assertEquals(110_000L, calc.newRemainingBalance)
        assertEquals(11L, calc.newTotalInstallments)
        assertEquals(110_000L, calc.newInstallmentAmount)

        val updated = LatePenaltyEngine.applyToContract(contract, calc)
        assertEquals(110_000L, LatePenaltyEngine.suggestedNextPaymentAmount(updated))
    }

    @Test
    fun `never triggers on paid off contracts`() {
        val finalDue = dateMillis(2026, Calendar.DECEMBER, 20)
        val paidOff = sampleContract(
            remaining = 0L,
            paidInstallments = 10L,
            paidAmount = 1_000_000L,
            status = CreditStatus.PAID_OFF,
            finalDueMillis = finalDue
        )
        val afterFinalDue = endOfDayMillis(finalDue) + 86_400_000L
        assertNull(LatePenaltyEngine.evaluate(paidOff, afterFinalDue))
    }

    @Test
    fun `all built-in legal agreement templates automatically include 10 percent late penalty clause`() {
        val start = dateMillis(2026, Calendar.DECEMBER, 1)
        val firstDue = dateMillis(2027, Calendar.JANUARY, 1)
        val finalDue = dateMillis(2027, Calendar.OCTOBER, 1)

        CreditAgreementHelper.LEGAL_TEMPLATES.forEach { template ->
            val rendered = CreditAgreementHelper.renderAgreement(
                templateOrNull = template.body,
                storeName = "Toko Rantai Mas",
                customerName = "Budi Santoso",
                customerPhone = "08123456789",
                customerKtp = "3212010101900001",
                customerAddress = "Jl. Merdeka 10",
                productName = "Kulkas 2 Pintu",
                totalPrice = 3_600_000L,
                downPayment = 600_000L,
                principal = 3_000_000L,
                installmentAmount = 300_000L,
                frequency = InstallmentFrequency.MONTHLY,
                totalInstallments = 10L,
                startDateMillis = start,
                firstDueDateMillis = firstDue,
                finalDueDateMillis = finalDue,
                isHutang = template.id == "HUTANG_PIUTANG_KUHPERDATA"
            )
            assertFalse("Unresolved placeholder in ${template.id}", rendered.contains("{{"))
            assertTrue("Missing 10% in ${template.id}", rendered.contains("10%"))
            assertTrue("Missing denda clause in ${template.id}", rendered.contains("denda keterlambatan", ignoreCase = true))
            assertTrue("Missing automatic installment addition in ${template.id}", rendered.contains("otomatis ditambahkan", ignoreCase = true))
        }
    }

    @Test
    fun `legacy custom store template without denda automatically gets 10 percent penalty clause injected`() {
        val legacyCustomTemplate = """
            PERJANJIAN KHUSUS TOKO {{TOKO}}
            Pelanggan: {{PELANGGAN}} | Barang: {{BARANG}}
            Harus Lunas: {{HARUS_LUNAS}}

            Demikian perjanjian ini disepakati bersama.
        """.trimIndent()

        val rendered = CreditAgreementHelper.renderAgreement(
            templateOrNull = legacyCustomTemplate,
            storeName = "Toko Maju",
            customerName = "Siti Aminah",
            customerPhone = "0812000000",
            productName = "TV LED 43 Inch",
            totalPrice = 2_500_000L,
            downPayment = 500_000L,
            principal = 2_000_000L,
            installmentAmount = 200_000L,
            frequency = InstallmentFrequency.MONTHLY,
            totalInstallments = 10L,
            startDateMillis = dateMillis(2026, Calendar.DECEMBER, 1),
            firstDueDateMillis = dateMillis(2027, Calendar.JANUARY, 1),
            finalDueDateMillis = dateMillis(2027, Calendar.OCTOBER, 1)
        )

        assertTrue(rendered.contains("KETENTUAN DENDA KETERLAMBATAN OTOMATIS (10%)"))
        assertTrue(rendered.contains("10%"))
        assertTrue(rendered.contains("otomatis ditambahkan"))
        // Inserted cleanly before the closing "Demikian" paragraph
        assertTrue(rendered.indexOf("KETENTUAN DENDA") < rendered.indexOf("Demikian perjanjian"))
    }

    @Test
    fun `thermal receipt displays applied 10 percent late penalty line`() {
        val finalDue = dateMillis(2026, Calendar.DECEMBER, 20)
        val base = sampleContract(remaining = 200_000L, finalDueMillis = finalDue)
        val calc = LatePenaltyEngine.evaluate(base, endOfDayMillis(finalDue) + 5_000L)!!
        val penalized = LatePenaltyEngine.applyToContract(base, calc)

        val entry = CashflowEntry(
            id = "pay_1",
            receiptNumber = "KW-20261221-001",
            entryType = EntryType.INSTALLMENT.name,
            creditId = penalized.id,
            customerName = penalized.customerName,
            productName = penalized.productName,
            installmentNumber = 9L,
            totalInstallments = penalized.totalInstallments,
            amount = 100_000L,
            remainingAfterPayment = 120_000L,
            paidAtMillis = endOfDayMillis(finalDue) + 10_000L
        )
        val plain = ThermalReceiptFormatter.buildPlainTextReceipt(
            entry = entry,
            profile = UserProfile(storeName = "RANTAI MAS"),
            relatedCredit = penalized
        )
        assertTrue(plain.contains("Denda 10%"))
        assertTrue(plain.contains("20.000"))
    }
}
