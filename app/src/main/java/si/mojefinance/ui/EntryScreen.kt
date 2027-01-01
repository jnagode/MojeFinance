package si.mojefinance.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import si.mojefinance.data.Entry
import si.mojefinance.data.EntryType
import si.mojefinance.data.Store
import si.mojefinance.data.formatDate
import si.mojefinance.data.parseAmount
import java.time.LocalDate

private const val DAY_MS = 86_400_000L

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EntryScreen(onSave: (Entry) -> Unit) {
    val tick by Store.changes.collectAsState()
    var isIncome by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var amount by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("") }
    var sub by rememberSaveable { mutableStateOf("") }
    var payment by rememberSaveable { mutableStateOf("Kartica") }
    var comment by rememberSaveable { mutableStateOf("") }
    var project by rememberSaveable { mutableStateOf("") }
    var status by rememberSaveable { mutableStateOf("Prejeto") }
    var day by rememberSaveable { mutableStateOf(LocalDate.now().toEpochDay()) }
    var showDate by remember { mutableStateOf(false) }
    var showProjects by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val categories = remember(tick, isIncome) { if (isIncome) Store.incomeCategories else Store.expenseCategories }
    val methods = remember(tick) { Store.paymentMethods }
    val projects = remember(tick) { Store.projects }
    val accent = if (isIncome) Prihodek else Odhodek

    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = !isIncome,
                onClick = { isIncome = false; category = "" },
                label = { Text("Odhodek") },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Odhodek.copy(alpha = 0.2f)),
            )
            FilterChip(
                selected = isIncome,
                onClick = { isIncome = true; category = "" },
                label = { Text("Prihodek") },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Prihodek.copy(alpha = 0.2f)),
            )
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = name,
            onValueChange = { name = it; error = null },
            label = { Text("Naslov") },
            placeholder = { Text(if (isIncome) "npr. Študentsko delo" else "npr. Kosilo z Majo") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = amount,
            onValueChange = { v -> amount = v.filter { it.isDigit() || it == ',' || it == '.' }; error = null },
            label = { Text("Vrednost (€)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(12.dp))
        Text("Kategorija", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            categories.forEach { c ->
                FilterChip(
                    selected = category == c,
                    onClick = { if (category != c) sub = ""; category = c; error = null },
                    label = { Text(Store.label(c, isIncome)) },
                )
            }
        }
        val subSuggestions = remember(tick, category, isIncome) {
            if (category.isBlank()) emptyList() else Store.subsFor(category, isIncome)
        }
        if (subSuggestions.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text("Podkategorija", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                subSuggestions.forEach { s ->
                    FilterChip(
                        selected = sub.equals(s, ignoreCase = true),
                        onClick = { sub = if (sub.equals(s, ignoreCase = true)) "" else s },
                        label = { Text(s) },
                    )
                }
            }
        }
        OutlinedTextField(
            value = sub,
            onValueChange = { sub = it },
            label = { Text(if (subSuggestions.isEmpty()) "Podkategorija (neobvezno)" else "Ali vpiši svojo podkategorijo") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(12.dp))
        Text("Način plačila", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            methods.forEach { m ->
                FilterChip(selected = payment == m, onClick = { payment = m }, label = { Text(m) })
            }
        }

        Spacer(Modifier.height(8.dp))
        Row {
            OutlinedButton(onClick = { showDate = true }) {
                Icon(Icons.Filled.DateRange, null)
                Spacer(Modifier.width(8.dp))
                Text(formatDate(LocalDate.ofEpochDay(day)))
            }
            if (day != LocalDate.now().toEpochDay()) {
                TextButton(onClick = { day = LocalDate.now().toEpochDay() }) { Text("Danes") }
            }
        }

        if (!isIncome && projects.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Box {
                OutlinedButton(onClick = { showProjects = true }) {
                    Text(if (project.isEmpty()) "Projekt: brez" else "Projekt: $project")
                    Icon(Icons.Filled.ArrowDropDown, null)
                }
                DropdownMenu(expanded = showProjects, onDismissRequest = { showProjects = false }) {
                    DropdownMenuItem(text = { Text("Brez projekta") }, onClick = { project = ""; showProjects = false })
                    projects.forEach { p ->
                        DropdownMenuItem(text = { Text(p) }, onClick = { project = p; showProjects = false })
                    }
                }
            }
        }

        if (isIncome) {
            Spacer(Modifier.height(8.dp))
            Text("Status", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Prejeto", "Pričakovano").forEach { s ->
                    FilterChip(selected = status == s, onClick = { status = s }, label = { Text(s) })
                }
            }
            if (status == "Pričakovano") {
                Text(
                    "Prihodek pripada temu mesecu, a bo izplačan pozneje. Ko ga dobiš, ne vpisuj znova – " +
                        "v tabeli samo spremeni status v Prejeto.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        OutlinedTextField(
            value = comment,
            onValueChange = { comment = it },
            label = { Text("Komentar (neobvezno)") },
            modifier = Modifier.fillMaxWidth(),
        )

        error?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = {
                val value = parseAmount(amount)
                error = when {
                    name.isBlank() -> "Vpiši naslov."
                    value == null || value <= 0.0 -> "Vpiši vrednost, npr. 12,50."
                    category.isBlank() -> "Izberi kategorijo."
                    else -> null
                }
                if (error == null && value != null) {
                    Store.rememberSub(category, sub.trim())
                    onSave(
                        Entry(
                            type = if (isIncome) EntryType.PRIHODEK else EntryType.ODHODEK,
                            name = name.trim(), amount = value, dateEpochDay = day, category = category,
                            subcategory = sub.trim(), payment = payment, comment = comment.trim(),
                            project = if (isIncome) "" else project,
                            status = if (isIncome) status else "",
                        )
                    )
                    name = ""; amount = ""; sub = ""; comment = ""; category = ""; project = ""
                    status = "Prejeto"; day = LocalDate.now().toEpochDay()
                }
            },
            modifier = Modifier.fillMaxWidth(),
            colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = accent),
        ) {
            Text(if (isIncome) "Shrani prihodek" else "Shrani strošek")
        }
        Spacer(Modifier.height(24.dp))
    }

    if (showDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = day * DAY_MS)
        DatePickerDialog(
            onDismissRequest = { showDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { day = it / DAY_MS }
                    showDate = false
                }) { Text("V redu") }
            },
            dismissButton = { TextButton(onClick = { showDate = false }) { Text("Prekliči") } },
        ) {
            DatePicker(state = state)
        }
    }
}
