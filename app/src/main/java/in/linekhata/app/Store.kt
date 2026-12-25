package `in`.linekhata.app

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth

data class Customer(
    val id: Long = 0, val name: String, val phone: String, val area: String, val plan: String,
    val fee: Long, val oldDue: Long, val active: Boolean, val balance: Long = 0,
)
data class Payment(val id: Long, val amount: Long, val date: String, val mode: String, val customerId: Long = 0, val name: String = "")
data class Plan(val id: Long, val name: String, val fee: Long)
data class Expense(val id: Long, val title: String, val amount: Long, val date: String)
data class Complaint(val id: Long, val customerId: Long, val name: String, val text: String, val date: String, val open: Boolean)
data class Entry(val label: String, val amount: Long, val isCharge: Boolean)

class Store(context: Context, name: String = "linekhata.db") : SQLiteOpenHelper(context, name, null, 2) {
    override fun onConfigure(db: SQLiteDatabase) = db.setForeignKeyConstraintsEnabled(true)

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE customers(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, phone TEXT NOT NULL, area TEXT NOT NULL, plan TEXT NOT NULL, fee INTEGER NOT NULL, old_due INTEGER NOT NULL, active INTEGER NOT NULL, last_charged TEXT NOT NULL)")
        db.execSQL("CREATE TABLE charges(id INTEGER PRIMARY KEY AUTOINCREMENT, customer_id INTEGER NOT NULL REFERENCES customers(id) ON DELETE CASCADE, month TEXT NOT NULL, amount INTEGER NOT NULL, UNIQUE(customer_id, month))")
        db.execSQL("CREATE TABLE payments(id INTEGER PRIMARY KEY AUTOINCREMENT, customer_id INTEGER NOT NULL REFERENCES customers(id) ON DELETE CASCADE, amount INTEGER NOT NULL, date TEXT NOT NULL, mode TEXT NOT NULL)")
        createExtras(db)
    }

    private fun createExtras(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE plans(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, fee INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE expenses(id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, amount INTEGER NOT NULL, date TEXT NOT NULL)")
        db.execSQL("CREATE TABLE complaints(id INTEGER PRIMARY KEY AUTOINCREMENT, customer_id INTEGER NOT NULL REFERENCES customers(id) ON DELETE CASCADE, text TEXT NOT NULL, date TEXT NOT NULL, open INTEGER NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createExtras(db)
    }

    private inline fun <T> tx(block: (SQLiteDatabase) -> T): T {
        val db = writableDatabase
        db.beginTransaction()
        try { return block(db).also { db.setTransactionSuccessful() } } finally { db.endTransaction() }
    }

    private fun <T> query(sql: String, vararg args: Any, map: (Cursor) -> T): List<T> =
        readableDatabase.rawQuery(sql, args.map { it.toString() }.toTypedArray()).use { c ->
            buildList { while (c.moveToNext()) add(map(c)) }
        }

    private fun charge(db: SQLiteDatabase, id: Long, month: YearMonth, amount: Long) {
        db.insertWithOnConflict("charges", null, ContentValues().apply {
            put("customer_id", id); put("month", month.toString()); put("amount", amount)
        }, SQLiteDatabase.CONFLICT_IGNORE)
    }

    /** Adds the monthly fee for every month not yet charged. A fee change affects only later months. */
    fun chargeDueMonths(now: YearMonth = YearMonth.now()) = tx { db ->
        query("SELECT id, fee, active, last_charged FROM customers") {
            listOf(it.getLong(0), it.getLong(1), it.getLong(2), it.getString(3))
        }.forEach { row ->
            val id = row[0] as Long
            val months = Billing.monthsToCharge(YearMonth.parse(row[3] as String), now)
            if (months.isNotEmpty()) {
                if (row[2] as Long == 1L) months.forEach { charge(db, id, it, row[1] as Long) }
                db.execSQL("UPDATE customers SET last_charged=? WHERE id=?", arrayOf<Any>(now.toString(), id))
            }
        }
    }

    private fun values(c: Customer) = ContentValues().apply {
        put("name", c.name); put("phone", c.phone); put("area", c.area); put("plan", c.plan)
        put("fee", c.fee); put("old_due", c.oldDue); put("active", if (c.active) 1 else 0)
    }

    fun save(c: Customer, billNow: Boolean, now: YearMonth = YearMonth.now()): Long = tx { db ->
        if (c.id == 0L) {
            val id = db.insertOrThrow("customers", null, values(c).apply { put("last_charged", now.toString()) })
            if (billNow && c.active) charge(db, id, now, c.fee)
            id
        } else {
            db.update("customers", values(c), "id=?", arrayOf(c.id.toString()))
            c.id
        }
    }

    fun customers(): List<Customer> = query(
        "SELECT id,name,phone,area,plan,fee,old_due,active," +
            "(SELECT COALESCE(SUM(amount),0) FROM charges WHERE customer_id=customers.id)," +
            "(SELECT COALESCE(SUM(amount),0) FROM payments WHERE customer_id=customers.id) " +
            "FROM customers ORDER BY name COLLATE NOCASE",
    ) {
        Customer(it.getLong(0), it.getString(1), it.getString(2), it.getString(3), it.getString(4),
            it.getLong(5), it.getLong(6), it.getInt(7) == 1,
            Billing.balance(it.getLong(6), it.getLong(8), it.getLong(9)))
    }

    fun delete(id: Long) { writableDatabase.delete("customers", "id=?", arrayOf(id.toString())) }

    fun pay(customerId: Long, amount: Long, mode: String, date: LocalDate = LocalDate.now()) {
        require(amount > 0)
        writableDatabase.insertOrThrow("payments", null, ContentValues().apply {
            put("customer_id", customerId); put("amount", amount); put("date", date.toString()); put("mode", mode)
        })
    }

    fun payments(customerId: Long): List<Payment> =
        query("SELECT id,amount,date,mode FROM payments WHERE customer_id=? ORDER BY date DESC, id DESC", customerId) {
            Payment(it.getLong(0), it.getLong(1), it.getString(2), it.getString(3))
        }

    fun deletePayment(id: Long) { writableDatabase.delete("payments", "id=?", arrayOf(id.toString())) }

    fun collectedIn(month: YearMonth = YearMonth.now()): Long =
        query("SELECT COALESCE(SUM(amount),0) FROM payments WHERE date LIKE ?", "$month%") { it.getLong(0) }.first()

    fun paymentsIn(month: YearMonth): List<Payment> = query(
        "SELECT p.id,p.amount,p.date,p.mode,c.id,c.name FROM payments p JOIN customers c ON c.id=p.customer_id WHERE p.date LIKE ? ORDER BY p.date DESC, p.id DESC", "$month%",
    ) { Payment(it.getLong(0), it.getLong(1), it.getString(2), it.getString(3), it.getLong(4), it.getString(5)) }

    fun statement(c: Customer): List<Entry> = (
        query("SELECT month, amount FROM charges WHERE customer_id=?", c.id) { Entry(it.getString(0), it.getLong(1), true) } +
            payments(c.id).map { Entry(it.date, it.amount, false) }
        ).sortedByDescending { it.label }

    fun plans(): List<Plan> = query("SELECT id,name,fee FROM plans ORDER BY fee") { Plan(it.getLong(0), it.getString(1), it.getLong(2)) }
    fun addPlan(name: String, fee: Long) {
        writableDatabase.insertOrThrow("plans", null, ContentValues().apply { put("name", name); put("fee", fee) })
    }

    fun expensesIn(month: YearMonth): List<Expense> =
        query("SELECT id,title,amount,date FROM expenses WHERE date LIKE ? ORDER BY date DESC, id DESC", "$month%") {
            Expense(it.getLong(0), it.getString(1), it.getLong(2), it.getString(3))
        }
    fun addExpense(title: String, amount: Long, date: LocalDate = LocalDate.now()) {
        writableDatabase.insertOrThrow("expenses", null, ContentValues().apply {
            put("title", title); put("amount", amount); put("date", date.toString())
        })
    }

    fun complaints(): List<Complaint> = query(
        "SELECT k.id,c.id,c.name,k.text,k.date,k.open FROM complaints k JOIN customers c ON c.id=k.customer_id ORDER BY k.open DESC, k.id DESC",
    ) { Complaint(it.getLong(0), it.getLong(1), it.getString(2), it.getString(3), it.getString(4), it.getInt(5) == 1) }
    fun addComplaint(customerId: Long, text: String, date: LocalDate = LocalDate.now()) {
        writableDatabase.insertOrThrow("complaints", null, ContentValues().apply {
            put("customer_id", customerId); put("text", text); put("date", date.toString()); put("open", 1)
        })
    }
    fun resolveComplaint(id: Long) {
        writableDatabase.execSQL("UPDATE complaints SET open=0 WHERE id=?", arrayOf<Any>(id))
    }

    /** [table] is one of the fixed names used by the screens. */
    fun remove(table: String, id: Long) {
        require(table in tables.keys)
        writableDatabase.delete(table, "id=?", arrayOf(id.toString()))
    }

    /** Imports rows of name,phone,area,plan,fee,old_due. Returns how many were added. */
    fun importCsv(text: String): Int = tx { _ ->
        var added = 0
        Billing.parseCsv(text).forEach { row ->
            val name = row.getOrElse(0) { "" }.trim()
            val fee = Billing.parseAmount(row.getOrElse(4) { "" })
            val old = row.getOrElse(5) { "" }.ifBlank { "0" }.let { Billing.parseAmount(it) }
            if (name.isNotEmpty() && fee != null && old != null) {
                save(Customer(name = name, phone = row.getOrElse(1) { "" }.trim(), area = row.getOrElse(2) { "" }.trim(),
                    plan = row.getOrElse(3) { "" }.trim(), fee = fee, oldDue = old, active = true), billNow = true)
                added++
            }
        }
        added
    }

    private val tables = mapOf(
        "customers" to listOf("id", "name", "phone", "area", "plan", "fee", "old_due", "active", "last_charged"),
        "charges" to listOf("id", "customer_id", "month", "amount"),
        "payments" to listOf("id", "customer_id", "amount", "date", "mode"),
        "plans" to listOf("id", "name", "fee"),
        "expenses" to listOf("id", "title", "amount", "date"),
        "complaints" to listOf("id", "customer_id", "text", "date", "open"),
    )

    fun export(): String {
        val root = JSONObject().put("app", "linekhata").put("version", 2)
        tables.forEach { (table, cols) ->
            val rows = JSONArray()
            query("SELECT ${cols.joinToString(",")} FROM $table") { c ->
                JSONObject().also { o -> cols.forEachIndexed { i, name -> o.put(name, c.getString(i)) } }
            }.forEach { rows.put(it) }
            root.put(table, rows)
        }
        return root.toString()
    }

    /** All or nothing: a bad file leaves the current data unchanged. */
    fun restore(json: String) {
        val root = JSONObject(json)
        require(root.getString("app") == "linekhata" && root.getInt("version") in 1..2)
        tx { db ->
            tables.keys.reversed().forEach { db.delete(it, null, null) }
            for ((table, cols) in tables) {
                // Version 1 backups have only the first three tables.
                val rows = if (root.getInt("version") == 1) root.optJSONArray(table) ?: continue else root.getJSONArray(table)
                for (i in 0 until rows.length()) {
                    val o = rows.getJSONObject(i)
                    db.insertOrThrow(table, null, ContentValues().apply { cols.forEach { put(it, o.getString(it)) } })
                }
            }
        }
    }
}
