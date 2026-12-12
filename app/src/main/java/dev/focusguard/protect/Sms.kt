package dev.focusguard.protect

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import android.util.Log
import java.util.concurrent.atomic.AtomicInteger

/** Sends the one text message FocusGuard ever sends: a code to the chosen contact. */
object Sms {

    private const val ACTION_SENT = "dev.focusguard.SMS_SENT"
    private val requests = AtomicInteger()

    /** [done] is called on the main thread with whether the network accepted every part. */
    fun send(context: Context, number: String, text: String, done: (Boolean) -> Unit) {
        val app = context.applicationContext
        runCatching {
            var manager = app.getSystemService(SmsManager::class.java)
            val subscription = SubscriptionManager.getDefaultSmsSubscriptionId()
            if (subscription != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
                manager = manager.createForSubscriptionId(subscription)
            }
            val parts = manager.divideMessage(text)
            var waiting = parts.size
            var sent = true
            val request = requests.incrementAndGet()
            val action = "$ACTION_SENT.$request"
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    if (resultCode != Activity.RESULT_OK) sent = false
                    if (--waiting == 0) {
                        app.unregisterReceiver(this)
                        done(sent)
                    }
                }
            }
            app.registerReceiver(receiver, IntentFilter(action), Context.RECEIVER_NOT_EXPORTED)
            val results = ArrayList(
                parts.indices.map {
                    PendingIntent.getBroadcast(
                        app, request * 16 + it, Intent(action).setPackage(app.packageName),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT,
                    )
                },
            )
            manager.sendMultipartTextMessage(number, null, parts, results, null)
        }.onFailure {
            Log.w("FocusGuard", "could not send the code", it)
            done(false)
        }
    }
}
