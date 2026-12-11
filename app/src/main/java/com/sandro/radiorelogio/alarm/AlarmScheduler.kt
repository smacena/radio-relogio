package com.sandro.radiorelogio.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.sandro.radiorelogio.data.AlarmMode
import com.sandro.radiorelogio.data.AlarmPrefs
import java.util.Calendar

object AlarmScheduler {
    const val ACTION_SUNRISE_START = "com.sandro.radiorelogio.ALARM_SUNRISE_START"
    const val ACTION_RING = "com.sandro.radiorelogio.ALARM_RING"

    fun schedule(context: Context, forceNextDay: Boolean = false) {
        val prefs = AlarmPrefs(context)
        val s = prefs.load()
        if (!s.enabled) {
            cancel(context)
            return
        }
        // Limpa disparos anteriores: sem isso, trocar de modo (ex.: ambos -> clássico)
        // deixava o nascer do sol antigo agendado, e vice-versa.
        cancel(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        val alarmCal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, s.hour)
            set(Calendar.MINUTE, s.minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (forceNextDay || timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }

        // Toca o som na hora do alarme, exceto no modo só nascer do sol.
        if (s.mode != AlarmMode.SUNRISE_ONLY) {
            val ringIntent = Intent(context, AlarmReceiver::class.java).apply { action = ACTION_RING }
            val ringPending = PendingIntent.getBroadcast(context, 2, ringIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            setExact(alarmManager, alarmCal.timeInMillis, ringPending)
        }

        // Nascer do sol começa antes, exceto no modo clássico.
        if (s.mode != AlarmMode.CLASSIC) {
            val sunriseCal = Calendar.getInstance().apply {
                timeInMillis = alarmCal.timeInMillis - s.sunriseMinutes * 60L * 1000L
            }
            val sunriseIntent = Intent(context, AlarmReceiver::class.java).apply { action = ACTION_SUNRISE_START }
            val sunrisePending = PendingIntent.getBroadcast(context, 1, sunriseIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            setExact(alarmManager, sunriseCal.timeInMillis, sunrisePending)
        }
    }

    private fun setExact(manager: AlarmManager, time: Long, pending: PendingIntent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (manager.canScheduleExactAlarms()) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, pending)
            } else {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, pending)
            }
        } else {
            manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, pending)
        }
    }

    fun cancel(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        // Inclui o código 3 (soneca), que antes não era cancelado.
        listOf(1 to ACTION_SUNRISE_START, 2 to ACTION_RING, 3 to ACTION_RING).forEach { (code, action) ->
            val intent = Intent(context, AlarmReceiver::class.java).apply { this.action = action }
            val pending = PendingIntent.getBroadcast(context, code, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            alarmManager.cancel(pending)
        }
    }

    /** Soneca de 9 minutos, padrão dos rádio-relógios. */
    fun snooze(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val time = System.currentTimeMillis() + 9L * 60L * 1000L
        val intent = Intent(context, AlarmReceiver::class.java).apply { action = ACTION_RING }
        val pending = PendingIntent.getBroadcast(context, 3, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        setExact(alarmManager, time, pending)
    }
}
