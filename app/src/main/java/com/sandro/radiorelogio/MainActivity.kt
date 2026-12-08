package com.sandro.radiorelogio

import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sandro.radiorelogio.alarm.AlarmScheduler
import com.sandro.radiorelogio.alarm.Sunrise
import com.sandro.radiorelogio.data.AlarmMode
import com.sandro.radiorelogio.data.AlarmPrefs
import com.sandro.radiorelogio.data.AlarmSettings
import com.sandro.radiorelogio.ui.LedRed
import com.sandro.radiorelogio.ui.SevenSegmentTime
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        val startSunrise = intent?.getBooleanExtra("sunrise", false) ?: false
        val startRing = intent?.getBooleanExtra("ring", false) ?: false
        setContent {
            RadioRelogioApp(startSunrise = startSunrise, startRing = startRing)
        }
    }
}

@Composable
fun RadioRelogioApp(startSunrise: Boolean, startRing: Boolean) {
    val context = LocalContext.current
    val prefs = remember { AlarmPrefs(context) }
    var settings by remember { mutableStateOf(prefs.load()) }
    var now by remember { mutableStateOf(Date()) }
    var showAlarmDialog by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var ringing by remember { mutableStateOf(startRing) }
    var sunriseActive by remember { mutableStateOf(startSunrise) }
    var sunriseProgress by remember { mutableStateOf(0f) }
    var sunriseDurationSec by remember { mutableStateOf(settings.sunriseMinutes * 60) }
    var ringtone by remember { mutableStateOf<Ringtone?>(null) }

    fun save(s: AlarmSettings) {
        settings = s
        prefs.save(s)
        AlarmScheduler.schedule(context)
    }

    fun applyScreenBrightness(value: Float) {
        val activity = context as? ComponentActivity
        activity?.window?.let { w ->
            val attrs = w.attributes
            attrs.screenBrightness = value.coerceIn(0.05f, 1f)
            w.attributes = attrs
        }
    }

    // Relógio: atualiza a cada segundo.
    LaunchedEffect(Unit) {
        while (true) {
            now = Date()
            delay(1000)
        }
    }

    // Nascer do sol: avança o progresso e o brilho da tela.
    LaunchedEffect(sunriseActive) {
        if (!sunriseActive) return@LaunchedEffect
        val start = System.currentTimeMillis()
        while (sunriseActive) {
            val elapsed = (System.currentTimeMillis() - start) / 1000f
            val p = (elapsed / sunriseDurationSec).coerceIn(0f, 1f)
            sunriseProgress = p
            applyScreenBrightness(Sunrise.brightnessForProgress(p))
            if (p >= 1f) {
                sunriseActive = false
                // Se o modo inclui som, toca na hora do alarme.
                if (settings.mode != AlarmMode.SUNRISE_ONLY) ringing = true
                break
            }
            delay(500)
        }
    }

    // Toca o alarme clássico quando entra em ringing.
    LaunchedEffect(ringing) {
        if (ringing) {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            val r = RingtoneManager.getRingtone(context, uri)
            ringtone = r
            r?.play()
        } else {
            ringtone?.stop()
            ringtone = null
            applyScreenBrightness(settings.brightness)
        }
    }

    // Brilho da tela fora do nascer do sol.
    LaunchedEffect(settings.brightness, settings.keepScreenOn) {
        if (!sunriseActive && !ringing) applyScreenBrightness(settings.brightness)
        val activity = context as? ComponentActivity
        activity?.window?.let { w ->
            if (settings.keepScreenOn) w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            else w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val cal = Calendar.getInstance().apply { time = now }
    val hour24 = cal.get(Calendar.HOUR_OF_DAY)
    val minute = cal.get(Calendar.MINUTE)
    val second = cal.get(Calendar.SECOND)
    val isPm = hour24 >= 12
    val displayHour = if (settings.is24h) hour24 else {
        val h = hour24 % 12
        if (h == 0) 12 else h
    }
    val hoursStr = "%02d".format(displayHour)
    val minutesStr = "%02d".format(minute)
    val secondsStr = "%02d".format(second)
    val dateStr = SimpleDateFormat("EEE, d MMM yyyy", Locale("pt", "BR")).format(now)

    // Fundo: preto ou avermelhado, como no mostrador da foto.
    // O avermelhado é um vermelho bem escuro, não vivo, para não cansar à noite.
    val backgroundColor = when {
        sunriseActive -> Sunrise.colorForProgress(sunriseProgress)
        settings.backgroundReddish -> Color(0xFF2E0A05)
        else -> Color.Black
    }
    // Brilho do mostrador: controla a intensidade do vermelho dos dígitos.
    val ledColor = if (sunriseActive) Color.White else LedRed.copy(alpha = settings.displayBrightness.coerceIn(0.2f, 1f))
    val dimRed = LedRed.copy(alpha = 0.55f)

    Box(
        modifier = Modifier.fillMaxSize().background(backgroundColor).padding(16.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    text = if (settings.enabled) "ALARM ${"%02d:%02d".format(settings.hour, settings.minute)}" else "ALARM",
                    color = dimRed, fontSize = 14.sp, fontWeight = FontWeight.Bold
                )
                Text(text = dateStr, color = dimRed, fontSize = 14.sp)
            }
            if (!settings.is24h) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(text = if (isPm) "PM" else "AM", color = dimRed, fontSize = 13.sp)
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            // Mostrador principal, como na foto: dígitos vermelhos alongados.
            SevenSegmentTime(hours = hoursStr, minutes = minutesStr, seconds = secondsStr, color = ledColor)
            Spacer(modifier = Modifier.height(6.dp))
            // Faixinha decorativa, só visual, imitando a escala do rádio da foto. Não é rádio.
            Text(text = "FM  88  92  98  104  108  MHz    •    AM  530  800  1000  1300  1700  kHz", color = dimRed.copy(alpha = 0.5f), fontSize = 10.sp)
            Spacer(modifier = Modifier.weight(1f))
            if (sunriseActive) {
                Text(text = "Nascer do sol  ${(sunriseProgress * 100).toInt()}%", color = Color.White, fontSize = 16.sp)
                Spacer(modifier = Modifier.height(12.dp))
                Button(onClick = { sunriseActive = false; applyScreenBrightness(settings.brightness) }) {
                    Text("Parar nascer do sol")
                }
            } else {
                Row(horizontalArrangement = Arrangement.Center) {
                    Button(
                        onClick = { showAlarmDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3A0D08), contentColor = LedRed)
                    ) { Text("Despertador") }
                    Spacer(modifier = Modifier.width(10.dp))
                    Button(
                        onClick = { sunriseDurationSec = 30; sunriseProgress = 0f; sunriseActive = true },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3A0D08), contentColor = LedRed)
                    ) { Text("Testar nascer do sol") }
                    Spacer(modifier = Modifier.width(10.dp))
                    Button(
                        onClick = { showSettings = true },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3A0D08), contentColor = LedRed)
                    ) { Text("Ajustes") }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }

    if (ringing) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Despertador") },
            text = { Text("Hora de acordar. Soneca de 9 minutos ou dispensar.") },
            confirmButton = {
                TextButton(onClick = { ringing = false }) { Text("Dispensar") }
            },
            dismissButton = {
                TextButton(onClick = {
                    ringing = false
                    AlarmScheduler.snooze(context)
                }) { Text("Soneca 9 min") }
            }
        )
    }

    if (showAlarmDialog) {
        var tmpHour by remember { mutableStateOf(settings.hour) }
        var tmpMinute by remember { mutableStateOf(settings.minute) }
        var tmpEnabled by remember { mutableStateOf(settings.enabled) }
        var tmpMode by remember { mutableStateOf(settings.mode) }
        AlertDialog(
            onDismissRequest = { showAlarmDialog = false },
            title = { Text("Despertador") },
            text = {
                Column {
                    Text("Hora: %02d:%02d".format(tmpHour, tmpMinute))
                    Row {
                        Button(onClick = { tmpHour = (tmpHour + 1) % 24 }) { Text("Hora +") }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(onClick = { tmpMinute = (tmpMinute + 5) % 60 }) { Text("Min +5") }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Modo do alarme:")
                    listOf(AlarmMode.CLASSIC to "Clássico (só som)", AlarmMode.SUNRISE_ONLY to "Só nascer do sol (só luz)", AlarmMode.BOTH to "Os dois (luz + som)").forEach { (mode, label) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { tmpMode = mode }) {
                                Text(if (tmpMode == mode) "● $label" else "○ $label")
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Ativado")
                        Switch(checked = tmpEnabled, onCheckedChange = { tmpEnabled = it })
                    }
                    TextButton(onClick = {
                        save(settings.copy(hour = tmpHour, minute = tmpMinute, enabled = tmpEnabled, mode = tmpMode))
                        showAlarmDialog = false
                    }) { Text("Salvar alarme") }
                }
            },
            confirmButton = { TextButton(onClick = { showAlarmDialog = false }) { Text("Fechar") } }
        )
    }

    if (showSettings) {
        AlertDialog(
            onDismissRequest = { showSettings = false },
            title = { Text("Ajustes") },
            text = {
                Column {
                    Text("Fundo do mostrador")
                    Row {
                        Button(onClick = { save(settings.copy(backgroundReddish = false)) }) { Text("Preto") }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(onClick = { save(settings.copy(backgroundReddish = true)) }) { Text("Avermelhado") }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Brilho do mostrador: ${(settings.displayBrightness * 100).toInt()}%")
                    Slider(value = settings.displayBrightness, onValueChange = { save(settings.copy(displayBrightness = it)) }, valueRange = 0.2f..1f)
                    Text("Brilho da tela: ${(settings.brightness * 100).toInt()}%")
                    Slider(value = settings.brightness, onValueChange = { save(settings.copy(brightness = it)) }, valueRange = 0.1f..1f)
                    Text("Nascer do sol: ${settings.sunriseMinutes} min antes")
                    Row {
                        listOf(20, 30, 40).forEach { d ->
                            TextButton(onClick = { save(settings.copy(sunriseMinutes = d)) }) {
                                Text(if (settings.sunriseMinutes == d) "● $d min" else "$d min")
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Formato 24h")
                        Switch(checked = settings.is24h, onCheckedChange = { save(settings.copy(is24h = it)) })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Manter tela ligada")
                        Switch(checked = settings.keepScreenOn, onCheckedChange = { save(settings.copy(keepScreenOn = it)) })
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSettings = false }) { Text("Fechar") } }
        )
    }
}
