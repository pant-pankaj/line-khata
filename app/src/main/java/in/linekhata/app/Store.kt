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
data class Payment(val id: Long, val amount: Long, val date: String, val mode: String)

class Store(context: Context, name: String = "linekhata.db") : SQLiteOpenHelper(context, name, null, 1) {
    override fun onConfigure(db: SQLiteDatabase) = db.setForeignKeyConstraintsEnabled(true)

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE customers(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, phone TEXT NOT NULL, area TEXT NOT NULL, plan TEXT NOT NULL, fee INTEGER NOT NULL, old_due INTEGER NOT NULL, active INTEGER NOT NULL, last_charged TEXT NOT NULL)")
        db.execSQL("CREATE TABLE charges(id INTEGER PRIMARY KEY AUTOINCREMENT, customer_id INTEGER NOT NULL REFERENCES customers(id) ON DELETE CASCADE, month TEXT NOT NULL, amount INTEGER NOT NULL, UNIQUE(customer_id, month))")
        db.execSQL("CREATE TABLE payments(id INTEGER PRIMARY KEY AUTOINCREMENT, customer_id INTEGER NOT NULL REFERENCES customers(id) ON DELETE CASCADE, amount INTEGER NOT NULL, date TEXT NOT NULL, mode TEXT NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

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

    private val tables = mapOf(
        "customers" to listOf("id", "name", "phone", "area", "plan", "fee", "old_due", "active", "last_charged"),
        "charges" to listOf("id", "customer_id", "month", "amount"),
        "payments" to listOf("id", "customer_id", "amount", "date", "mode"),
    )

    fun export(): String {
        val root = JSONObject().put("app", "linekhata").put("version", 1)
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
        require(root.getString("app") == "linekhata" && root.getInt("version") == 1)
        tx { db ->
            tables.keys.reversed().forEach { db.delete(it, null, null) }
            tables.forEach { (table, cols) ->
                val rows = root.getJSONArray(table)
                for (i in 0 until rows.length()) {
                    val o = rows.getJSONObject(i)
                    db.insertOrThrow(table, null, ContentValues().apply { cols.forEach { put(it, o.getString(it)) } })
                }
            }
        }
    }
}
