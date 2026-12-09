package app.lucid.debloat.adb

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import app.lucid.debloat.LucidApp
import app.lucid.debloat.MainActivity
import app.lucid.debloat.R
import kotlinx.coroutines.runBlocking
import kotlin.concurrent.thread

object PairingNotifier {
    const val KEY_CODE = "pairing_code"
    private const val CHANNEL = "pairing"
    private const val ID = 4201

    private fun manager(ctx: Context): NotificationManager {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Pairing", NotificationManager.IMPORTANCE_HIGH),
            )
        }
        return nm
    }

    private fun openApp(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, 1,
        Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** The reply box that lets you type the code without leaving the pairing dialog. */
    fun prompt(ctx: Context) {
        val remoteInput = RemoteInput.Builder(KEY_CODE).setLabel("6-digit pairing code").build()
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
        val reply = PendingIntent.getBroadcast(
            ctx, 0, Intent(ctx, PairingReplyReceiver::class.java).setPackage(ctx.packageName), flags,
        )
        val action = Notification.Action.Builder(
            Icon.createWithResource(ctx, R.drawable.ic_stat_lucid), "Enter code", reply,
        ).addRemoteInput(remoteInput).build()

        val n = Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_lucid)
            .setContentTitle("Pair Lucid with this phone")
            .setContentText("Tap “Pair device with pairing code”, then type the code here.")
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .addAction(action)
            .build()
        manager(ctx).notify(ID, n)
    }

    fun status(ctx: Context, title: String, text: String, done: Boolean) {
        val n = Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_lucid)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openApp(ctx))
            .setAutoCancel(true)
            .setOngoing(!done)
            .build()
        manager(ctx).notify(ID, n)
    }

    fun clear(ctx: Context) = manager(ctx).cancel(ID)
}

class PairingReplyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val appCtx = context.applicationContext
        val code = RemoteInput.getResultsFromIntent(intent)
            ?.getCharSequence(PairingNotifier.KEY_CODE)?.toString()?.filter { it.isDigit() }.orEmpty()
        val controller = (appCtx as LucidApp).adb
        val pending = goAsync()

        if (code.length != 6) {
            PairingNotifier.status(appCtx, "That code wasn't 6 digits", "Tap “Enter code” and try again.", done = false)
            PairingNotifier.prompt(appCtx)
            pending.finish()
            return
        }

        PairingNotifier.status(appCtx, "Pairing…", "Hold on a moment.", done = false)
        thread(name = "lucid-pairing") {
            val paired = try {
                runBlocking { controller.pair(code) }
            } finally {
                pending.finish()
            }
            if (paired.isSuccess) {
                PairingNotifier.status(appCtx, "Paired", "Connecting…", done = false)
                val connected = runBlocking { controller.connect() }
                if (connected) {
                    PairingNotifier.status(appCtx, "Connected", "Open Lucid to start cleaning.", done = true)
                } else {
                    PairingNotifier.status(appCtx, "Paired", "Open Lucid and tap Connect.", done = true)
                }
            } else {
                PairingNotifier.status(
                    appCtx, "Pairing failed",
                    paired.exceptionOrNull()?.message ?: "Check the code and try again.", done = true,
                )
            }
        }
    }
}
