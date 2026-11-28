package com.egron.lampan

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

class TvBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        try {
            context.startActivity(Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra("TV_BOOT", true)
            })
        } catch (error: Exception) {
            Log.w("LampanTV", "Boot activity launch failed", error)
        }
    }
}
