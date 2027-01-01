package si.mojefinance.notif

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import si.mojefinance.R
import si.mojefinance.data.PendingPayment
import si.mojefinance.data.Store
import si.mojefinance.data.formatEur
import si.mojefinance.ui.MainActivity

/** Obvestila, ki jih pošilja aplikacija. */
object Notifier {
    private const val CH_CATEGORY = "razvrstitev"
    private const val CH_SAVED = "shranjeno"
    private const val CH_ACCOUNT = "racun"
    private const val ID_LOGIN = 1
    private const val ID_SAVED = 2

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_CATEGORY, "Plačila za razvrstitev", NotificationManager.IMPORTANCE_DEFAULT)
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_SAVED, "Samodejno shranjena plačila", NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_ACCOUNT, "Prijava in napake", NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    private fun canPost(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    private fun openApp(ctx: Context, tab: String, requestCode: Int): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_TAB, tab)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(
            ctx, requestCode, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun post(ctx: Context, id: Int, builder: NotificationCompat.Builder, publicText: String?) {
        if (!canPost(ctx)) return
        if (publicText != null && Store.hideAmounts) {
            val pub = NotificationCompat.Builder(ctx, CH_CATEGORY)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("Moje Finance")
                .setContentText(publicText)
                .build()
            builder.setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(pub)
        }
        try {
            NotificationManagerCompat.from(ctx).notify(id, builder.build())
        } catch (_: SecurityException) {
        }
    }

    private fun idFor(paymentId: String) = 1000 + (paymentId.hashCode() and 0x7fffff)

    fun categorize(ctx: Context, p: PendingPayment) {
        val b = NotificationCompat.Builder(ctx, CH_CATEGORY)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("${p.merchant} · ${formatEur(p.amount)}")
            .setContentText("Tapni in izberi kategorijo")
            .setContentIntent(openApp(ctx, MainActivity.TAB_PENDING, 10))
            .setAutoCancel(true)
        post(ctx, idFor(p.id), b, "Novo plačilo – izberi kategorijo")
    }

    fun cancelFor(ctx: Context, paymentId: String) {
        NotificationManagerCompat.from(ctx).cancel(idFor(paymentId))
    }

    fun saved(ctx: Context, merchant: String, amount: Double, category: String) {
        val b = NotificationCompat.Builder(ctx, CH_SAVED)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Shranjeno: $merchant · ${formatEur(amount)}")
            .setContentText("Kategorija: ${Store.label(category, false)}")
            .setContentIntent(openApp(ctx, MainActivity.TAB_ENTRY, 11))
            .setAutoCancel(true)
        post(ctx, ID_SAVED, b, "Plačilo shranjeno")
    }

    fun needsLogin(ctx: Context) {
        val b = NotificationCompat.Builder(ctx, CH_ACCOUNT)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Potrebna je ponovna prijava z Googlom")
            .setContentText("Odpri aplikacijo, da se vnosi pošljejo v tabelo.")
            .setContentIntent(openApp(ctx, MainActivity.TAB_ENTRY, 12))
            .setAutoCancel(true)
        post(ctx, ID_LOGIN, b, null)
    }
}
