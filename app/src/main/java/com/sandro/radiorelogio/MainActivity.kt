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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.input.KeyboardType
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
import com.sandro.radiorelogio.ui.SevenSegmentDate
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
    var showMenu by remember { mutableStateOf(false) }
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

    LaunchedEffect(Unit) {
        while (true) {
            now = Date()
            delay(1000)
        }
    }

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
                if (settings.mode != AlarmMode.SUNRISE_ONLY) ringing = true
                break
            }
            delay(500)
        }
    }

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
    // Data no formato DD/MM/YYYY, ex: 11/12/2026, no mesmo estilo do relógio.
    val dateStr = SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR")).format(now)

    val backgroundColor = when {
        sunriseActive -> Sunrise.colorForProgress(sunriseProgress)
        settings.backgroundReddish -> Color(0xFF2E0A05)
        else -> Color.Black
    }
    val ledColor = if (sunriseActive) Color.White else LedRed.copy(alpha = settings.displayBrightness.coerceIn(0.2f, 1f))
    val dimRed = LedRed.copy(alpha = 0.55f)

    Box(modifier = Modifier.fillMaxSize().background(backgroundColor)) {
        Column(
            modifier = Modifier.fillMaxSize().padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Topo: alarme à esquerda, menu de três pontinhos no canto superior direito.
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (settings.enabled) "ALARM ${"%02d:%02d".format(settings.hour, settings.minute)}" else "ALARM",
                    color = dimRed, fontSize = 15.sp, fontWeight = FontWeight.Bold
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!settings.is24h) {
                        Text(text = if (isPm) "PM" else "AM", color = dimRed, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Box {
                        IconButton(onClick = { showMenu = true }) {
                            Icon(imageVector = Icons.Filled.MoreVert, contentDescription = "Menu", tint = dimRed)
                        }
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("Despertador") },
                                onClick = { showMenu = false; showAlarmDialog = true }
                            )
                            DropdownMenuItem(
                                text = { Text("Testar nascer do sol") },
                                onClick = { showMenu = false; sunriseDurationSec = 30; sunriseProgress = 0f; sunriseActive = true }
                            )
                            DropdownMenuItem(
                                text = { Text("Ajustes") },
                                onClick = { showMenu = false; showSettings = true }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            // Relógio no meio da tela, ocupando cerca de 80% da largura.
            Box(modifier = Modifier.fillMaxWidth(0.85f), contentAlignment = Alignment.Center) {
                SevenSegmentTime(hours = hoursStr, minutes = minutesStr, seconds = secondsStr, color = ledColor)
            }

            Spacer(modifier = Modifier.height(28.dp))

            // Data no mesmo estilo do relógio, DD/MM/YYYY.
            SevenSegmentDate(date = dateStr, color = ledColor)

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "FM  88  92  98  104  108  MHz    •    AM  530  800  1000  1300  1700  kHz",
                color = dimRed.copy(alpha = 0.5f), fontSize = 11.sp
            )

            Spacer(modifier = Modifier.weight(1f))

            if (sunriseActive) {
                Text(text = "Nascer do sol  ${(sunriseProgress * 100).toInt()}%", color = Color.White, fontSize = 18.sp)
                Spacer(modifier = Modifier.height(16.dp))
                Button(onClick = { sunriseActive = false; applyScreenBrightness(settings.brightness) }) {
                    Text("Parar nascer do sol")
                }
            } else {
                // Botões agora ficam no menu de três pontinhos no canto superior direito.
                Spacer(modifier = Modifier.height(48.dp))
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
        var tmpHourStr by remember { mutableStateOf("%02d".format(settings.hour)) }
        var tmpMinuteStr by remember { mutableStateOf("%02d".format(settings.minute)) }
        var tmpMode by remember { mutableStateOf(settings.mode) }
        var tmpEnabled by remember { mutableStateOf(settings.enabled) }
        AlertDialog(
            onDismissRequest = { showAlarmDialog = false },
            title = { Text("Despertador", fontSize = 20.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    Text("Hora do alarme", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text("Digite a hora, só números", fontSize = 14.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = tmpHourStr,
                            onValueChange = { v ->
                                val digits = v.filter { it.isDigit() }.take(2)
                                tmpHourStr = digits
                            },
                            label = { Text("Hora") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.width(96.dp)
                        )
                        Text(":", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        OutlinedTextField(
                            value = tmpMinuteStr,
                            onValueChange = { v ->
                                val digits = v.filter { it.isDigit() }.take(2)
                                tmpMinuteStr = digits
                            },
                            label = { Text("Min") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.width(96.dp)
                        )
                    }
                    Text("Modo do alarme", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            AlarmMode.CLASSIC to "Clássico (só som)",
                            AlarmMode.SUNRISE_ONLY to "Só nascer do sol (só luz)",
                            AlarmMode.BOTH to "Os dois (luz + som)"
                        ).forEach { (mode, label) ->
                            Button(
                                onClick = { tmpMode = mode },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (tmpMode == mode) Color(0xFF3A0D08) else Color(0xFF222222),
                                    contentColor = Color.White
                                )
                            ) { Text(if (tmpMode == mode) "● $label" else "○ $label") }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Alarme ativado", fontSize = 16.sp)
                        Switch(checked = tmpEnabled, onCheckedChange = { tmpEnabled = it })
                    }
                    Button(
                        onClick = {
                            val h = (tmpHourStr.toIntOrNull() ?: settings.hour).coerceIn(0, 23)
                            val m = (tmpMinuteStr.toIntOrNull() ?: settings.minute).coerceIn(0, 59)
                            save(settings.copy(hour = h, minute = m, enabled = tmpEnabled, mode = tmpMode))
                            showAlarmDialog = false
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Salvar alarme") }
                }
            },
            confirmButton = { TextButton(onClick = { showAlarmDialog = false }) { Text("Fechar") } }
        )
    }

    if (showSettings) {
        AlertDialog(
            onDismissRequest = { showSettings = false },
            title = { Text("Ajustes", fontSize = 20.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Fundo do mostrador", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { save(settings.copy(backgroundReddish = false)) },
                                modifier = Modifier.weight(1f)
                            ) { Text(if (!settings.backgroundReddish) "● Preto" else "Preto") }
                            Button(
                                onClick = { save(settings.copy(backgroundReddish = true)) },
                                modifier = Modifier.weight(1f)
                            ) { Text(if (settings.backgroundReddish) "● Avermelhado" else "Avermelhado") }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Brilho do mostrador: ${(settings.displayBrightness * 100).toInt()}%", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Slider(value = settings.displayBrightness, onValueChange = { save(settings.copy(displayBrightness = it)) }, valueRange = 0.2f..1f)
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Brilho da tela: ${(settings.brightness * 100).toInt()}%", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Slider(value = settings.brightness, onValueChange = { save(settings.copy(brightness = it)) }, valueRange = 0.1f..1f)
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Nascer do sol: ${settings.sunriseMinutes} min antes do alarme", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            listOf(20, 30, 40).forEach { d ->
                                Button(
                                    onClick = { save(settings.copy(sunriseMinutes = d)) },
                                    modifier = Modifier.weight(1f)
                                ) { Text(if (settings.sunriseMinutes == d) "● $d min" else "$d min") }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Formato 24h", fontSize = 16.sp)
                        Switch(checked = settings.is24h, onCheckedChange = { save(settings.copy(is24h = it)) })
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Manter tela ligada", fontSize = 16.sp)
                        Switch(checked = settings.keepScreenOn, onCheckedChange = { save(settings.copy(keepScreenOn = it)) })
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSettings = false }) { Text("Fechar") } }
        )
    }
}
