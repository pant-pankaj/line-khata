package `in`.linekhata.app

import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.YearMonth

@RunWith(AndroidJUnit4::class)
class FlowTest {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun addCustomerAndCollectPayment() {
        app.onNodeWithTag("tab_customers").performClick()
        app.onNodeWithTag("add").performClick()
        app.onNodeWithTag("name").performTextInput("Test Customer")
        app.onNodeWithTag("fee").performScrollTo().performTextInput("500")
        app.onNodeWithTag("save").performScrollTo().performClick()
        app.onNodeWithTag("balance").assertTextContains("500", substring = true)
        app.onNodeWithTag("amount").performScrollTo().performTextInput("500")
        app.onNodeWithTag("collect").performScrollTo().performClick()
        app.onNodeWithTag("balance").assertTextEquals(context.getString(R.string.paid))
    }

    @Test fun backupRestoresAndBadFileChangesNothing() {
        context.deleteDatabase("test.db")
        val store = Store(context, "test.db")
        val now = YearMonth.of(2026, 1)
        val id = store.save(Customer(name = "A", phone = "", area = "", plan = "", fee = 300, oldDue = 100, active = true), true, now)
        store.chargeDueMonths(YearMonth.of(2026, 3))
        store.pay(id, 250, "CASH")
        val saved = store.export()
        store.delete(id)
        store.restore(saved)
        assertEquals(750L, store.customers().single().balance)
        runCatching { store.restore("""{"app":"linekhata","version":1,"customers":[{}]}""") }
        assertEquals(750L, store.customers().single().balance)
        store.close()
    }

    private fun shot(name: String) {
        app.waitForIdle()
        val dir = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun everyScreenOpens() {
        val store = Store(context)
        listOf(Triple("Ramesh Kumar", "Civil Lines", 500L), Triple("Sunita Devi", "Station Road", 700L), Triple("Imran Ali", "Civil Lines", 400L))
            .forEach { (name, area, fee) ->
                store.save(Customer(name = name, phone = "9800000000", area = area, plan = "50 Mbps", fee = fee, oldDue = 200, active = true), true)
            }
        store.pay(store.customers().first().id, 300, "UPI")
        store.addExpense("Fibre cable", 250)
        store.addPlan("50 Mbps", 500)
        store.addComplaint(store.customers().first().id, "No signal since morning")
        store.close()
        app.activityRule.scenario.recreate()
        listOf("home", "customers", "payments", "reports", "more").forEach {
            app.onNodeWithTag("tab_$it").performClick()
            shot(it)
        }
        listOf("bulk", "plans", "expenses", "complaints", "settings").forEach {
            app.onNodeWithTag("tab_more").performClick()
            app.onNodeWithTag("open_$it").performScrollTo().performClick()
            shot(it)
            InstrumentationRegistry.getInstrumentation().runOnMainSync { app.activity.onBackPressedDispatcher.onBackPressed() }
        }
    }

    @Test fun csvImportAddsOnlyValidRows() {
        context.deleteDatabase("csv.db")
        val store = Store(context, "csv.db")
        assertEquals(1, store.importCsv("name,phone,area,plan,fee,old_due\n\"Rao, K\",9800000000,A,P,500,\nBad,1,A,P,abc,0\n"))
        assertEquals("Rao, K", store.customers().single().name)
        store.close()
    }
}
