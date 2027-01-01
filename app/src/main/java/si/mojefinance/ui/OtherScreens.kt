package si.mojefinance.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import si.mojefinance.data.PendingPayment
import si.mojefinance.data.Store
import si.mojefinance.data.formatDate
import si.mojefinance.data.formatEur
import si.mojefinance.notif.PaymentParser
import si.mojefinance.security.Security
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun listenerEnabled(ctx: Context): Boolean =
    NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)

// ---------------------------------------------------------------- za razvrstitev

@Composable
fun PendingScreen(a: MainActivity) {
    val tick by Store.changes.collectAsState()
    val ctx = LocalContext.current
    val pendingList = remember(tick) { Store.pendingPayments }
    val enabled = remember(tick) { listenerEnabled(ctx) }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        if (!enabled) {
            item { ListenerCard(ctx) }
        }
        if (pendingList.isEmpty()) {
            item {
                Text(
                    "Ni plačil za razvrstitev. Ko plačaš s telefonom, se plačilo pojavi tukaj " +
                        "(ali se shrani samo, če trgovca že poznaš).",
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        items(pendingList, key = { it.id }) { p -> PendingCard(a, p) }
    }
}

@Composable
fun ListenerCard(ctx: Context) {
    Card(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text("Vklopi branje plačil", fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                "Da aplikacija sama zazna plačila z Google Walletom, Revolutom ali NLB Pay, ji dovoli »Dostop do obvestil«. " +
                    "Če je stikalo sivo, najprej odpri »Podatki o aplikaciji« → meni ⋮ zgoraj desno → " +
                    "»Dovoli omejene nastavitve«, nato poskusi znova.",
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(Modifier.height(8.dp))
            FlowRow2 {
                Button(onClick = { openListenerSettings(ctx) }) { Text("Dostop do obvestil") }
                OutlinedButton(onClick = { openAppDetails(ctx) }) { Text("Podatki o aplikaciji") }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowRow2(content: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

@Composable
fun PendingCard(a: MainActivity, p: PendingPayment) {
    val tick by Store.changes.collectAsState()
    val categories = remember(tick) { Store.expenseCategories }
    val projects = remember(tick) { Store.projects }
    var name by remember(p.id) { mutableStateOf(p.merchant) }
    var category by remember(p.id) { mutableStateOf("") }
    var project by remember(p.id) { mutableStateOf("") }
    var rememberRule by remember(p.id) { mutableStateOf(true) }

    Card(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(formatEur(p.amount), style = MaterialTheme.typography.titleLarge, color = Odhodek)
                Spacer(Modifier.padding(horizontal = 6.dp))
                Text("${formatDate(p.date())} · ${p.source}", style = MaterialTheme.typography.bodySmall)
            }
            OutlinedTextField(
                value = name, onValueChange = { name = it }, label = { Text("Naslov") },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))
            FlowRow2 {
                categories.forEach { c ->
                    FilterChip(selected = category == c, onClick = { category = c }, label = { Text(Store.label(c, false)) })
                }
            }
            if (projects.isNotEmpty()) {
                Text("Projekt", style = MaterialTheme.typography.labelMedium)
                FlowRow2 {
                    FilterChip(selected = project.isEmpty(), onClick = { project = "" }, label = { Text("Brez") })
                    projects.forEach { pr ->
                        FilterChip(selected = project == pr, onClick = { project = pr }, label = { Text(pr) })
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = rememberRule, onCheckedChange = { rememberRule = it })
                Text(
                    "Zapomni si: ${p.merchant} → ${category.ifEmpty { "kategorija" }}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = category.isNotEmpty(),
                    onClick = { a.categorize(p, name, category, rememberRule, project) },
                ) { Text("Shrani") }
                TextButton(onClick = { Store.removePending(p.id) }) { Text("Zavrzi") }
            }
        }
    }
}

private fun PendingPayment.date() = java.time.LocalDate.ofEpochDay(dateEpochDay)

// ---------------------------------------------------------------- nastavitve

@Composable
fun SettingsScreen(a: MainActivity, onOpen: (String) -> Unit) {
    val tick by Store.changes.collectAsState()
    val ctx = LocalContext.current
    val enabled = remember(tick) { listenerEnabled(ctx) }
    var showPinDialog by remember { mutableStateOf(false) }
    var confirmSignOut by remember { mutableStateOf(false) }

    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
        Section("Račun in tabela")
        Text(Store.accountEmail ?: "Google račun", fontWeight = FontWeight.Bold)
        Text("Tabela: Moje Finance ${Store.fileYear} (mapa »Moje Finance« na Drivu)", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(8.dp))
        FlowRow2 {
            Button(onClick = {
                Store.fileId?.let {
                    ctx.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse("https://docs.google.com/spreadsheets/d/$it"))
                    )
                }
            }) { Text("Odpri tabelo") }
            OutlinedButton(onClick = { a.doSync(refresh = true, userInitiated = true) }) { Text("Osveži kategorije") }
        }
        Text(
            "Če kaj spremeniš neposredno v tabeli, tapni Osveži.",
            style = MaterialTheme.typography.bodySmall,
        )
        Store.lastError?.let {
            Spacer(Modifier.height(4.dp))
            Text("Zadnja napaka: $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        Section("Upravljanje")
        Text(
            "Vse spremembe se takoj zapišejo v tabelo. Pri preimenovanju se ime popravi tudi v že vpisanih vnosih tega leta.",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(6.dp))
        FlowRow2 {
            OutlinedButton(onClick = { onOpen("fixed") }) { Text("🔁 Fiksni stroški in prihodki") }
            OutlinedButton(onClick = { onOpen("cat_odh") }) { Text("🏷️ Kategorije odhodkov") }
            OutlinedButton(onClick = { onOpen("cat_pri") }) { Text("💰 Kategorije prihodkov") }
            OutlinedButton(onClick = { onOpen("projects") }) { Text("🗂️ Projekti") }
            OutlinedButton(onClick = { onOpen("payments") }) { Text("💳 Načini plačila") }
            OutlinedButton(onClick = { onOpen("rules") }) { Text("🏪 Pravila trgovcev") }
        }

        Section("Branje plačil iz obvestil")
        Text(if (enabled) "Vklopljeno ✓" else "Izklopljeno", color = if (enabled) Prihodek else Odhodek)
        if (!enabled) ListenerCard(ctx)
        SwitchRow("Znane trgovce shrani samodejno", Store.autoSaveKnown) { Store.autoSaveKnown = it }
        Text(
            "Zapomnjenih trgovcev: ${Store.rules.size}. Urejaš jih pod Upravljanje → Pravila trgovcev.",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(8.dp))
        FlowRow2 {
            OutlinedButton(onClick = { onOpen("captured") }) { Text("Zadnja ujeta obvestila") }
            OutlinedButton(onClick = { openBatterySettings(ctx) }) { Text("Izjema za baterijo") }
        }
        Text(
            "Izjema za baterijo prepreči, da bi telefon (npr. Samsung, Xiaomi) ugasnil branje v ozadju.",
            style = MaterialTheme.typography.bodySmall,
        )

        Section("Varnost")
        Text("Zaklepanje aplikacije", style = MaterialTheme.typography.labelLarge)
        FlowRow2 {
            FilterChip(selected = Store.lockMode == "none", onClick = { Store.lockMode = "none" }, label = { Text("Brez") })
            FilterChip(
                selected = Store.lockMode == "biometric",
                onClick = {
                    if (Security.biometricAvailable(ctx)) Store.lockMode = "biometric"
                    else a.showSnack("Na telefonu ni nastavljenega zaklepanja zaslona. Uporabi svoj PIN.")
                },
                label = { Text("Prstni odtis / PIN telefona") },
            )
            FilterChip(selected = Store.lockMode == "pin", onClick = { showPinDialog = true }, label = { Text("Svoj PIN") })
        }
        if (Store.lockMode != "none") {
            Text("Zakleni po", style = MaterialTheme.typography.labelLarge)
            FlowRow2 {
                listOf(0 to "Takoj", 60 to "1 min", 300 to "5 min").forEach { (sec, label) ->
                    FilterChip(
                        selected = Store.lockTimeoutSec == sec,
                        onClick = { Store.lockTimeoutSec = sec },
                        label = { Text(label) },
                    )
                }
            }
        }
        SwitchRow("Zaščita pred posnetki zaslona", Store.secureScreen) {
            Store.secureScreen = it
            a.applySecureScreen()
        }
        SwitchRow("Skrij zneske v obvestilih na zaklenjenem zaslonu", Store.hideAmounts) { Store.hideAmounts = it }

        Section("Ostalo")
        TextButton(onClick = { confirmSignOut = true }) { Text("Odjava", color = MaterialTheme.colorScheme.error) }
        Text("Moje Finance 1.1", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(24.dp))
    }

    if (showPinDialog) {
        PinDialog(
            onDismiss = { showPinDialog = false },
            onSet = { pin ->
                Security.setPin(pin)
                Store.lockMode = "pin"
                showPinDialog = false
                a.showSnack("PIN nastavljen.")
            },
        )
    }
    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            title = { Text("Odjava") },
            text = {
                Text(
                    "Aplikacija pozabi povezavo s tabelo in vnose, ki še niso bili poslani. " +
                        "Tabela na Drivu ostane nespremenjena."
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmSignOut = false; a.signOut() }) { Text("Odjavi") }
            },
            dismissButton = { TextButton(onClick = { confirmSignOut = false }) { Text("Prekliči") } },
        )
    }
}

@Composable
private fun Section(title: String) {
    Spacer(Modifier.height(20.dp))
    Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    HorizontalDivider(Modifier.padding(vertical = 6.dp))
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun PinDialog(onDismiss: () -> Unit, onSet: (String) -> Unit) {
    var p1 by remember { mutableStateOf("") }
    var p2 by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nastavi PIN") },
        text = {
            Column {
                OutlinedTextField(
                    value = p1, onValueChange = { v -> p1 = v.filter { it.isDigit() }.take(12) },
                    label = { Text("PIN (vsaj 4 števke)") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                )
                OutlinedTextField(
                    value = p2, onValueChange = { v -> p2 = v.filter { it.isDigit() }.take(12) },
                    label = { Text("Ponovi PIN") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                )
                err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                err = when {
                    p1.length < 4 -> "PIN mora imeti vsaj 4 števke."
                    p1 != p2 -> "PIN-a se ne ujemata."
                    else -> null
                }
                if (err == null) onSet(p1)
            }) { Text("Shrani") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Prekliči") } },
    )
}

// ---------------------------------------------------------------- ujeta obvestila

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CapturedScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val tick by Store.changes.collectAsState()
    val list = remember(tick) { Store.captured }
    var testTitle by remember { mutableStateOf("") }
    var testText by remember { mutableStateOf("") }
    val fmt = remember { SimpleDateFormat("d. M. HH:mm", Locale.GERMANY) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Zadnja ujeta obvestila") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Nazaj") }
                },
                actions = { TextButton(onClick = { Store.clearCaptured() }) { Text("Počisti") } },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).padding(horizontal = 12.dp)) {
            item {
                Text(
                    "Tukaj je vidno, kaj je aplikacija prebrala iz obvestil Google Walleta, Revoluta in NLB Pay. " +
                        "Če znesek ali trgovec ni pravilen, pošlji posnetek tega zaslona razvijalcu.",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text("Preizkusi besedilo obvestila", fontWeight = FontWeight.Bold)
                        OutlinedTextField(testTitle, { testTitle = it }, label = { Text("Naslov obvestila") },
                            modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(testText, { testText = it }, label = { Text("Besedilo obvestila") },
                            modifier = Modifier.fillMaxWidth())
                        if (testTitle.isNotBlank() || testText.isNotBlank()) {
                            val r = PaymentParser.parse(testTitle, testText)
                            Text(
                                when (r) {
                                    is PaymentParser.Result.Payment -> "Prepoznano: ${r.merchant} · ${formatEur(r.amount)}"
                                    is PaymentParser.Result.Ignored -> "Ne bi shranil: ${r.reason}"
                                },
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (list.isEmpty()) Text("Še ni ujetih obvestil.", Modifier.padding(8.dp))
            }
            items(list) { c ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Column(Modifier.padding(12.dp)) {
                        Text("${fmt.format(Date(c.time))} · ${c.source}", style = MaterialTheme.typography.labelMedium)
                        Text(c.title, fontWeight = FontWeight.Bold)
                        Text(c.text, style = MaterialTheme.typography.bodySmall)
                        Text(c.result, color = if (c.result.startsWith("Plačilo")) Prihodek else Odhodek)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- sistemske nastavitve

fun openListenerSettings(ctx: Context) {
    val i = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    if (android.os.Build.VERSION.SDK_INT >= 30) {
        val detail = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
            Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
            ComponentName(ctx, si.mojefinance.notif.PaymentListener::class.java).flattenToString(),
        )
        try {
            ctx.startActivity(detail); return
        } catch (_: Exception) {
        }
    }
    ctx.startActivity(i)
}

fun openAppDetails(ctx: Context) {
    ctx.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
    )
}

@android.annotation.SuppressLint("BatteryLife")
fun openBatterySettings(ctx: Context) {
    val pm = ctx.getSystemService(PowerManager::class.java)
    if (pm != null && pm.isIgnoringBatteryOptimizations(ctx.packageName)) {
        ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        return
    }
    try {
        ctx.startActivity(
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))
        )
    } catch (_: Exception) {
        ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    }
}
