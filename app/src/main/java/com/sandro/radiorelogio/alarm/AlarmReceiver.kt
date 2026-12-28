package com.sandro.radiorelogio.alarm

import android.Manifest
import android.app.ActivityManager
import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.sandro.radiorelogio.MainActivity

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Modo só nascer do sol: na hora do alarme só reagenda o dia
        // seguinte, sem abrir tela nem tocar (ver AlarmScheduler).
        if (intent.action == AlarmScheduler.ACTION_RESCHEDULE) {
            AlarmScheduler.schedule(context, forceNextDay = true)
            return
        }
        val isSunrise = intent.action == AlarmScheduler.ACTION_SUNRISE_START
        val main = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            if (isSunrise) putExtra("sunrise", true) else putExtra("ring", true)
        }

        // Com o app aberto (uso previsto: celular deitado como relógio),
        // abrir direto funciona e evita a notificação heads-up que o
        // full-screen intent vira com a tela desbloqueada em uso.
        // Em segundo plano/bloqueado, startActivity() a partir do receiver
        // pode ser bloqueado pelo Android 10+ (background activity launch);
        // o caminho oficial para despertador é a notificação com
        // full-screen intent, que o sistema lança sobre a tela de bloqueio.
        val posted = !isAppForeground(context) &&
            postFullScreenNotification(context, main, isSunrise)
        // Sem notificação postada, ou com o full-screen intent desligado
        // nas configurações (Android 14+), a notificação sozinha vira só
        // um aviso silencioso: tenta abrir direto também.
        // Idem com a tela acesa e desbloqueada (ex.: usando outro app):
        // nesse caso o sistema NÃO lança o full-screen intent, só mostra
        // um heads-up silencioso — e quem toca é a MainActivity, então
        // sem abrir direto o alarme não tocaria. Se a abertura direta for
        // bloqueada, o heads-up continua lá como reserva; se abrir, a
        // MainActivity cancela a notificação ao iniciar.
        // Bloqueado ou com a tela apagada, vale só o full-screen intent,
        // que o sistema lança sobre a tela de bloqueio (evita abrir duas
        // vezes a mesma tela).
        if (!posted || !canUseFullScreenIntent(context) || isScreenOnAndUnlocked(context)) {
            context.startActivity(main)
        }

        // Reagenda para o dia seguinte: sem isso o alarme era de uso único.
        // Quem reagenda é o disparo do som; no modo só nascer do sol, o
        // disparo silencioso ACTION_RESCHEDULE na hora do alarme (tratado
        // no início). O início do nascer do sol NÃO reagenda: com alarme
        // logo depois da meia-noite ele ainda pertence à noite anterior
        // e forceNextDay pularia a noite seguinte.
        // Soneca não reagenda o dia seguinte: isso já foi feito no disparo
        // original. Reagendar aqui com forceNextDay depois da meia-noite
        // (alarme 23:55, soneca 00:04) pularia o alarme da noite seguinte.
        val isSnooze = intent.getBooleanExtra(AlarmScheduler.EXTRA_SNOOZE, false)
        if (intent.action == AlarmScheduler.ACTION_RING && !isSnooze) {
            AlarmScheduler.schedule(context, forceNextDay = true)
        }
    }

    private fun isAppForeground(context: Context): Boolean {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val own = am.runningAppProcesses?.firstOrNull { it.pid == android.os.Process.myPid() }
        return own != null &&
            own.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE
    }

    private fun isScreenOnAndUnlocked(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        return pm.isInteractive && !km.isKeyguardLocked
    }

    private fun canUseFullScreenIntent(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return true
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        return nm.canUseFullScreenIntent()
    }

    /** Retorna false se não dá para postar (sem permissão de notificação),
     *  para o chamador cair no startActivity() direto. */
    private fun postFullScreenNotification(
        context: Context,
        main: Intent,
        isSunrise: Boolean
    ): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        // minSdk 26: canal sempre existe. Sem som no canal: quem toca é a
        // MainActivity (ringtone de alarme), para não duplicar.
        val channel = NotificationChannel(
            CHANNEL_ID, "Despertador", NotificationManager.IMPORTANCE_HIGH
        ).apply {
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            setSound(null, null)
        }
        nm.createNotificationChannel(channel)
        // Se o usuário rebaixou/desligou o canal nas configurações, o
        // createNotificationChannel não desfaz isso e o full-screen intent
        // não lança: retorna false para tentar abrir direto.
        val effective = nm.getNotificationChannel(CHANNEL_ID)
        if (effective == null ||
            effective.importance < NotificationManager.IMPORTANCE_HIGH
        ) {
            return false
        }

        val pending = PendingIntent.getActivity(
            context,
            if (isSunrise) 10 else 11,
            main,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(if (isSunrise) "Nascer do sol" else "Despertador")
            .setContentText(if (isSunrise) "Começando o nascer do sol" else "Hora de acordar")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(pending)
            .setFullScreenIntent(pending, true)
            .setAutoCancel(true)
            .setOngoing(true)
            .build()
        nm.notify(NOTIFICATION_ID, notification)
        return true
    }

    companion object {
        const val CHANNEL_ID = "alarme"
        const val NOTIFICATION_ID = 1001
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Boot, troca de fuso ou ajuste manual do relógio: o horário
        // absoluto agendado fica errado, então reagenda pela hora local.
        if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == Intent.ACTION_TIMEZONE_CHANGED ||
            intent.action == Intent.ACTION_TIME_CHANGED
        ) {
            AlarmScheduler.schedule(context)
        }
    }
}
