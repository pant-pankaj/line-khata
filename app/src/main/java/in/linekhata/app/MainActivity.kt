package `in`.linekhata.app

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    private lateinit var store: Store
    private var refresh by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        store = Store(applicationContext)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFF00695C), secondaryContainer = Color(0xFFB2DFDB))) {
                Surface(Modifier.fillMaxSize()) { App(store, refresh) { refresh++ } }
            }
        }
        Ads.start(this)
    }

    override fun onResume() {
        super.onResume()
        store.chargeDueMonths()
        refresh++
    }

    override fun onDestroy() {
        store.close()
        super.onDestroy()
    }
}

/** screen: "home", "settings", "view", "edit". id 0 with "edit" means a new customer. */
@Composable
private fun App(store: Store, refresh: Int, changed: () -> Unit) {
    var screen by rememberSaveable { mutableStateOf("home") }
    var id by rememberSaveable { mutableLongStateOf(0L) }
    val customers = remember(refresh) { store.customers() }
    val current = customers.firstOrNull { it.id == id }
    BackHandler(screen != "home") { screen = if (screen == "edit" && id != 0L) "view" else "home" }
    Box(Modifier.safeDrawingPadding().fillMaxSize()) {
        when {
            screen == "settings" -> SettingsScreen(store, changed) { screen = "home" }
            screen == "edit" -> EditScreen(current, { screen = if (current != null) "view" else "home" }) { c, billNow ->
                id = store.save(c, billNow); changed(); screen = "view"
            }
            screen == "view" && current != null -> CustomerScreen(store, current, refresh, changed,
                onEdit = { screen = "edit" }, onBack = { screen = "home" })
            else -> HomeScreen(store, customers, refresh,
                onOpen = { id = it; screen = "view" },
                onAdd = { id = 0; screen = "edit" },
                onSettings = { screen = "settings" })
        }
    }
}

@Composable
private fun balanceText(balance: Long) = when {
    balance > 0 -> stringResource(R.string.due, balance)
    balance < 0 -> stringResource(R.string.advance, -balance)
    else -> stringResource(R.string.paid)
}

@Composable
private fun HomeScreen(store: Store, customers: List<Customer>, refresh: Int, onOpen: (Long) -> Unit, onAdd: () -> Unit, onSettings: () -> Unit) {
    var search by rememberSaveable { mutableStateOf("") }
    var unpaidOnly by rememberSaveable { mutableStateOf(false) }
    val collected = remember(refresh) { store.collectedIn() }
    val shown = customers.filter { c ->
        (!unpaidOnly || c.balance > 0) && listOf(c.name, c.phone, c.area).any { it.contains(search.trim(), ignoreCase = true) }
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            TextButton(onSettings) { Text(stringResource(R.string.settings)) }
        }
        Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Row(Modifier.padding(16.dp)) {
                listOf(R.string.total_due to customers.sumOf { it.balance.coerceAtLeast(0) }, R.string.collected to collected).forEach { (label, value) ->
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(label), style = MaterialTheme.typography.labelMedium)
                        Text("₹$value", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        OutlinedTextField(search, { search = it }, label = { Text(stringResource(R.string.search)) }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(!unpaidOnly, { unpaidOnly = false }, { Text(stringResource(R.string.all)) })
            FilterChip(unpaidOnly, { unpaidOnly = true }, { Text(stringResource(R.string.unpaid)) })
            Spacer(Modifier.weight(1f))
            Button(onAdd, Modifier.testTag("add")) { Text(stringResource(R.string.add_customer)) }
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
        BannerAd()
    }
}

@Composable
private fun Field(label: Int, value: String, tag: String, type: KeyboardType = KeyboardType.Text, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, label = { Text(stringResource(label)) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = type), modifier = Modifier.fillMaxWidth().testTag(tag))
}

@Composable
private fun Toggle(label: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(label), Modifier.weight(1f))
        Switch(checked, onChange)
    }
}

@Composable
private fun ScreenColumn(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TextButton(onBack) { Text("← " + stringResource(R.string.back)) }
        Text(title, style = MaterialTheme.typography.headlineSmall)
        content()
    }
}

@Composable
private fun EditScreen(c: Customer?, onBack: () -> Unit, onSave: (Customer, Boolean) -> Unit) {
    var name by rememberSaveable { mutableStateOf(c?.name ?: "") }
    var phone by rememberSaveable { mutableStateOf(c?.phone ?: "") }
    var area by rememberSaveable { mutableStateOf(c?.area ?: "") }
    var plan by rememberSaveable { mutableStateOf(c?.plan ?: "") }
    var fee by rememberSaveable { mutableStateOf(c?.fee?.toString() ?: "") }
    var oldDue by rememberSaveable { mutableStateOf(c?.oldDue?.toString() ?: "") }
    var active by rememberSaveable { mutableStateOf(c?.active ?: true) }
    var billNow by rememberSaveable { mutableStateOf(true) }
    val feeValue = Billing.parseAmount(fee)
    val oldValue = if (oldDue.isBlank()) 0L else Billing.parseAmount(oldDue)
    ScreenColumn(stringResource(if (c == null) R.string.add_customer else R.string.edit_customer), onBack) {
        Field(R.string.name, name, "name") { name = it }
        Field(R.string.phone, phone, "phone", KeyboardType.Phone) { phone = it }
        Field(R.string.area, area, "area") { area = it }
        Field(R.string.plan, plan, "plan") { plan = it }
        Field(R.string.fee, fee, "fee", KeyboardType.Number) { fee = it }
        Field(R.string.old_due, oldDue, "oldDue", KeyboardType.Number) { oldDue = it }
        Toggle(R.string.active, active) { active = it }
        if (c == null) Toggle(R.string.bill_now, billNow) { billNow = it }
        Button(
            { onSave(Customer(c?.id ?: 0, name.trim(), phone.trim(), area.trim(), plan.trim(), feeValue!!, oldValue!!, active), billNow) },
            enabled = name.isNotBlank() && feeValue != null && oldValue != null,
            modifier = Modifier.fillMaxWidth().testTag("save"),
        ) { Text(stringResource(R.string.save)) }
    }
}

@Composable
private fun Confirm(text: Int, onNo: () -> Unit, onYes: () -> Unit) {
    AlertDialog(onDismissRequest = onNo, text = { Text(stringResource(text)) },
        confirmButton = { TextButton(onYes) { Text(stringResource(R.string.done)) } },
        dismissButton = { TextButton(onNo) { Text(stringResource(R.string.cancel)) } })
}

private fun prefs(context: android.content.Context) = context.getSharedPreferences("settings", 0)

@Composable
private fun CustomerScreen(store: Store, c: Customer, refresh: Int, changed: () -> Unit, onEdit: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val payments = remember(refresh, c.id) { store.payments(c.id) }
    val business = prefs(context).getString("business", "").orEmpty().ifBlank { stringResource(R.string.app_name) }
    var amount by rememberSaveable { mutableStateOf("") }
    var upi by rememberSaveable { mutableStateOf(false) }
    var deleteCustomer by remember { mutableStateOf(false) }
    var deletePayment by remember { mutableStateOf<Long?>(null) }
    val failed = stringResource(R.string.failed)
    fun safely(action: () -> Unit) {
        runCatching(action).onFailure { Toast.makeText(context, failed, Toast.LENGTH_LONG).show() }
    }
    ScreenColumn(c.name, onBack) {
        Text(listOf(c.phone, c.area, c.plan).filter { it.isNotBlank() }.joinToString(" · "))
        Text(balanceText(c.balance), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.testTag("balance"))
        Field(R.string.amount, amount, "amount", KeyboardType.Number) { amount = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!upi, { upi = false }, { Text(stringResource(R.string.cash)) })
            FilterChip(upi, { upi = true }, { Text(stringResource(R.string.upi)) })
        }
        val value = Billing.parseAmount(amount)
        Button({ store.pay(c.id, value!!, if (upi) "UPI" else "CASH", LocalDate.now()); amount = ""; changed() },
            enabled = value != null && value > 0, modifier = Modifier.fillMaxWidth().testTag("collect")) {
            Text(stringResource(R.string.collect))
        }
        if (c.balance > 0) OutlinedButton({ safely { Share.reminder(context, c, business, prefs(context).getString("upi", "").orEmpty()) } },
            Modifier.fillMaxWidth()) { Text(stringResource(R.string.remind)) }
        Row {
            TextButton(onEdit) { Text(stringResource(R.string.edit_customer)) }
            TextButton({ deleteCustomer = true }) { Text(stringResource(R.string.delete)) }
        }
        Text(stringResource(R.string.payments), style = MaterialTheme.typography.titleMedium)
        payments.forEach { p ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("₹${p.amount}", fontWeight = FontWeight.Bold)
                    Text("${p.date} · ${stringResource(if (p.mode == "UPI") R.string.upi else R.string.cash)}", style = MaterialTheme.typography.bodySmall)
                }
                TextButton({ safely { Share.receipt(context, c, p, business) } }) { Text(stringResource(R.string.receipt)) }
                TextButton({ deletePayment = p.id }) { Text(stringResource(R.string.delete)) }
            }
            HorizontalDivider()
        }
    }
    if (deleteCustomer) Confirm(R.string.delete_customer_q, { deleteCustomer = false }) {
        deleteCustomer = false; store.delete(c.id); changed(); onBack()
    }
    deletePayment?.let { pid ->
        Confirm(R.string.delete_payment_q, { deletePayment = null }) { store.deletePayment(pid); deletePayment = null; changed() }
    }
}

@Composable
private fun SettingsScreen(store: Store, changed: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    var business by rememberSaveable { mutableStateOf(prefs(context).getString("business", "").orEmpty()) }
    var upi by rememberSaveable { mutableStateOf(prefs(context).getString("upi", "").orEmpty()) }
    var restoreAsk by remember { mutableStateOf(false) }
    val done = stringResource(R.string.done)
    val failed = stringResource(R.string.failed)
    fun report(result: Result<*>) = Toast.makeText(context, if (result.isSuccess) done else failed, Toast.LENGTH_LONG).show()
    val backup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) report(runCatching {
            context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(store.export().toByteArray()) }
        })
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) report(runCatching {
            store.restore(context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() })
            store.chargeDueMonths()
            changed()
        })
    }
    ScreenColumn(stringResource(R.string.settings), onBack) {
        Field(R.string.business, business, "business") { business = it; prefs(context).edit().putString("business", it).apply() }
        Field(R.string.upi_id, upi, "upi") { upi = it; prefs(context).edit().putString("upi", it.trim()).apply() }
        Button({ backup.launch("linekhata-${LocalDate.now()}.json") }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.backup)) }
        OutlinedButton({ restoreAsk = true }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.restore)) }
        if (Ads.privacyOptionsRequired) TextButton({ Ads.showPrivacyOptions(context as MainActivity) }) {
            Text(stringResource(R.string.ad_privacy))
        }
    }
    if (restoreAsk) Confirm(R.string.restore_q, { restoreAsk = false }) { restoreAsk = false; restore.launch(arrayOf("*/*")) }
}
