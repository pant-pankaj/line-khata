package `in`.linekhata.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.YearMonth

@RunWith(AndroidJUnit4::class)
class FlowTest {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun addCustomerAndCollectPayment() {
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
}
