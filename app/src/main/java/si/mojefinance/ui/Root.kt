package si.mojefinance.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import si.mojefinance.data.Store

@Composable
fun AppRoot(a: MainActivity) {
    val tick by Store.changes.collectAsState()
    when {
        a.locked -> LockScreen(a)
        !remember(tick) { Store.isSetUp } -> SetupScreen(a)
        else -> MainScaffold(a)
    }
}

// ---------------------------------------------------------------- prijava

@Composable
fun SetupScreen(a: MainActivity) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Moje Finance", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Text(
            "Stroške in prihodke vpisuješ na telefonu, aplikacija pa jih sproti zapisuje v tvojo tabelo " +
                "»Moje Finance« na Google Drivu.",
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Aplikacija dobi dostop samo do datotek, ki jih ustvari sama. Ostalih datotek na tvojem Drivu ne vidi.",
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(32.dp))
        if (a.busy) {
            CircularProgressIndicator()
            Spacer(Modifier.height(12.dp))
            Text("Pripravljam tabelo na tvojem Drivu …")
        } else {
            Button(onClick = { a.signIn() }, modifier = Modifier.fillMaxWidth()) {
                Text("Prijava z Googlom")
            }
        }
        a.message?.let {
            Spacer(Modifier.height(16.dp))
            Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
        }
    }
}

// ---------------------------------------------------------------- zaklep

@Composable
fun LockScreen(a: MainActivity) {
    val mode = Store.lockMode
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { if (mode == "biometric") a.unlockWithBiometric() }
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Filled.Lock, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(16.dp))
        Text("Moje Finance je zaklenjena", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(24.dp))
        if (mode == "pin") {
            OutlinedTextField(
                value = pin,
                onValueChange = { v -> pin = v.filter { it.isDigit() }.take(12); error = null },
                label = { Text("PIN") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = {
                    if (!a.unlockWithPin(pin)) {
                        error = "Napačen PIN"
                        pin = ""
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Odkleni") }
            Spacer(Modifier.height(8.dp))
            Text(
                "Si pozabil PIN? Odstrani in ponovno namesti aplikacijo ter se prijavi z Googlom. " +
                    "Tvoji podatki so varni na Drivu.",
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
            )
        } else {
            Button(onClick = { a.unlockWithBiometric() }, modifier = Modifier.fillMaxWidth()) { Text("Odkleni") }
        }
        (error ?: a.message)?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
        }
    }
}

// ---------------------------------------------------------------- glavni zaslon

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScaffold(a: MainActivity) {
    val tick by Store.changes.collectAsState()
    val queued = remember(tick) { Store.queue.size }
    val pending = remember(tick) { Store.pendingPayments.size }
    var sub by remember { mutableStateOf<String?>(null) }
    val ctx = LocalContext.current

    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    when (sub) {
        null -> {}
        "captured" -> { CapturedScreen(onBack = { sub = null }); return }
        "cat_odh" -> { CategoriesScreen(a, income = false, onBack = { sub = null }); return }
        "cat_pri" -> { CategoriesScreen(a, income = true, onBack = { sub = null }); return }
        "payments" -> { PaymentsScreen(a, onBack = { sub = null }); return }
        "projects" -> { ProjectsScreen(a, onBack = { sub = null }); return }
        "fixed" -> { FixedScreen(a, onBack = { sub = null }); return }
        "rules" -> { RulesScreen(a, onBack = { sub = null }); return }
        else -> sub = null
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when (a.tab) {
                            MainActivity.TAB_PENDING -> "Za razvrstitev"
                            MainActivity.TAB_SETTINGS -> "Nastavitve"
                            else -> "Nov vnos"
                        }
                    )
                },
                actions = {
                    if (queued > 0) {
                        TextButton(onClick = { a.doSync(refresh = false, userInitiated = true) }) {
                            Text("$queued čaka")
                        }
                    }
                    if (a.busy) {
                        CircularProgressIndicator(Modifier.size(24.dp).padding(2.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                    } else {
                        IconButton(onClick = { a.doSync(refresh = true, userInitiated = true) }) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Osveži")
                        }
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = a.tab == MainActivity.TAB_ENTRY,
                    onClick = { a.tab = MainActivity.TAB_ENTRY },
                    icon = { Icon(Icons.Filled.Edit, null) },
                    label = { Text("Vnos") },
                )
                NavigationBarItem(
                    selected = a.tab == MainActivity.TAB_PENDING,
                    onClick = { a.tab = MainActivity.TAB_PENDING },
                    icon = {
                        BadgedBox(badge = { if (pending > 0) Badge { Text("$pending") } }) {
                            Icon(Icons.Filled.Notifications, null)
                        }
                    },
                    label = { Text("Razvrsti") },
                )
                NavigationBarItem(
                    selected = a.tab == MainActivity.TAB_SETTINGS,
                    onClick = { a.tab = MainActivity.TAB_SETTINGS },
                    icon = { Icon(Icons.Filled.Settings, null) },
                    label = { Text("Nastavitve") },
                )
            }
        },
        snackbarHost = { SnackbarHost(a.snackbar) },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            Column {
                if (a.needsLogin) {
                    Card(
                        Modifier.fillMaxWidth().padding(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text("Potrebna je ponovna prijava z Googlom, da se vnosi pošljejo v tabelo.")
                            TextButton(onClick = { a.signIn() }) { Text("Prijavi se") }
                        }
                    }
                }
                when (a.tab) {
                    MainActivity.TAB_PENDING -> PendingScreen(a)
                    MainActivity.TAB_SETTINGS -> SettingsScreen(a, onOpen = { sub = it })
                    else -> EntryScreen(onSave = { a.save(it) })
                }
            }
        }
    }
}
