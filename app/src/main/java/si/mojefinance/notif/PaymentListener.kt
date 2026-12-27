package si.mojefinance.notif

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import si.mojefinance.data.CapturedNotif
import si.mojefinance.data.Repo
import si.mojefinance.data.Store

/**
 * Teče v ozadju, ko mu v nastavitvah telefona dovoliš "Dostop do obvestil".
 * Bere samo obvestila Google Walleta in Revoluta; vseh drugih se ne dotika.
 */
class PaymentListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val n = sbn ?: return
        val source = PaymentParser.SOURCES[n.packageName] ?: return
        val notif = n.notification ?: return
        if (notif.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val extras = notif.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return
        if (!Store.isSetUp) return

        val now = System.currentTimeMillis()
        val resultText: String = when (val r = PaymentParser.parse(title, text)) {
            is PaymentParser.Result.Ignored -> "Preskočeno: ${r.reason}"
            is PaymentParser.Result.Payment -> {
                if (Store.isDuplicatePayment(r.amount, now)) {
                    "Preskočeno: enako plačilo že zaznano (podvojeno obvestilo)"
                } else {
                    val ctx = applicationContext
                    scope.launch { Repo.handlePayment(ctx, r.merchant, r.amount, source) }
                    "Plačilo: ${r.merchant} · ${r.amount} €"
                }
            }
        }
        Store.logCaptured(CapturedNotif(now, source, title, text, resultText))
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
