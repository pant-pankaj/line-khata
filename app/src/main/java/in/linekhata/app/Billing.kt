package `in`.linekhata.app

import java.time.YearMonth

/** Pure billing rules, unit tested. Amounts are whole rupees. */
object Billing {
    /** Months to charge: after [lastCharged] up to and including [now]. */
    fun monthsToCharge(lastCharged: YearMonth, now: YearMonth): List<YearMonth> =
        generateSequence(lastCharged.plusMonths(1)) { it.plusMonths(1) }
            .takeWhile { !it.isAfter(now) }.toList()

    fun balance(oldDue: Long, charged: Long, paid: Long) = oldDue + charged - paid

    fun parseAmount(text: String): Long? = text.trim().toLongOrNull()?.takeIf { it in 0..10_000_000 }

    /** Returns a wa.me number with the India code, or null when not usable. */
    fun whatsappNumber(phone: String): String? {
        val d = phone.filter { it.isDigit() }.trimStart('0')
        return when {
            d.length == 10 -> "91$d"
            d.length in 11..15 -> d
            else -> null
        }
    }
}
