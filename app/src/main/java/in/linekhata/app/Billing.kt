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

    /** Minimal CSV reader: commas, quoted fields, doubled quotes. A header row starting with "name" is skipped. */
    fun parseCsv(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        val s = text.removePrefix("\uFEFF")
        fun endRow() {
            row.add(cell.toString()); cell.clear()
            if (row.any { it.isNotBlank() }) rows.add(row)
            row = mutableListOf()
        }
        while (i < s.length) {
            val c = s[i]
            when {
                quoted && c == '"' && s.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
                c == '"' && (quoted || cell.isEmpty()) -> quoted = !quoted
                !quoted && c == ',' -> { row.add(cell.toString()); cell.clear() }
                !quoted && c == '\n' -> endRow()
                c != '\r' -> cell.append(c)
            }
            i++
        }
        endRow()
        return if (rows.firstOrNull()?.firstOrNull()?.trim()?.lowercase() == "name") rows.drop(1) else rows
    }

    /** Quotes every cell and stops spreadsheet apps treating typed text as a formula. */
    fun csvLine(cells: List<Any>): String = cells.joinToString(",") { v ->
        var t = v.toString()
        if (v is String && t.firstOrNull() in listOf('=', '+', '-', '@')) t = "'$t"
        "\"" + t.replace("\"", "\"\"") + "\""
    }
}
