package com.sandro.radiorelogio.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.sandro.radiorelogio.MainActivity
import com.sandro.radiorelogio.data.AlarmMode
import com.sandro.radiorelogio.data.AlarmPrefs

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
        // Reagenda para o dia seguinte: sem isso o alarme era de uso único.
        // No modo só nascer do sol não há disparo de som, então quem reagenda
        // é o início do nascer do sol; nos outros modos, o disparo do som.
        val mode = AlarmPrefs(context).load().mode
        if (intent.action == AlarmScheduler.ACTION_RING ||
            (intent.action == AlarmScheduler.ACTION_SUNRISE_START && mode == AlarmMode.SUNRISE_ONLY)
        ) {
            AlarmScheduler.schedule(context, forceNextDay = true)
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            AlarmScheduler.schedule(context)
        }
    }
}
