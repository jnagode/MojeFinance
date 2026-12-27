package si.mojefinance.ui

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import si.mojefinance.data.Entry
import si.mojefinance.data.GoogleAuth
import si.mojefinance.data.PendingPayment
import si.mojefinance.data.Repo
import si.mojefinance.data.Store
import si.mojefinance.security.Security

class MainActivity : FragmentActivity() {

    companion object {
        const val EXTRA_TAB = "tab"
        const val TAB_ENTRY = "vnos"
        const val TAB_PENDING = "razvrstitev"
        const val TAB_SETTINGS = "nastavitve"
        private var lastStop = 0L
    }

    var locked by mutableStateOf(false)
    var tab by mutableStateOf(TAB_ENTRY)
    var busy by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)
    var needsLogin by mutableStateOf(false)
    val snackbar = SnackbarHostState()
    private var authenticating = false

    private val authLauncher = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        val token = GoogleAuth.tokenFromIntent(this, res.data)
        if (token != null) {
            doSync(refresh = true, userInitiated = true)
        } else {
            busy = false
            message = "Prijava je bila preklicana ali ni uspela."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        applySecureScreen()
        locked = Store.lockMode != "none"
        intent?.getStringExtra(EXTRA_TAB)?.let { tab = it }
        setContent {
            MojeFinanceTheme {
                AppRoot(this)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_TAB)?.let { tab = it }
    }

    override fun onStart() {
        super.onStart()
        if (Store.lockMode != "none" && !authenticating && lastStop > 0) {
            val away = SystemClock.elapsedRealtime() - lastStop
            val limit = maxOf(Store.lockTimeoutSec, 3) * 1000L
            if (away > limit) locked = true
        }
        if (Store.isSetUp) doSync(refresh = true, userInitiated = false)
    }

    override fun onStop() {
        super.onStop()
        if (!authenticating) lastStop = SystemClock.elapsedRealtime()
    }

    fun applySecureScreen() {
        if (Store.secureScreen) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    // ---------------- prijava in sinhronizacija ----------------

    fun signIn() {
        busy = true
        message = null
        lifecycleScope.launch {
            when (val r = GoogleAuth.authorize(this@MainActivity)) {
                is GoogleAuth.Result.Token -> doSync(refresh = true, userInitiated = true)
                is GoogleAuth.Result.NeedsUi ->
                    authLauncher.launch(IntentSenderRequest.Builder(r.intent.intentSender).build())
                is GoogleAuth.Result.Failed -> {
                    busy = false
                    message = "Prijava ni uspela: ${r.message}"
                }
            }
        }
    }

    fun doSync(refresh: Boolean, userInitiated: Boolean) {
        if (userInitiated) busy = true
        lifecycleScope.launch {
            val r = Repo.sync(applicationContext, refresh = refresh, notify = false)
            busy = false
            when (r) {
                is Repo.SyncResult.Ok -> {
                    needsLogin = false
                    message = null
                    if (userInitiated && Store.isSetUp) showSnack("Tabela je posodobljena.")
                }
                is Repo.SyncResult.NeedsAuth -> needsLogin = true
                is Repo.SyncResult.Error -> {
                    if (!Store.isSetUp) message = r.message
                    else if (userInitiated) showSnack(r.message)
                }
            }
        }
    }

    fun save(e: Entry) {
        lifecycleScope.launch {
            when (val r = Repo.addEntry(applicationContext, e, notify = false)) {
                is Repo.SyncResult.Ok -> showSnack("Shranjeno v tabelo ✓")
                is Repo.SyncResult.NeedsAuth -> {
                    needsLogin = true
                    showSnack("Shranjeno na telefon. Za pošiljanje se ponovno prijavi.")
                }
                is Repo.SyncResult.Error -> showSnack("Shranjeno na telefon. ${r.message}")
            }
        }
    }

    fun categorize(p: PendingPayment, name: String, category: String, remember: Boolean, project: String) {
        lifecycleScope.launch {
            when (val r = Repo.categorize(applicationContext, p, name, category, remember, project)) {
                is Repo.SyncResult.Ok -> showSnack("${p.merchant} → $category ✓")
                is Repo.SyncResult.NeedsAuth -> needsLogin = true
                is Repo.SyncResult.Error -> showSnack("Shranjeno na telefon. ${r.message}")
            }
        }
    }

    fun showSnack(text: String) {
        lifecycleScope.launch { snackbar.showSnackbar(text) }
    }

    // ---------------- zaklepanje ----------------

    fun unlockWithBiometric() {
        authenticating = true
        Security.promptBiometric(
            this,
            onSuccess = {
                authenticating = false
                locked = false
            },
            onError = {
                authenticating = false
                message = it
            },
        )
    }

    fun unlockWithPin(pin: String): Boolean {
        val ok = Security.checkPin(pin)
        if (ok) locked = false
        return ok
    }

    fun signOut() {
        Store.signOut()
        needsLogin = false
        tab = TAB_ENTRY
    }
}
