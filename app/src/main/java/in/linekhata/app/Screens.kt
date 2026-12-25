package `in`.linekhata.app

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

private val TABS = listOf(
    Triple("home", R.string.tab_home, Icons.Filled.Home),
    Triple("customers", R.string.tab_customers, Icons.Filled.Person),
    Triple("payments", R.string.tab_payments, Icons.Filled.ShoppingCart),
    Triple("reports", R.string.tab_reports, Icons.Filled.DateRange),
    Triple("more", R.string.tab_more, Icons.Filled.Menu),
)

/** Tabs sit at the bottom; every other screen opens above a tab and returns to it. */
@Composable
fun App(store: Store, refresh: Int, changed: () -> Unit) {
    var tab by rememberSaveable { mutableStateOf("home") }
    var page by rememberSaveable { mutableStateOf("") }
    var id by rememberSaveable { mutableLongStateOf(0L) }
    val customers = remember(refresh) { store.customers() }
    val current = customers.firstOrNull { it.id == id }
    val back = { page = if (page == "edit" && id != 0L) "view" else "" }
    val open: (Long) -> Unit = { id = it; page = "view" }
    BackHandler(page.isNotEmpty() || tab != "home") { if (page.isNotEmpty()) back() else tab = "home" }
    Scaffold(
        bottomBar = {
            if (page.isEmpty()) Column {
                BannerAd()
                NavigationBar {
                    TABS.forEach { (key, label, icon) ->
                        NavigationBarItem(tab == key, { tab = key }, { Icon(icon, null) },
                            label = { Text(stringResource(label), maxLines = 1, softWrap = false, fontSize = 10.sp, letterSpacing = 0.sp) }, modifier = Modifier.testTag("tab_$key"))
                    }
                }
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).consumeWindowInsets(padding).fillMaxSize()) {
            when {
                page == "settings" -> SettingsScreen(store, changed, back)
                page == "edit" -> EditScreen(current, remember(refresh) { store.plans() }, back) { c, billNow ->
                    id = store.save(c, billNow); changed(); page = "view"
                }
                page == "view" && current != null -> CustomerScreen(store, current, refresh, changed, onEdit = { page = "edit" }, onBack = back)
                page == "plans" -> PlansScreen(store, refresh, changed, back)
                page == "expenses" -> ExpensesScreen(store, refresh, changed, back)
                page == "complaints" -> ComplaintsScreen(store, refresh, changed, back)
                page == "bulk" -> BulkScreen(customers, back)
                tab == "customers" -> CustomersTab(customers, open) { id = 0; page = "edit" }
                tab == "payments" -> PaymentsTab(store, customers, refresh)
                tab == "reports" -> ReportsTab(store, customers, refresh)
                tab == "more" -> MoreTab(store, changed) { page = it }
                else -> Dashboard(store, customers, refresh, open) { page = it }
            }
        }
    }
}

@Composable
private fun TabColumn(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall)
        content()
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Card(if (onClick != null) modifier.clickable(onClick = onClick) else modifier) {
        Column(Modifier.padding(14.dp).fillMaxWidth()) {
            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 2)
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun Bar(label: String, value: Long, max: Long) {
    Column {
        Row {
            Text(label, Modifier.weight(1f))
            Text("₹$value", fontWeight = FontWeight.Bold)
        }
        Box(Modifier.fillMaxWidth().height(8.dp).background(MaterialTheme.colorScheme.surfaceVariant)) {
            if (value > 0) Box(Modifier.fillMaxWidth(value.toFloat() / max.coerceAtLeast(1)).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
        }
    }
}

private fun monthName(month: YearMonth): String = month.format(DateTimeFormatter.ofPattern("MMM yyyy"))

@Composable
private fun MonthPicker(month: YearMonth, onChange: (YearMonth) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        val previous = stringResource(R.string.prev)
        val next = stringResource(R.string.next)
        TextButton({ onChange(month.minusMonths(1)) }, Modifier.semantics { contentDescription = previous }) {
            Text("‹", style = MaterialTheme.typography.headlineMedium)
        }
        Text(monthName(month), Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
        TextButton({ onChange(month.plusMonths(1)) }, Modifier.semantics { contentDescription = next }, enabled = month.isBefore(YearMonth.now())) {
            Text("›", style = MaterialTheme.typography.headlineMedium)
        }
    }
}

@Composable
private fun Dashboard(store: Store, customers: List<Customer>, refresh: Int, onOpen: (Long) -> Unit, onPage: (String) -> Unit) {
    val now = YearMonth.now()
    val history = remember(refresh) { (5 downTo 0).map { now.minusMonths(it.toLong()) }.map { it to store.collectedIn(it) } }
    val expenses = remember(refresh) { store.expensesIn(now).sumOf { it.amount } }
    val complaints = remember(refresh) { store.complaints().count { it.open } }
    val collected = history.last().second
    val owing = customers.filter { it.balance > 0 }
    TabColumn(prefs(LocalContext.current).getString("business", "").orEmpty().ifBlank { stringResource(R.string.app_name) }) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat(stringResource(R.string.total_due), "₹${owing.sumOf { it.balance }}", Modifier.weight(1f))
            Stat(stringResource(R.string.collected), "₹$collected", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat(stringResource(R.string.expenses), "₹$expenses", Modifier.weight(1f)) { onPage("expenses") }
            Stat(stringResource(R.string.net), "₹${collected - expenses}", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat(stringResource(R.string.active_customers), "${customers.count { it.active }}", Modifier.weight(1f))
            Stat(stringResource(R.string.open_complaints), "$complaints", Modifier.weight(1f)) { onPage("complaints") }
        }
        if (owing.isNotEmpty()) Button({ onPage("bulk") }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.bulk)) }
        Text(stringResource(R.string.last_six), style = MaterialTheme.typography.titleMedium)
        val max = history.maxOf { it.second }
        history.forEach { (month, value) -> Bar(monthName(month), value, max) }
        if (owing.isNotEmpty()) {
            Text(stringResource(R.string.top_dues), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.pending_customers, owing.size))
            owing.sortedByDescending { it.balance }.take(5).forEach { c ->
                Row(Modifier.fillMaxWidth().clickable { onOpen(c.id) }.padding(vertical = 8.dp)) {
                    Text(c.name, Modifier.weight(1f))
                    Text("₹${c.balance}", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun CustomersTab(customers: List<Customer>, onOpen: (Long) -> Unit, onAdd: () -> Unit) {
    var search by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("all") }
    var area by rememberSaveable { mutableStateOf("") }
    var byDue by rememberSaveable { mutableStateOf(false) }
    val areas = customers.map { it.area }.filter { it.isNotBlank() }.distinct().sorted()
    val shown = customers.filter { c ->
        when (filter) { "unpaid" -> c.balance > 0; "paid" -> c.balance <= 0; "inactive" -> !c.active; else -> true } &&
            (area.isEmpty() || area !in areas || c.area == area) &&
            listOf(c.name, c.phone, c.area).any { it.contains(search.trim(), ignoreCase = true) }
    }.let { list -> if (byDue) list.sortedByDescending { it.balance } else list }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.tab_customers), style = MaterialTheme.typography.titleLarge, maxLines = 1)
                Text("${shown.size}", style = MaterialTheme.typography.bodySmall)
            }
            Button(onAdd, Modifier.testTag("add")) { Text(stringResource(R.string.add_customer)) }
        }
        OutlinedTextField(search, { search = it }, label = { Text(stringResource(R.string.search)) }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("all" to R.string.all, "unpaid" to R.string.unpaid, "paid" to R.string.paid_filter, "inactive" to R.string.inactive)
                .forEach { (key, label) -> FilterChip(filter == key, { filter = key }, { Text(stringResource(label)) }) }
            FilterChip(byDue, { byDue = !byDue }, { Text(stringResource(R.string.sort_due)) })
        }
        if (areas.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(area !in areas, { area = "" }, { Text(stringResource(R.string.all_areas)) })
            areas.forEach { a -> FilterChip(area == a, { area = a }, { Text(a) }) }
        }
        LazyColumn(Modifier.weight(1f)) {
            if (customers.isEmpty()) item { Text(stringResource(R.string.empty), Modifier.padding(24.dp)) }
            items(shown, key = { it.id }) { c ->
                ListItem(
                    headlineContent = { Text(c.name) },
                    supportingContent = {
                        Text(listOf(c.area, c.plan, if (c.active) "" else stringResource(R.string.inactive)).filter { it.isNotBlank() }.joinToString(" · "))
                    },
                    trailingContent = { Text(balanceText(c.balance), color = if (c.balance > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable { onOpen(c.id) },
                )
                HorizontalDivider()
            }
        }
    }
}

private fun toast(context: Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

@Composable
private fun PaymentsTab(store: Store, customers: List<Customer>, refresh: Int) {
    val context = LocalContext.current
    var month by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    val list = remember(refresh, month) { store.paymentsIn(YearMonth.parse(month)) }
    val business = prefs(context).getString("business", "").orEmpty().ifBlank { stringResource(R.string.app_name) }
    val failed = stringResource(R.string.failed)
    TabColumn(stringResource(R.string.tab_payments)) {
        MonthPicker(YearMonth.parse(month)) { month = it.toString() }
        Stat(stringResource(R.string.month_total, list.sumOf { it.amount }),
            stringResource(R.string.by_mode, list.filter { it.mode != "UPI" }.sumOf { it.amount }, list.filter { it.mode == "UPI" }.sumOf { it.amount }))
        if (list.isEmpty()) Text(stringResource(R.string.no_records))
        list.forEach { p ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(p.name)
                    Text("${p.date} · ${stringResource(if (p.mode == "UPI") R.string.upi else R.string.cash)}", style = MaterialTheme.typography.bodySmall)
                }
                Text("₹${p.amount}", fontWeight = FontWeight.Bold)
                TextButton({
                    customers.firstOrNull { it.id == p.customerId }?.let { c ->
                        runCatching { Share.receipt(context, c, p, business) }.onFailure { toast(context, failed) }
                    }
                }) { Text(stringResource(R.string.receipt)) }
            }
            HorizontalDivider()
        }
    }
}

@Composable
private fun rememberCsvSaver(content: () -> String): (String) -> Unit {
    val context = LocalContext.current
    val done = stringResource(R.string.done)
    val failed = stringResource(R.string.failed)
    val latest by rememberUpdatedState(content)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) {
            val ok = runCatching {
                // The leading mark makes Excel read Hindi text correctly.
                context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(("\uFEFF" + latest()).toByteArray()) }
            }.isSuccess
            toast(context, if (ok) done else failed)
        }
    }
    return { launcher.launch(it) }
}

@Composable
private fun ReportsTab(store: Store, customers: List<Customer>, refresh: Int) {
    var month by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    val selected = YearMonth.parse(month)
    val payments = remember(refresh, month) { store.paymentsIn(selected) }
    val expenses = remember(refresh, month) { store.expensesIn(selected).sumOf { it.amount } }
    val noArea = stringResource(R.string.no_area)
    val dues = customers.filter { it.balance > 0 }.groupBy { it.area.ifBlank { noArea } }
        .mapValues { entry -> entry.value.sumOf { it.balance } }.toList().sortedByDescending { it.second }
    val saveDues = rememberCsvSaver {
        (listOf(Billing.csvLine(listOf("name", "phone", "area", "plan", "due"))) +
            customers.filter { it.balance > 0 }.map { Billing.csvLine(listOf(it.name, it.phone, it.area, it.plan, it.balance)) }).joinToString("\n")
    }
    val savePayments = rememberCsvSaver {
        (listOf(Billing.csvLine(listOf("date", "name", "amount", "mode"))) +
            store.paymentsIn(YearMonth.parse(month)).map { Billing.csvLine(listOf(it.date, it.name, it.amount, it.mode)) }).joinToString("\n")
    }
    TabColumn(stringResource(R.string.tab_reports)) {
        MonthPicker(selected) { month = it.toString() }
        val collected = payments.sumOf { it.amount }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat(stringResource(R.string.tab_payments), "₹$collected", Modifier.weight(1f))
            Stat(stringResource(R.string.expenses), "₹$expenses", Modifier.weight(1f))
            Stat(stringResource(R.string.net), "₹${collected - expenses}", Modifier.weight(1f))
        }
        Text(stringResource(R.string.area_dues), style = MaterialTheme.typography.titleMedium)
        if (dues.isEmpty()) Text(stringResource(R.string.no_records))
        dues.forEach { (name, value) -> Bar(name, value, dues.first().second) }
        Button({ saveDues("dues-${LocalDate.now()}.csv") }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.export_dues)) }
        OutlinedButton({ savePayments("payments-$month.csv") }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.export_payments)) }
    }
}

@Composable
private fun MoreTab(store: Store, changed: () -> Unit, onPage: (String) -> Unit) {
    val context = LocalContext.current
    val failed = stringResource(R.string.failed)
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                store.importCsv(context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() })
            }.onSuccess { toast(context, context.getString(R.string.imported, it)); changed() }
                .onFailure { toast(context, failed) }
        }
    }
    TabColumn(stringResource(R.string.tab_more)) {
        listOf("bulk" to R.string.bulk, "plans" to R.string.plans, "expenses" to R.string.expenses,
            "complaints" to R.string.complaints, "settings" to R.string.settings).forEach { (key, label) ->
            ListItem(headlineContent = { Text(stringResource(label)) }, trailingContent = { Text("›") },
                modifier = Modifier.clickable { onPage(key) }.testTag("open_$key"))
            HorizontalDivider()
        }
        OutlinedButton({ importer.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel")) }, Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.import_csv))
        }
        Text(stringResource(R.string.import_help), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Item(title: String, detail: String, action: String, onAction: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(title)
            Text(detail, style = MaterialTheme.typography.bodySmall)
        }
        TextButton(onAction) { Text(action) }
    }
    HorizontalDivider()
}

@Composable
private fun PlansScreen(store: Store, refresh: Int, changed: () -> Unit, onBack: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var fee by rememberSaveable { mutableStateOf("") }
    var doomed by remember { mutableStateOf<Long?>(null) }
    val plans = remember(refresh) { store.plans() }
    ScreenColumn(stringResource(R.string.plans), onBack) {
        Field(R.string.plan_name, name, "planName") { name = it }
        Field(R.string.fee, fee, "planFee", KeyboardType.Number) { fee = it }
        val value = Billing.parseAmount(fee)
        Button({ store.addPlan(name.trim(), value!!); name = ""; fee = ""; changed() }, enabled = name.isNotBlank() && value != null,
            modifier = Modifier.fillMaxWidth().testTag("addPlan")) { Text(stringResource(R.string.add_plan)) }
        plans.forEach { p -> Item(p.name, stringResource(R.string.per_month, p.fee), stringResource(R.string.delete)) { doomed = p.id } }
    }
    doomed?.let { id -> Confirm(R.string.delete_item_q, { doomed = null }) { store.remove("plans", id); doomed = null; changed() } }
}

@Composable
private fun ExpensesScreen(store: Store, refresh: Int, changed: () -> Unit, onBack: () -> Unit) {
    var title by rememberSaveable { mutableStateOf("") }
    var amount by rememberSaveable { mutableStateOf("") }
    var month by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    var doomed by remember { mutableStateOf<Long?>(null) }
    val list = remember(refresh, month) { store.expensesIn(YearMonth.parse(month)) }
    ScreenColumn(stringResource(R.string.expenses), onBack) {
        Field(R.string.expense_title, title, "expenseTitle") { title = it }
        Field(R.string.amount, amount, "expenseAmount", KeyboardType.Number) { amount = it }
        val value = Billing.parseAmount(amount)
        Button({ store.addExpense(title.trim(), value!!); title = ""; amount = ""; month = YearMonth.now().toString(); changed() },
            enabled = title.isNotBlank() && value != null && value > 0, modifier = Modifier.fillMaxWidth().testTag("addExpense")) {
            Text(stringResource(R.string.add_expense))
        }
        MonthPicker(YearMonth.parse(month)) { month = it.toString() }
        Text(stringResource(R.string.month_total, list.sumOf { it.amount }), fontWeight = FontWeight.Bold)
        list.forEach { e -> Item("₹${e.amount} · ${e.title}", e.date, stringResource(R.string.delete)) { doomed = e.id } }
    }
    doomed?.let { id -> Confirm(R.string.delete_item_q, { doomed = null }) { store.remove("expenses", id); doomed = null; changed() } }
}

@Composable
private fun ComplaintsScreen(store: Store, refresh: Int, changed: () -> Unit, onBack: () -> Unit) {
    val list = remember(refresh) { store.complaints() }
    ScreenColumn(stringResource(R.string.complaints), onBack) {
        if (list.isEmpty()) Text(stringResource(R.string.no_records))
        list.forEach { k ->
            Item("${k.name}: ${k.text}", if (k.open) k.date else "${k.date} · ${stringResource(R.string.solved)}",
                stringResource(if (k.open) R.string.resolve else R.string.delete)) {
                if (k.open) store.resolveComplaint(k.id) else store.remove("complaints", k.id)
                changed()
            }
        }
    }
}

/** One message per tap: the operator reviews and sends each in WhatsApp. */
@Composable
private fun BulkScreen(customers: List<Customer>, onBack: () -> Unit) {
    val context = LocalContext.current
    var sent by rememberSaveable { mutableStateOf(listOf<Long>()) }
    val business = prefs(context).getString("business", "").orEmpty().ifBlank { stringResource(R.string.app_name) }
    val upi = prefs(context).getString("upi", "").orEmpty()
    val failed = stringResource(R.string.failed)
    ScreenColumn(stringResource(R.string.bulk), onBack) {
        val owing = customers.filter { it.balance > 0 }.sortedByDescending { it.balance }
        if (owing.isEmpty()) Text(stringResource(R.string.no_records))
        owing.forEach { c ->
            Item(c.name, stringResource(R.string.due, c.balance), stringResource(if (c.id in sent) R.string.sent else R.string.send)) {
                runCatching { Share.reminder(context, c, business, upi) }
                    .onSuccess { sent = sent + c.id }.onFailure { toast(context, failed) }
            }
        }
    }
}
