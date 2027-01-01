package si.mojefinance.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import si.mojefinance.data.CategoryDef
import si.mojefinance.data.CategoryIcons
import si.mojefinance.data.FixedDef
import si.mojefinance.data.MONTHS
import si.mojefinance.data.ProjectDef
import si.mojefinance.data.Repo
import si.mojefinance.data.RuleDef
import si.mojefinance.data.SettingsData
import si.mojefinance.data.formatEur
import si.mojefinance.data.parseAmount
import si.mojefinance.data.splitSubs

// ============================================================ skupno

/** Naloži nastavitve iz tabele in jih po vsaki spremembi zapiše nazaj. */
private class Loader(private val ctx: Context, private val scope: CoroutineScope, private val a: MainActivity) {
    var data by mutableStateOf<SettingsData?>(null)
    var busy by mutableStateOf(true)
    var error by mutableStateOf<String?>(null)

    fun load() {
        scope.launch {
            busy = true
            val r = Repo.loadSettings(ctx)
            r.value?.let { data = it }
            error = r.error
            busy = false
        }
    }

    fun save(okMessage: String, block: suspend (Context) -> Repo.OpResult<Unit>) {
        scope.launch {
            busy = true
            val r = block(ctx)
            if (r.error != null) {
                error = r.error
                busy = false
            } else {
                a.showSnack(okMessage)
                load()
            }
        }
    }
}

@Composable
private fun rememberLoader(a: MainActivity): Loader {
    val ctx = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val loader = remember { Loader(ctx, scope, a) }
    LaunchedEffect(Unit) { loader.load() }
    return loader
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ManageScaffold(
    a: MainActivity,
    title: String,
    loader: Loader,
    onBack: () -> Unit,
    onAdd: (() -> Unit)?,
    hint: String? = null,
    content: LazyListScope.() -> Unit,
) {
    BackHandler(onBack = onBack)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Nazaj") }
                },
                actions = {
                    if (loader.busy) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(16.dp))
                    }
                },
            )
        },
        floatingActionButton = {
            if (onAdd != null && loader.data != null && !loader.busy) {
                ExtendedFloatingActionButton(
                    onClick = onAdd,
                    icon = { Icon(Icons.Filled.Add, null) },
                    text = { Text("Dodaj") },
                )
            }
        },
        snackbarHost = { SnackbarHost(a.snackbar) },
    ) { padding ->
        LazyColumn(
            Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 96.dp),
        ) {
            loader.error?.let { err ->
                item {
                    Card(
                        Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(err)
                            TextButton(onClick = { loader.load() }) { Text("Poskusi znova") }
                        }
                    }
                }
            }
            hint?.let { h ->
                item { Text(h, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 8.dp)) }
            }
            if (loader.data == null && loader.busy) {
                item { Text("Nalagam iz tabele …", Modifier.padding(16.dp)) }
            }
            content()
        }
    }
}

@Composable
private fun RowCard(onClick: () -> Unit, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable(onClick = onClick)) {
        Box(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) { content() }
    }
}

@Composable
private fun ConfirmDelete(what: String, extra: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Izbrišem »$what«?") },
        text = { Text(extra) },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Izbriši", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Prekliči") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(options: List<String>, selected: String, label: (String) -> String = { it }, onSelect: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { o -> FilterChip(selected = selected == o, onClick = { onSelect(o) }, label = { Text(label(o)) }) }
    }
}

private fun <T> List<T>.move(from: Int, to: Int): List<T> {
    if (to !in indices) return this
    val m = toMutableList()
    val x = m.removeAt(from)
    m.add(to, x)
    return m
}

// ============================================================ kategorije

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CategoriesScreen(a: MainActivity, income: Boolean, onBack: () -> Unit) {
    val loader = rememberLoader(a)
    val list = loader.data?.let { if (income) it.income else it.expense } ?: emptyList()
    val max = if (income) 10 else 20
    var editing by remember { mutableStateOf<Int?>(null) }   // -1 = nova
    var deleting by remember { mutableStateOf<Int?>(null) }

    fun save(newList: List<CategoryDef>, renames: Map<String, String> = emptyMap()) =
        loader.save("Kategorije shranjene ✓") { Repo.saveCategories(it, income, newList, renames) }

    ManageScaffold(
        a, if (income) "Kategorije prihodkov" else "Kategorije odhodkov", loader, onBack,
        onAdd = if (list.size < max) ({ editing = -1 }) else null,
        hint = "Tapni kategorijo za urejanje imena, sličice in podkategorij. S puščicama spremeniš vrstni red.",
    ) {
        itemsIndexed(list) { i, c ->
            RowCard(onClick = { editing = i }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(c.emoji.ifBlank { CategoryIcons.defaultFor(c.name) }, fontSize = 28.sp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(c.name, fontWeight = FontWeight.Bold)
                        if (c.subs.isNotEmpty()) Text(c.subs.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = { save(list.move(i, i - 1)) }, enabled = i > 0) {
                        Icon(Icons.Filled.KeyboardArrowUp, "Gor")
                    }
                    IconButton(onClick = { save(list.move(i, i + 1)) }, enabled = i < list.size - 1) {
                        Icon(Icons.Filled.KeyboardArrowDown, "Dol")
                    }
                    IconButton(onClick = { deleting = i }) { Icon(Icons.Filled.Delete, "Izbriši") }
                }
            }
        }
    }

    editing?.let { idx ->
        val old = list.getOrNull(idx)
        CategoryDialog(
            initial = old ?: CategoryDef(""),
            existing = list.map { it.name }.filter { it != old?.name },
            onDismiss = { editing = null },
            onSave = { c ->
                editing = null
                val newList = if (old == null) list + c else list.toMutableList().also { it[idx] = c }
                save(newList, if (old != null && old.name != c.name) mapOf(old.name to c.name) else emptyMap())
            },
        )
    }
    deleting?.let { idx ->
        val c = list[idx]
        ConfirmDelete(
            c.name,
            "Že vpisani vnosi s to kategorijo ostanejo v tabeli, v povzetku pa bodo pod »Brez kategorije«.",
            onConfirm = { deleting = null; save(list.filterIndexed { i, _ -> i != idx }) },
            onDismiss = { deleting = null },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryDialog(
    initial: CategoryDef,
    existing: List<String>,
    onDismiss: () -> Unit,
    onSave: (CategoryDef) -> Unit,
) {
    var name by remember { mutableStateOf(initial.name) }
    var emoji by remember { mutableStateOf(initial.emoji.ifBlank { CategoryIcons.defaultFor(initial.name) }) }
    var subs by remember { mutableStateOf(initial.subs.joinToString(", ")) }
    var err by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.name.isEmpty()) "Nova kategorija" else "Uredi kategorijo") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(emoji, fontSize = 36.sp)
                    Spacer(Modifier.width(12.dp))
                    OutlinedTextField(
                        value = name, onValueChange = { name = it; err = null }, label = { Text("Ime") },
                        singleLine = true, modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text("Sličica", style = MaterialTheme.typography.labelLarge)
                FlowRow {
                    CategoryIcons.PICKER.forEach { e ->
                        Text(
                            e, fontSize = 24.sp,
                            modifier = Modifier.clickable { emoji = e }.padding(5.dp),
                        )
                    }
                }
                OutlinedTextField(
                    value = emoji, onValueChange = { emoji = it.take(8) },
                    label = { Text("Ali vpiši svoj emoji") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = subs, onValueChange = { subs = it },
                    label = { Text("Podkategorije, ločene z vejico") },
                    placeholder = { Text("npr. Oprema, Tekme, Članarine") },
                    modifier = Modifier.fillMaxWidth(),
                )
                err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val n = name.trim()
                err = when {
                    n.isEmpty() -> "Vpiši ime."
                    existing.any { it.equals(n, true) } -> "Kategorija s tem imenom že obstaja."
                    else -> null
                }
                if (err == null) onSave(CategoryDef(n, splitSubs(subs), emoji.trim()))
            }) { Text("Shrani") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Prekliči") } },
    )
}

// ============================================================ načini plačila

@Composable
fun PaymentsScreen(a: MainActivity, onBack: () -> Unit) {
    val loader = rememberLoader(a)
    val list = loader.data?.payments ?: emptyList()
    var editing by remember { mutableStateOf<Int?>(null) }
    var deleting by remember { mutableStateOf<Int?>(null) }

    fun save(newList: List<String>, renames: Map<String, String> = emptyMap()) =
        loader.save("Načini plačila shranjeni ✓") { Repo.savePayments(it, newList, renames) }

    ManageScaffold(
        a, "Načini plačila", loader, onBack,
        onAdd = if (list.size < 5) ({ editing = -1 }) else null,
        hint = "Največ 5 načinov. »Kartica« uporabljajo tudi plačila iz obvestil, zato je ne preimenuj.",
    ) {
        itemsIndexed(list) { i, p ->
            RowCard(onClick = { editing = i }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(p, Modifier.weight(1f), fontWeight = FontWeight.Bold)
                    IconButton(onClick = { deleting = i }) { Icon(Icons.Filled.Delete, "Izbriši") }
                }
            }
        }
    }

    editing?.let { idx ->
        val old = list.getOrNull(idx)
        TextDialog(
            title = if (old == null) "Nov način plačila" else "Uredi način plačila",
            label = "Ime", initial = old ?: "",
            onDismiss = { editing = null },
            onSave = { n ->
                editing = null
                val newList = if (old == null) list + n else list.toMutableList().also { it[idx] = n }
                save(newList, if (old != null && old != n) mapOf(old to n) else emptyMap())
            },
        )
    }
    deleting?.let { idx ->
        ConfirmDelete(list[idx], "Stari vnosi ostanejo nespremenjeni.",
            onConfirm = { deleting = null; save(list.filterIndexed { i, _ -> i != idx }) },
            onDismiss = { deleting = null })
    }
}

@Composable
private fun TextDialog(title: String, label: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var v by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(v, { v = it }, label = { Text(label) }, singleLine = true) },
        confirmButton = { TextButton(onClick = { if (v.isNotBlank()) onSave(v.trim()) }) { Text("Shrani") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Prekliči") } },
    )
}

// ============================================================ projekti

@Composable
fun ProjectsScreen(a: MainActivity, onBack: () -> Unit) {
    val loader = rememberLoader(a)
    val list = loader.data?.projects ?: emptyList()
    var editing by remember { mutableStateOf<Int?>(null) }
    var deleting by remember { mutableStateOf<Int?>(null) }

    fun save(newList: List<ProjectDef>, renames: Map<String, String> = emptyMap()) =
        loader.save("Projekti shranjeni ✓") { Repo.saveProjects(it, newList, renames) }

    ManageScaffold(
        a, "Projekti", loader, onBack,
        onAdd = if (list.size < 20) ({ editing = -1 }) else null,
        hint = "Projekt (npr. potovanje) izbereš pri vnosu stroška. »Ločeno od porabe« pomeni, da se njegovi stroški " +
            "ne štejejo v mesečno porabo, ampak v svoj stolpec v povzetku.",
    ) {
        itemsIndexed(list) { i, p ->
            RowCard(onClick = { editing = i }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("🗂️", fontSize = 26.sp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.name, fontWeight = FontWeight.Bold)
                        val parts = listOfNotNull(
                            p.budget?.let { "proračun ${formatEur(it)}" },
                            p.period.ifBlank { null },
                            if (p.separate) "ločeno od porabe" else "šteje v porabo",
                        )
                        Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = { deleting = i }) { Icon(Icons.Filled.Delete, "Izbriši") }
                }
            }
        }
    }

    editing?.let { idx ->
        val old = list.getOrNull(idx)
        ProjectDialog(
            initial = old ?: ProjectDef(""),
            existing = list.map { it.name }.filter { it != old?.name },
            onDismiss = { editing = null },
            onSave = { p ->
                editing = null
                val newList = if (old == null) list + p else list.toMutableList().also { it[idx] = p }
                save(newList, if (old != null && old.name != p.name) mapOf(old.name to p.name) else emptyMap())
            },
        )
    }
    deleting?.let { idx ->
        ConfirmDelete(list[idx].name, "Stroški, ki so že vpisani s tem projektom, ostanejo v tabeli.",
            onConfirm = { deleting = null; save(list.filterIndexed { i, _ -> i != idx }) },
            onDismiss = { deleting = null })
    }
}

@Composable
private fun ProjectDialog(initial: ProjectDef, existing: List<String>, onDismiss: () -> Unit, onSave: (ProjectDef) -> Unit) {
    var name by remember { mutableStateOf(initial.name) }
    var desc by remember { mutableStateOf(initial.description) }
    var period by remember { mutableStateOf(initial.period) }
    var budget by remember { mutableStateOf(initial.budget?.let { String.format(java.util.Locale.GERMANY, "%.2f", it) } ?: "") }
    var separate by remember { mutableStateOf(initial.separate) }
    var err by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.name.isEmpty()) "Nov projekt" else "Uredi projekt") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(name, { name = it; err = null }, label = { Text("Ime") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth())
                OutlinedTextField(desc, { desc = it }, label = { Text("Opis (neobvezno)") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(period, { period = it }, label = { Text("Obdobje (npr. Julij–Avgust)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    budget, { v -> budget = v.filter { it.isDigit() || it == ',' || it == '.' } },
                    label = { Text("Proračun € (neobvezno)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Ločeno od porabe", Modifier.weight(1f))
                    Switch(checked = separate, onCheckedChange = { separate = it })
                }
                err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val n = name.trim()
                err = when {
                    n.isEmpty() -> "Vpiši ime."
                    existing.any { it.equals(n, true) } -> "Projekt s tem imenom že obstaja."
                    else -> null
                }
                if (err == null) onSave(ProjectDef(n, desc.trim(), period.trim(), separate, parseAmount(budget)))
            }) { Text("Shrani") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Prekliči") } },
    )
}

// ============================================================ fiksni

@Composable
fun FixedScreen(a: MainActivity, onBack: () -> Unit) {
    val loader = rememberLoader(a)
    val data = loader.data
    val list = data?.fixed ?: emptyList()
    var editing by remember { mutableStateOf<Int?>(null) }
    var deleting by remember { mutableStateOf<Int?>(null) }

    fun save(newList: List<FixedDef>) = loader.save("Fiksni vnosi shranjeni ✓") { Repo.saveFixed(it, newList) }

    ManageScaffold(
        a, "Fiksni stroški in prihodki", loader, onBack,
        onAdd = if (list.size < 30) ({ editing = -1 }) else null,
        hint = "Aktivni vnosi se vsak mesec na izbrani dan sami dodajo v tabelo. Z obdobjem Od–Do omejiš mesece " +
            "(npr. štipendija Oktober–Junij).",
    ) {
        itemsIndexed(list) { i, f ->
            RowCard(onClick = { editing = i }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            f.name, fontWeight = FontWeight.Bold,
                            color = if (!f.active) MaterialTheme.colorScheme.outline else if (f.isIncome) Prihodek else Odhodek,
                        )
                        val period = if (f.from.isBlank() && f.to.isBlank()) "vsak mesec"
                        else "${f.from.ifBlank { "Januar" }} – ${f.to.ifBlank { "December" }}"
                        Text(
                            "${if (f.isIncome) "+" else "−"}${formatEur(f.amount)} · ${f.day}. v mesecu · $period" +
                                (if (f.category.isNotBlank()) " · ${f.category}" else "") +
                                (if (!f.active) " · neaktivno" else ""),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    IconButton(onClick = { deleting = i }) { Icon(Icons.Filled.Delete, "Izbriši") }
                }
            }
        }
    }

    if (data != null) {
        editing?.let { idx ->
            val old = list.getOrNull(idx)
            FixedDialog(
                initial = old,
                data = data,
                onDismiss = { editing = null },
                onSave = { f ->
                    editing = null
                    save(if (old == null) list + f else list.toMutableList().also { it[idx] = f })
                },
            )
        }
    }
    deleting?.let { idx ->
        ConfirmDelete(list[idx].name, "Vnosi, ki so bili že dodani v prejšnjih mesecih, ostanejo.",
            onConfirm = { deleting = null; save(list.filterIndexed { i, _ -> i != idx }) },
            onDismiss = { deleting = null })
    }
}

@Composable
private fun MonthPicker(label: String, value: String, onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }) {
            Text("$label: ${value.ifBlank { "—" }}")
            Icon(Icons.Filled.ArrowDropDown, null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("— (brez omejitve)") }, onClick = { onChange(""); open = false })
            MONTHS.forEach { m -> DropdownMenuItem(text = { Text(m) }, onClick = { onChange(m); open = false }) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FixedDialog(initial: FixedDef?, data: SettingsData, onDismiss: () -> Unit, onSave: (FixedDef) -> Unit) {
    var isIncome by remember { mutableStateOf(initial?.isIncome ?: false) }
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var amount by remember {
        mutableStateOf(initial?.amount?.let { String.format(java.util.Locale.GERMANY, "%.2f", it) } ?: "")
    }
    var category by remember { mutableStateOf(initial?.category ?: "") }
    var sub by remember { mutableStateOf(initial?.subcategory ?: "") }
    var day by remember { mutableStateOf((initial?.day ?: 1).toString()) }
    var payment by remember { mutableStateOf(initial?.payment ?: (data.payments.firstOrNull() ?: "Kartica")) }
    var active by remember { mutableStateOf(initial?.active ?: true) }
    var from by remember { mutableStateOf(initial?.from ?: "") }
    var to by remember { mutableStateOf(initial?.to ?: "") }
    var note by remember { mutableStateOf(initial?.note ?: "") }
    var err by remember { mutableStateOf<String?>(null) }
    val cats = if (isIncome) data.income else data.expense

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Nov fiksni vnos" else "Uredi fiksni vnos") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Chips(listOf("Odhodek", "Prihodek"), if (isIncome) "Prihodek" else "Odhodek") {
                    val inc = it == "Prihodek"
                    if (inc != isIncome) category = ""
                    isIncome = inc
                }
                OutlinedTextField(name, { name = it; err = null }, label = { Text("Ime (npr. Spotify)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                Row {
                    OutlinedTextField(
                        amount, { v -> amount = v.filter { it.isDigit() || it == ',' || it == '.' } },
                        label = { Text("Znesek €") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    OutlinedTextField(
                        day, { v -> day = v.filter { it.isDigit() }.take(2) },
                        label = { Text("Dan") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.width(80.dp),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text("Kategorija", style = MaterialTheme.typography.labelLarge)
                Chips(cats.map { it.name }, category, label = { n ->
                    CategoryIcons.label(n, cats.firstOrNull { it.name == n }?.emoji ?: "")
                }) { category = it }
                val subs = cats.firstOrNull { it.name == category }?.subs ?: emptyList()
                if (subs.isNotEmpty()) Chips(subs, sub) { sub = if (sub == it) "" else it }
                OutlinedTextField(sub, { sub = it }, label = { Text("Podkategorija (neobvezno)") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                Text("Način plačila", style = MaterialTheme.typography.labelLarge)
                Chips(data.payments, payment) { payment = it }
                Spacer(Modifier.height(6.dp))
                Text("Obdobje (neobvezno)", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MonthPicker("Od", from) { from = it }
                    MonthPicker("Do", to) { to = it }
                }
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Aktivno", Modifier.weight(1f))
                    Switch(checked = active, onCheckedChange = { active = it })
                }
                OutlinedTextField(note, { note = it }, label = { Text("Opomba (neobvezno)") }, modifier = Modifier.fillMaxWidth())
                err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val value = parseAmount(amount)
                val d = day.toIntOrNull()
                err = when {
                    name.isBlank() -> "Vpiši ime."
                    value == null || value <= 0.0 -> "Vpiši znesek."
                    d == null || d !in 1..31 -> "Dan mora biti med 1 in 31."
                    category.isBlank() -> "Izberi kategorijo."
                    else -> null
                }
                if (err == null && value != null && d != null) {
                    onSave(
                        FixedDef(
                            name = name.trim(), isIncome = isIncome, amount = value, category = category,
                            subcategory = sub.trim(), day = d, payment = payment, active = active,
                            from = from, to = to, note = note.trim(),
                        )
                    )
                }
            }) { Text("Shrani") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Prekliči") } },
    )
}

// ============================================================ pravila trgovcev

@Composable
fun RulesScreen(a: MainActivity, onBack: () -> Unit) {
    val loader = rememberLoader(a)
    val data = loader.data
    val list = data?.rules ?: emptyList()
    var editing by remember { mutableStateOf<Int?>(null) }

    fun save(newList: List<RuleDef>) = loader.save("Pravila shranjena ✓") { Repo.saveRules(it, newList) }

    ManageScaffold(
        a, "Pravila trgovcev", loader, onBack,
        onAdd = { editing = -1 },
        hint = "Ko plačaš pri trgovcu s seznama, se plačilo samo shrani v izbrano kategorijo.",
    ) {
        itemsIndexed(list) { i, r ->
            RowCard(onClick = { editing = i }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(r.merchant, fontWeight = FontWeight.Bold)
                        val emoji = data?.expense?.firstOrNull { it.name == r.category }?.emoji ?: ""
                        Text("→ ${CategoryIcons.label(r.category, emoji)}", style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = { save(list.filterIndexed { j, _ -> j != i }) }) {
                        Icon(Icons.Filled.Delete, "Izbriši")
                    }
                }
            }
        }
    }

    if (data != null) {
        editing?.let { idx ->
            val old = list.getOrNull(idx)
            var merchant by remember(idx) { mutableStateOf(old?.merchant ?: "") }
            var category by remember(idx) { mutableStateOf(old?.category ?: "") }
            AlertDialog(
                onDismissRequest = { editing = null },
                title = { Text(if (old == null) "Novo pravilo" else "Uredi pravilo") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        OutlinedTextField(merchant, { merchant = it }, label = { Text("Trgovec (kot v obvestilu)") },
                            singleLine = true, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(6.dp))
                        Chips(data.expense.map { it.name }, category, label = { n ->
                            CategoryIcons.label(n, data.expense.firstOrNull { it.name == n }?.emoji ?: "")
                        }) { category = it }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        if (merchant.isNotBlank() && category.isNotBlank()) {
                            val r = RuleDef(merchant.trim(), category)
                            editing = null
                            save(if (old == null) list + r else list.toMutableList().also { it[idx] = r })
                        }
                    }) { Text("Shrani") }
                },
                dismissButton = { TextButton(onClick = { editing = null }) { Text("Prekliči") } },
            )
        }
    }
}
