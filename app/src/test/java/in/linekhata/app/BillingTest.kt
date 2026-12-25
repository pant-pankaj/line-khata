package `in`.linekhata.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.YearMonth

class BillingTest {
    @Test fun chargesEveryMissedMonthAcrossYears() = assertEquals(
        listOf(YearMonth.of(2026, 12), YearMonth.of(2027, 1)),
        Billing.monthsToCharge(YearMonth.of(2026, 11), YearMonth.of(2027, 1)),
    )
    @Test fun neverChargesTwice() {
        assertEquals(emptyList<YearMonth>(), Billing.monthsToCharge(YearMonth.of(2026, 12), YearMonth.of(2026, 12)))
        assertEquals(emptyList<YearMonth>(), Billing.monthsToCharge(YearMonth.of(2027, 1), YearMonth.of(2026, 12)))
    }
    @Test fun balanceCanBeAdvance() = assertEquals(-100L, Billing.balance(0, 500, 600))
    @Test fun amounts() {
        assertEquals(500L, Billing.parseAmount(" 500 "))
        assertNull(Billing.parseAmount("-1"))
        assertNull(Billing.parseAmount("1.5"))
    }
    @Test fun numbers() {
        assertEquals("919812345678", Billing.whatsappNumber("98123 45678"))
        assertEquals("919812345678", Billing.whatsappNumber("+91 98123-45678"))
        assertNull(Billing.whatsappNumber("123"))
    }
    @Test fun csv() {
        assertEquals(listOf(listOf("A, B", "say \"hi\"")), Billing.parseCsv("name,x\r\n\"A, B\",\"say \"\"hi\"\"\"\r\n"))
        assertEquals("\"'=1+1\",\"-5\"", Billing.csvLine(listOf("=1+1", -5L)))
    }
}
