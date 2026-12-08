package com.sandro.radiorelogio.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.sandro.radiorelogio.MainActivity

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val main = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            when (intent.action) {
                AlarmScheduler.ACTION_SUNRISE_START -> putExtra("sunrise", true)
                AlarmScheduler.ACTION_RING -> putExtra("ring", true)
            }
        }
        context.startActivity(main)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            AlarmScheduler.schedule(context)
        }
    }
}
