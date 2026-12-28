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
    const val ACTION_RESCHEDULE = "com.sandro.radiorelogio.ALARM_RESCHEDULE"
    const val EXTRA_SNOOZE = "com.sandro.radiorelogio.EXTRA_SNOOZE"

    fun schedule(context: Context, forceNextDay: Boolean = false) {
        val prefs = AlarmPrefs(context)
        val s = prefs.load()
        if (!s.enabled) {
            // Desativar cancela tudo, inclusive a soneca pendente.
            cancel(context, includeSnooze = true)
            return
        }
        // Limpa disparos anteriores: sem isso, trocar de modo (ex.: ambos -> clássico)
        // deixava o nascer do sol antigo agendado, e vice-versa.
        // A soneca NÃO entra aqui: salvar qualquer ajuste (ex.: arrastar o
        // slider de brilho) chama schedule() e não pode cancelar a soneca.
        cancel(context, includeSnooze = false)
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
        } else {
            // Só nascer do sol: disparo silencioso na hora do alarme só
            // para reagendar o dia seguinte. Reagendar no início do
            // nascer do sol quebrava dois casos: alarme logo depois da
            // meia-noite (nascer 23:40, alarme 00:10) pulava a noite
            // seguinte, e ajuste/boot dentro da janela do nascer do sol
            // (início já passado, sem disparo de som) matava a cadeia
            // diária. Na hora do alarme, forceNextDay sempre cai no dia
            // certo, e este disparo existe mesmo se o nascer foi pulado.
            val rescheduleIntent = Intent(context, AlarmReceiver::class.java).apply { action = ACTION_RESCHEDULE }
            val reschedulePending = PendingIntent.getBroadcast(context, 4, rescheduleIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            setExact(alarmManager, alarmCal.timeInMillis, reschedulePending)
        }

        // Nascer do sol começa antes, exceto no modo clássico.
        if (s.mode != AlarmMode.CLASSIC) {
            val sunriseCal = Calendar.getInstance().apply {
                timeInMillis = alarmCal.timeInMillis - s.sunriseMinutes * 60L * 1000L
            }
            // Só agenda se o início ainda está no futuro. Se o alarme foi
            // marcado para daqui a menos que sunriseMinutes (ou o aparelho
            // reiniciou / um ajuste foi salvo já dentro da janela), o
            // horário calculado fica no passado e o AlarmManager dispararia
            // na hora, reiniciando o nascer do sol do zero e estendendo a
            // luz para depois do alarme. Nesse dia vale só o som na hora
            // certa; o nascer do sol volta no dia seguinte.
            if (sunriseCal.timeInMillis > System.currentTimeMillis()) {
                val sunriseIntent = Intent(context, AlarmReceiver::class.java).apply { action = ACTION_SUNRISE_START }
                val sunrisePending = PendingIntent.getBroadcast(context, 1, sunriseIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                setExact(alarmManager, sunriseCal.timeInMillis, sunrisePending)
            }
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

    fun cancel(context: Context, includeSnooze: Boolean = true) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        // Código 3 é a soneca: só cancela ao desativar o alarme, não a
        // cada reagendamento (salvar ajustes chama schedule()).
        val targets = if (includeSnooze) {
            listOf(1 to ACTION_SUNRISE_START, 2 to ACTION_RING, 3 to ACTION_RING, 4 to ACTION_RESCHEDULE)
        } else {
            listOf(1 to ACTION_SUNRISE_START, 2 to ACTION_RING, 4 to ACTION_RESCHEDULE)
        }
        targets.forEach { (code, action) ->
            val intent = Intent(context, AlarmReceiver::class.java).apply { this.action = action }
            val pending = PendingIntent.getBroadcast(context, code, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            alarmManager.cancel(pending)
        }
    }

    /** Soneca de 9 minutos, padrão dos rádio-relógios. */
    fun snooze(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val time = System.currentTimeMillis() + 9L * 60L * 1000L
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            action = ACTION_RING
            putExtra(EXTRA_SNOOZE, true)
        }
        val pending = PendingIntent.getBroadcast(context, 3, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        setExact(alarmManager, time, pending)
    }
}
