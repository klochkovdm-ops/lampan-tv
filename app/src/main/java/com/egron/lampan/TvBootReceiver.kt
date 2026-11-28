package com.egron.lampan
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
class TvBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        runCatching { ContextCompat.startForegroundService(context, Intent(context, TvStartupService::class.java)) }
            .onFailure { Log.w("LampanTV", "Boot service failed", it) }
    }
}
