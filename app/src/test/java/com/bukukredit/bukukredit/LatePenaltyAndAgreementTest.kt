package com.bukukredit.bukukredit

import com.bukukredit.bukukredit.data.model.CashflowEntry
import com.bukukredit.bukukredit.data.model.ContractType
import com.bukukredit.bukukredit.data.model.CreditContract
import com.bukukredit.bukukredit.data.model.CreditStatus
import com.bukukredit.bukukredit.data.model.InstallmentFrequency
import com.bukukredit.bukukredit.data.model.LatePenaltyEngine
import com.bukukredit.bukukredit.data.model.UserProfile
import com.bukukredit.bukukredit.data.model.endOfDayMillis
import com.bukukredit.bukukredit.data.model.startOfDayMillis
import com.bukukredit.bukukredit.data.preferences.CalculatorRatePreferences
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

    private fun dateMillis(year: Int, monthOneBased: Int, day: Int): Long {
        val cal = Calendar.getInstance()
        cal.set(Calendar.YEAR, year)
        cal.set(Calendar.MONTH, monthOneBased - 1)
        cal.set(Calendar.DAY_OF_MONTH, day)
        cal.set(Calendar.HOUR_OF_DAY, 10)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    private fun sampleContract(
        frequency: InstallmentFrequency = InstallmentFrequency.MONTHLY,
        totalPrice: Long = 1_200_000L,
        downPayment: Long = 200_000L,
        principal: Long = 1_000_000L,
        totalInstallments: Long = 10L,
        installmentAmount: Long = 100_000L,
        paidInstallments: Long = 0L,
        paidAmount: Long = 0L,
        remainingBalance: Long = 1_000_000L,
        finalDueDateMillis: Long = dateMillis(2026, 6, 10),
        status: CreditStatus = CreditStatus.ACTIVE,
        latePenaltyEnabled: Boolean = true,
        latePenaltyRatePercent: Double = 0.0,
        latePenaltyPeriodsApplied: Long = 0L,
        latePenaltyAmount: Long = 0L,
        latePenaltyAppliedAtMillis: Long = 0L
    ): CreditContract = CreditContract(
        id = "cred_test_1",
        userId = "uid_owner",
        customerId = "cust_1",
        customerName = "Budi Santoso",
        customerPhone = "081234567890",
        customerKtpNumber = "3201012345678901",
        productId = "prod_1",
        productName = "Kulkas 2 Pintu",
        contractType = ContractType.KREDIT.name,
        totalPrice = totalPrice,
        downPayment = downPayment,
        principalFinanced = principal,
        frequency = frequency.name,
        totalInstallments = totalInstallments,
        installmentAmount = installmentAmount,
        paidInstallments = paidInstallments,
        paidInstallmentsAmount = paidAmount,
        remainingBalance = remainingBalance,
        startDateMillis = dateMillis(2026, 1, 1),
        nextDueDateMillis = dateMillis(2026, 2, 1),
        finalDueDateMillis = finalDueDateMillis,
        status = status.name,
        latePenaltyEnabled = latePenaltyEnabled,
        latePenaltyPercent = 10L,
        latePenaltyRatePercent = latePenaltyRatePercent,
        latePenaltyPeriodsApplied = latePenaltyPeriodsApplied,
        latePenaltyAmount = latePenaltyAmount,
        latePenaltyAppliedAtMillis = latePenaltyAppliedAtMillis
    )

    @Test
    fun notPastFinalDueDate_doesNotTriggerPenalty() {
        val finalDue = dateMillis(2026, 6, 10)
        val contract = sampleContract(frequency = InstallmentFrequency.DAILY, finalDueDateMillis = finalDue)
        val rates = CalculatorRatePreferences(dailyPercentPerDay = 0.5)

        val beforeFinal = dateMillis(2026, 6, 9)
        assertFalse(LatePenaltyEngine.isPastFinalDueDate(contract, beforeFinal))
        assertEquals(0L, LatePenaltyEngine.elapsedOverduePeriods(contract, beforeFinal))
        assertNull(LatePenaltyEngine.evaluate(contract, rates, beforeFinal))

        val endOfFinalDay = endOfDayMillis(finalDue)
        assertFalse(LatePenaltyEngine.isPastFinalDueDate(contract, endOfFinalDay))
        assertNull(LatePenaltyEngine.evaluate(contract, rates, endOfFinalDay))
    }

    @Test
    fun dailyCredit_accruesDailyCalculatorRateEveryDayAndIsIdempotentSameDay() {
        val finalDue = dateMillis(2026, 6, 10)
        val rates = CalculatorRatePreferences(dailyPercentPerDay = 0.5) // 0.5% per day
        val contract = sampleContract(
            frequency = InstallmentFrequency.DAILY,
            remainingBalance = 1_000_000L,
            principal = 1_000_000L,
            totalPrice = 1_200_000L,
            paidInstallments = 0L,
            totalInstallments = 10L,
            finalDueDateMillis = finalDue
        )

        // Day +1 (June 11): 0.5% of 1,000,000 = 5,000 -> 1,005,000
        val day1Morning = dateMillis(2026, 6, 11)
        val calcDay1 = LatePenaltyEngine.evaluate(contract, rates, day1Morning)
        assertNotNull(calcDay1)
        calcDay1!!
        assertEquals(0.5, calcDay1.ratePercent, 0.0001)
        assertEquals(1L, calcDay1.periodsAdded)
        assertEquals(1L, calcDay1.totalPeriodsApplied)
        assertEquals(5_000L, calcDay1.addedPenaltyAmount)
        assertEquals(1_005_000L, calcDay1.newRemainingBalance)
        assertEquals(100_500L, calcDay1.newInstallmentAmount)

        val afterDay1 = LatePenaltyEngine.applyToContract(contract, calcDay1)
        assertEquals(1L, afterDay1.latePenaltyPeriodsApplied)
        assertEquals(5_000L, afterDay1.latePenaltyAmount)

        // Same Day +1 later evening: strictly idempotent
        val day1Evening = endOfDayMillis(day1Morning) - 60_000L
        assertNull(LatePenaltyEngine.evaluate(afterDay1, rates, day1Evening))

        // Day +2 (June 12): still unpaid -> adds another 0.5% of 1,005,000 = 5,025 -> 1,010,025
        val day2 = dateMillis(2026, 6, 12)
        val calcDay2 = LatePenaltyEngine.evaluate(afterDay1, rates, day2)
        assertNotNull(calcDay2)
        calcDay2!!
        assertEquals(1L, calcDay2.periodsAdded)
        assertEquals(2L, calcDay2.totalPeriodsApplied)
        assertEquals(5_025L, calcDay2.addedPenaltyAmount)
        assertEquals(10_025L, calcDay2.newCumulativePenaltyAmount)
        assertEquals(1_010_025L, calcDay2.newRemainingBalance)

        // Catch-up path independence: jumping straight from Day 0 to Day +2 yields exact same balance!
        val catchUpDay2 = LatePenaltyEngine.evaluate(contract, rates, day2)!!
        assertEquals(2L, catchUpDay2.periodsAdded)
        assertEquals(2L, catchUpDay2.totalPeriodsApplied)
        assertEquals(10_025L, catchUpDay2.addedPenaltyAmount)
        assertEquals(1_010_025L, catchUpDay2.newRemainingBalance)
    }

    @Test
    fun weeklyCredit_accruesWeeklyCalculatorRatePer7Days() {
        val finalDue = dateMillis(2026, 6, 10)
        val rates = CalculatorRatePreferences(weeklyPercentPer7Days = 6.5) // 6.5% per week
        val contract = sampleContract(
            frequency = InstallmentFrequency.WEEKLY,
            remainingBalance = 1_000_000L,
            principal = 1_000_000L,
            totalPrice = 1_200_000L,
            paidInstallments = 9L,
            paidAmount = 0L,
            totalInstallments = 10L,
            finalDueDateMillis = finalDue
        )

        // Day +1 (June 11, Week 1 overdue): +6.5% = +65,000 -> 1,065,000
        val day1 = dateMillis(2026, 6, 11)
        val calcWeek1 = LatePenaltyEngine.evaluate(contract, rates, day1)!!
        assertEquals(6.5, calcWeek1.ratePercent, 0.0001)
        assertEquals(1L, calcWeek1.totalPeriodsApplied)
        assertEquals(65_000L, calcWeek1.addedPenaltyAmount)
        assertEquals(1_065_000L, calcWeek1.newRemainingBalance)

        val afterWeek1 = LatePenaltyEngine.applyToContract(contract, calcWeek1)
        // Day +7 (June 17, still within Week 1): idempotent -> null
        assertNull(LatePenaltyEngine.evaluate(afterWeek1, rates, dateMillis(2026, 6, 17)))

        // Day +8 (June 18, past another 1 week -> Week 2): +6.5% of 1,065,000 = 69,225 -> 1,134,225
        val calcWeek2 = LatePenaltyEngine.evaluate(afterWeek1, rates, dateMillis(2026, 6, 18))!!
        assertEquals(1L, calcWeek2.periodsAdded)
        assertEquals(2L, calcWeek2.totalPeriodsApplied)
        assertEquals(69_225L, calcWeek2.addedPenaltyAmount)
        assertEquals(134_225L, calcWeek2.newCumulativePenaltyAmount)
        assertEquals(1_134_225L, calcWeek2.newRemainingBalance)

        val afterWeek2 = LatePenaltyEngine.applyToContract(afterWeek1, calcWeek2)
        assertEquals(1_134_225L, LatePenaltyEngine.suggestedNextPaymentAmount(afterWeek2))
    }

    @Test
    fun monthlyCredit_accruesMonthlyCalculatorRatePer30Days() {
        val finalDue = dateMillis(2026, 6, 1)
        val rates = CalculatorRatePreferences(monthlyPercentPer30Days = 16.0) // 16% per 30 days
        val contract = sampleContract(
            frequency = InstallmentFrequency.MONTHLY,
            remainingBalance = 1_000_000L,
            principal = 1_000_000L,
            totalPrice = 1_200_000L,
            finalDueDateMillis = finalDue
        )

        // Day +1 (June 2, Month 1): +16% = +160,000 -> 1,160,000
        val month1Time = startOfDayMillis(finalDue) + 1L * 86_400_000L + 3600_000L
        val calcM1 = LatePenaltyEngine.evaluate(contract, rates, month1Time)!!
        assertEquals(16.0, calcM1.ratePercent, 0.0001)
        assertEquals(1L, calcM1.totalPeriodsApplied)
        assertEquals(160_000L, calcM1.addedPenaltyAmount)
        assertEquals(1_160_000L, calcM1.newRemainingBalance)

        val afterM1 = LatePenaltyEngine.applyToContract(contract, calcM1)

        // Day +30 (still inside Month 1): idempotent
        val day30 = startOfDayMillis(finalDue) + 30L * 86_400_000L + 3600_000L
        assertNull(LatePenaltyEngine.evaluate(afterM1, rates, day30))

        // Day +31 (past another 1 month -> Month 2): +16% of 1,160,000 = 185,600 -> 1,345,600
        val day31 = startOfDayMillis(finalDue) + 31L * 86_400_000L + 3600_000L
        val calcM2 = LatePenaltyEngine.evaluate(afterM1, rates, day31)!!
        assertEquals(1L, calcM2.periodsAdded)
        assertEquals(2L, calcM2.totalPeriodsApplied)
        assertEquals(185_600L, calcM2.addedPenaltyAmount)
        assertEquals(345_600L, calcM2.newCumulativePenaltyAmount)
        assertEquals(1_345_600L, calcM2.newRemainingBalance)
    }

    @Test
    fun paidOffOrZeroRate_stopsAccrualAndLegacyContractDoesNotDoubleChargePeriod1() {
        val finalDue = dateMillis(2026, 6, 10)
        val rates = CalculatorRatePreferences(dailyPercentPerDay = 1.0)

        // Paid off never receives penalty
        val paidOff = sampleContract(
            frequency = InstallmentFrequency.DAILY,
            status = CreditStatus.PAID_OFF,
            remainingBalance = 0L,
            finalDueDateMillis = finalDue
        )
        assertNull(LatePenaltyEngine.evaluate(paidOff, rates, dateMillis(2026, 6, 15)))

        // Zero rate configured -> no penalty
        val active = sampleContract(
            frequency = InstallmentFrequency.DAILY,
            remainingBalance = 500_000L,
            finalDueDateMillis = finalDue
        )
        assertNull(
            LatePenaltyEngine.evaluate(
                active,
                CalculatorRatePreferences(dailyPercentPerDay = 0.0),
                dateMillis(2026, 6, 15)
            )
        )

        // Legacy migrated contract (had latePenaltyAmount > 0, periods == 0): Day +1 treated as already applied
        val legacyApplied = active.copy(
            latePenaltyAmount = 50_000L,
            latePenaltyAppliedAtMillis = dateMillis(2026, 6, 11),
            latePenaltyPeriodsApplied = 0L
        )
        assertEquals(1L, legacyApplied.effectiveLatePenaltyPeriodsApplied())
        assertNull(LatePenaltyEngine.evaluate(legacyApplied, rates, dateMillis(2026, 6, 11)))
        // Day +2 adds Period 2 cleanly
        val legacyDay2 = LatePenaltyEngine.evaluate(legacyApplied, rates, dateMillis(2026, 6, 12))!!
        assertEquals(1L, legacyDay2.periodsAdded)
        assertEquals(2L, legacyDay2.totalPeriodsApplied)
    }

    @Test
    fun allLegalTemplatesAutomaticallyRenderFrequencyMatchedCalculatorRateClause() {
        val customRates = CalculatorRatePreferences(
            dailyPercentPerDay = 0.75,
            weeklyPercentPer7Days = 5.5,
            monthlyPercentPer30Days = 14.0
        )
        val cases = listOf(
            Triple(InstallmentFrequency.DAILY, "0.75%/hari", "per hari"),
            Triple(InstallmentFrequency.WEEKLY, "5.5%/minggu", "per minggu"),
            Triple(InstallmentFrequency.MONTHLY, "14%/bulan", "per bulan")
        )
        for ((freq, expectedBadge, expectedRepeatPhrase) in cases) {
            for (tpl in CreditAgreementHelper.LEGAL_TEMPLATES) {
                val rendered = CreditAgreementHelper.renderAgreement(
                    templateOrNull = tpl.body,
                    storeName = "Toko Makmur",
                    customerName = "Budi Santoso",
                    customerPhone = "081234567890",
                    customerKtp = "3201012345678901",
                    customerAddress = "Jl. Merdeka No. 10",
                    productName = "Kulkas 2 Pintu",
                    totalPrice = 1_200_000L,
                    downPayment = 200_000L,
                    principal = 1_000_000L,
                    installmentAmount = 100_000L,
                    frequency = freq,
                    totalInstallments = 10L,
                    startDateMillis = dateMillis(2026, 1, 1),
                    firstDueDateMillis = dateMillis(2026, 2, 1),
                    finalDueDateMillis = dateMillis(2026, 11, 1),
                    calculatorRates = customRates,
                    isHutang = tpl.id == "HUTANG_PIUTANG_KUHPERDATA"
                )
                assertTrue("Template ${tpl.id} ($freq) must include $expectedBadge", rendered.contains(expectedBadge))
                assertTrue("Template ${tpl.id} ($freq) must include $expectedRepeatPhrase", rendered.contains(expectedRepeatPhrase))
                assertFalse("Unresolved DENDA_PERSEN in ${tpl.id}", rendered.contains("{{DENDA_PERSEN}}"))
                assertFalse("Unresolved DENDA_KETENTUAN in ${tpl.id}", rendered.contains("{{DENDA_KETENTUAN}}"))
            }
        }
    }

    @Test
    fun legacyCustomTemplateWithoutPenaltyPlaceholderAutomaticallyInjectsCalculatorRateClause() {
        val customTemplate = """
            PERJANJIAN KREDIT TOKO {{TOKO}}
            Pelanggan: {{PELANGGAN}} membeli {{BARANG}} seharga {{HARGA_KREDIT}}.
            Harus lunas pada {{HARUS_LUNAS}}.

            Demikian perjanjian ini disepakati bersama.
        """.trimIndent()

        val rendered = CreditAgreementHelper.renderAgreement(
            templateOrNull = customTemplate,
            storeName = "Toko Berkah",
            customerName = "Siti Aminah",
            customerPhone = "0811111111",
            productName = "TV LED 43",
            totalPrice = 3_000_000L,
            downPayment = 500_000L,
            principal = 2_500_000L,
            installmentAmount = 250_000L,
            frequency = InstallmentFrequency.WEEKLY,
            totalInstallments = 10L,
            startDateMillis = dateMillis(2026, 1, 1),
            firstDueDateMillis = dateMillis(2026, 1, 8),
            finalDueDateMillis = dateMillis(2026, 3, 12),
            calculatorRates = CalculatorRatePreferences(weeklyPercentPer7Days = 6.5)
        )

        assertTrue(rendered.contains("6.5%/minggu"))
        assertTrue(rendered.contains("KETENTUAN DENDA KETERLAMBATAN OTOMATIS"))
        assertTrue(rendered.indexOf("KETENTUAN DENDA") < rendered.indexOf("Demikian perjanjian"))
    }

    @Test
    fun thermalReceiptFormatterDisplaysDecimalRateAndAppliedPeriodCount() {
        val finalDue = dateMillis(2026, 6, 10)
        val rates = CalculatorRatePreferences(weeklyPercentPer7Days = 6.5)
        val base = sampleContract(
            frequency = InstallmentFrequency.WEEKLY,
            remainingBalance = 500_000L,
            finalDueDateMillis = finalDue
        )
        val calc = LatePenaltyEngine.evaluate(base, rates, dateMillis(2026, 6, 18))!! // 2 weeks overdue
        val penalized = LatePenaltyEngine.applyToContract(base, calc)
        val entry = CashflowEntry(
            id = "pay_1",
            creditId = base.id,
            receiptNumber = "KW-20260618-001",
            customerName = base.customerName,
            productName = base.productName,
            installmentNumber = 1L,
            totalInstallments = penalized.totalInstallments,
            amount = 100_000L,
            remainingAfterPayment = penalized.remainingBalance - 100_000L,
            paidAtMillis = dateMillis(2026, 6, 18)
        )
        val preview = ThermalReceiptFormatter.buildPlainTextReceipt(
            entry = entry,
            profile = UserProfile(storeName = "Toko Makmur"),
            relatedCredit = penalized
        )
        assertTrue("Expected recurring weekly penalty label in preview:\n$preview", preview.contains("Denda 6.5%/minggu x2"))
    }
}
