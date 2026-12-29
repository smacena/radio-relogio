package com.sandro.radiorelogio

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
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
import androidx.compose.foundation.text.KeyboardActions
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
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
import com.sandro.radiorelogio.alarm.AlarmReceiver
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

// --- Postel + validação instantânea do horário do alarme ---
// Aceita o que ele digitar ou colar e conserta na hora, sem bloquear a
// digitação: vazio mantém o horário atual, um dígito vira dois (7 -> 07),
// fora da faixa é limitado ao extremo (24 -> 23, 99 -> 59) e colar
// "7:30", "730" ou "1930" num campo só separa hora e minuto.
internal fun normalizeAlarmHour(raw: String, fallback: Int): Int =
    raw.filter { it.isDigit() }.toIntOrNull()?.coerceIn(0, 23)
        ?: fallback.coerceIn(0, 23)

internal fun normalizeAlarmMinute(raw: String, fallback: Int): Int =
    raw.filter { it.isDigit() }.toIntOrNull()?.coerceIn(0, 59)
        ?: fallback.coerceIn(0, 59)

internal fun isAlarmHourOutOfRange(raw: String): Boolean =
    (raw.filter { it.isDigit() }.toIntOrNull() ?: 0) > 23

internal fun isAlarmMinuteOutOfRange(raw: String): Boolean =
    (raw.filter { it.isDigit() }.toIntOrNull() ?: 0) > 59

// Colagem/entrada múltipla com 3-4 dígitos vira (hora, minuto); digitação
// normal de um dígito por vez retorna null e segue campo a campo.
internal fun splitLooseTimeInput(raw: String, previous: String): Pair<String, String>? {
    val digits = raw.filter { it.isDigit() }
    if (digits.length !in 3..4) return null
    // Digitação normal acrescenta um dígito ao valor anterior ("07" -> "071"
    // não separa); colar por cima substitui ("07" -> "730" separa 7:30).
    val isPaste = raw.length - previous.length > 1 || !raw.startsWith(previous)
    if (!isPaste) return null
    return digits.dropLast(2) to digits.takeLast(2)
}

internal fun formatAlarmField(value: Int): String = "%02d".format(value)

// Opção pré-selecionada bem visível (efeito padrão + reação imediata):
// a escolhida fica vermelho-escura, em negrito e com ●; as outras, cinza
// com ○. Tocar troca a marca na hora, sem esperar salvar.
@Composable
private fun OptionButton(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        modifier = modifier,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (selected) Color(0xFF7A1408) else Color(0xFF222222),
            contentColor = Color.White
        )
    ) {
        Text(
            text = if (selected) "● $label" else "○ $label",
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
        )
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Acorda a tela e aparece por cima da tela de bloqueio quando o
        // alarme dispara com o aparelho bloqueado.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        // A notificação full-screen do alarme já cumpriu o papel ao abrir
        // esta tela; remove para não ficar pendurada na barra.
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .cancel(AlarmReceiver.NOTIFICATION_ID)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        val startSunrise = intent?.getBooleanExtra("sunrise", false) ?: false
        val startRing = intent?.getBooleanExtra("ring", false) ?: false
        // Sem permissão de notificações (Android 13+), o alarme em segundo
        // plano/bloqueado não consegue abrir a tela sozinho. Pede só na
        // abertura normal do relógio — nunca por cima do nascer do sol ou
        // do alarme tocando, onde o diálogo atrapalharia dispensar/soneca.
        if (!startSunrise && !startRing &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1002)
        }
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
    var sunriseFinished by remember { mutableStateOf(false) }
    var sunriseProgress by remember { mutableStateOf(0f) }
    var sunriseDurationSec by remember { mutableStateOf(settings.sunriseMinutes * 60) }
    var ringtone by remember { mutableStateOf<Ringtone?>(null) }

    // UI otimista + regra dos 0,1s: o estado visual muda na hora, antes de
    // persistir/agendar. Ajuste que não muda o alarme (brilho, fundo,
    // formato, tela ligada) não reagenda nada — arrastar o slider de
    // brilho não pode ficar cancelando e recriando alarmes a cada tick.
    fun save(s: AlarmSettings, rescheduleAlarm: Boolean = true) {
        settings = s
        prefs.save(s)
        if (rescheduleAlarm) AlarmScheduler.schedule(context)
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
                // Mantém a luz no máximo ao terminar: apagar exatamente na
                // hora do alarme anularia o modo só nascer do sol. Quem
                // encerra é o usuário no botão, ou o disparo do som (que
                // abre uma tela nova) nos outros modos.
                sunriseFinished = true
                // Sem tocar aqui: o som já tem disparo próprio no
                // AlarmManager na hora do alarme. Tocar ao fim do nascer
                // do sol fazia o "Testar nascer do sol" terminar tocando
                // o despertador, e duplicava/atrasava o toque real.
                sunriseDurationSec = settings.sunriseMinutes * 60
                break
            }
            delay(500)
        }
    }

    LaunchedEffect(ringing) {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        if (ringing) {
            applyScreenBrightness(1f)
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val r = uri?.let { RingtoneManager.getRingtone(context, it) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) r?.isLooping = true
            ringtone = r
            r?.play()
            vibrator.vibrate(
                VibrationEffect.createWaveform(longArrayOf(0, 500, 500), 0)
            )
        } else {
            ringtone?.stop()
            ringtone = null
            vibrator.cancel()
            if (!sunriseFinished) applyScreenBrightness(settings.brightness)
        }
    }

    LaunchedEffect(settings.brightness, settings.keepScreenOn, sunriseActive, sunriseFinished, ringing) {
        if (!sunriseActive && !sunriseFinished && !ringing) applyScreenBrightness(settings.brightness)
        val activity = context as? ComponentActivity
        activity?.window?.let { w ->
            if (settings.keepScreenOn || sunriseActive || sunriseFinished || ringing) w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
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
        sunriseFinished -> Sunrise.colorForProgress(1f)
        ringing && settings.mode != AlarmMode.CLASSIC -> Sunrise.colorForProgress(1f)
        settings.backgroundReddish -> Color(0xFF2E0A05)
        else -> Color.Black
    }
    val ledColor = if (sunriseActive || sunriseFinished || (ringing && settings.mode != AlarmMode.CLASSIC)) Color.White else LedRed.copy(alpha = settings.displayBrightness.coerceIn(0.2f, 1f))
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
                                onClick = { showMenu = false; sunriseDurationSec = 30; sunriseProgress = 0f; sunriseFinished = false; sunriseActive = true }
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

            if (sunriseActive || sunriseFinished) {
                Text(
                    text = if (sunriseFinished) "Nascer do sol  100%" else "Nascer do sol  ${(sunriseProgress * 100).toInt()}%",
                    color = Color.White, fontSize = 18.sp
                )
                Spacer(modifier = Modifier.height(16.dp))
                Button(onClick = {
                    sunriseActive = false
                    sunriseFinished = false
                    sunriseProgress = 0f
                    sunriseDurationSec = settings.sunriseMinutes * 60
                    applyScreenBrightness(settings.brightness)
                }) {
                    Text(if (sunriseFinished) "Encerrar nascer do sol" else "Parar nascer do sol")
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
        // Padrões pré-selecionados: abre com hora, modo e ativado atuais
        // já marcados — ele só confirma ou troca, nada abre sem seleção.
        var tmpHourStr by remember { mutableStateOf("%02d".format(settings.hour)) }
        var tmpMinuteStr by remember { mutableStateOf("%02d".format(settings.minute)) }
        var tmpMode by remember { mutableStateOf(settings.mode) }
        var tmpEnabled by remember { mutableStateOf(settings.enabled) }
        val minuteFocus = remember { FocusRequester() }
        val focusManager = LocalFocusManager.current
        // Validação instantânea: marca fora da faixa enquanto digita,
        // sem bloquear; a prévia mostra o horário já consertado (Postel).
        val hourInvalid = isAlarmHourOutOfRange(tmpHourStr)
        val minuteInvalid = isAlarmMinuteOutOfRange(tmpMinuteStr)
        val normalizedHour = normalizeAlarmHour(tmpHourStr, settings.hour)
        val normalizedMinute = normalizeAlarmMinute(tmpMinuteStr, settings.minute)
        val normalizedTime = "%02d:%02d".format(normalizedHour, normalizedMinute)
        AlertDialog(
            onDismissRequest = { showAlarmDialog = false },
            title = { Text("Despertador", fontSize = 20.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    Text("Hora do alarme", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text("Digite a hora, só números. Pode colar 7:30 que eu separo.", fontSize = 14.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = tmpHourStr,
                            onValueChange = { v ->
                                val split = splitLooseTimeInput(v, tmpHourStr)
                                if (split != null) {
                                    tmpHourStr = split.first
                                    tmpMinuteStr = split.second
                                    focusManager.clearFocus()
                                } else {
                                    val digits = v.filter { it.isDigit() }.take(2)
                                    val wasComplete = tmpHourStr.length >= 2
                                    tmpHourStr = digits
                                    if (digits.length == 2 && !wasComplete) minuteFocus.requestFocus()
                                }
                            },
                            label = { Text("Hora") },
                            isError = hourInvalid,
                            supportingText = {
                                Text(
                                    when {
                                        hourInvalid -> "Hora vai de 0 a 23"
                                        tmpHourStr.isEmpty() -> "Vazio mantém ${formatAlarmField(settings.hour)}"
                                        else -> "0 a 23"
                                    }
                                )
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                            keyboardActions = KeyboardActions(onNext = { minuteFocus.requestFocus() }),
                            singleLine = true,
                            modifier = Modifier.width(104.dp).onFocusChanged { state ->
                                if (!state.isFocused) {
                                    tmpHourStr = formatAlarmField(normalizeAlarmHour(tmpHourStr, settings.hour))
                                }
                            }
                        )
                        Text(":", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        OutlinedTextField(
                            value = tmpMinuteStr,
                            onValueChange = { v ->
                                val split = splitLooseTimeInput(v, tmpMinuteStr)
                                if (split != null) {
                                    tmpHourStr = split.first
                                    tmpMinuteStr = split.second
                                    focusManager.clearFocus()
                                } else {
                                    val digits = v.filter { it.isDigit() }.take(2)
                                    val wasComplete = tmpMinuteStr.length >= 2
                                    tmpMinuteStr = digits
                                    if (digits.length == 2 && !wasComplete) focusManager.clearFocus()
                                }
                            },
                            label = { Text("Min") },
                            isError = minuteInvalid,
                            supportingText = {
                                Text(
                                    when {
                                        minuteInvalid -> "Minuto vai de 0 a 59"
                                        tmpMinuteStr.isEmpty() -> "Vazio mantém ${formatAlarmField(settings.minute)}"
                                        else -> "0 a 59"
                                    }
                                )
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                            singleLine = true,
                            modifier = Modifier.width(104.dp)
                                .focusRequester(minuteFocus)
                                .onFocusChanged { state ->
                                    if (!state.isFocused) {
                                        tmpMinuteStr = formatAlarmField(normalizeAlarmMinute(tmpMinuteStr, settings.minute))
                                    }
                                }
                        )
                    }
                    Text(
                        text = if (hourInvalid || minuteInvalid) {
                            "Fora da faixa: ao salvar ajusto para $normalizedTime"
                        } else {
                            "Ao salvar: $normalizedTime"
                        },
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text("Modo do alarme", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            AlarmMode.CLASSIC to "Clássico (só som)",
                            AlarmMode.SUNRISE_ONLY to "Só nascer do sol (só luz)",
                            AlarmMode.BOTH to "Os dois (luz + som)"
                        ).forEach { (mode, label) ->
                            OptionButton(
                                label = label,
                                selected = tmpMode == mode,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { tmpMode = mode }
                            )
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
                            save(
                                settings.copy(
                                    hour = normalizedHour,
                                    minute = normalizedMinute,
                                    enabled = tmpEnabled,
                                    mode = tmpMode
                                )
                            )
                            showAlarmDialog = false
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Salvar alarme • $normalizedTime") }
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
                            OptionButton(
                                label = "Preto",
                                selected = !settings.backgroundReddish,
                                modifier = Modifier.weight(1f),
                                onClick = { save(settings.copy(backgroundReddish = false), rescheduleAlarm = false) }
                            )
                            OptionButton(
                                label = "Avermelhado",
                                selected = settings.backgroundReddish,
                                modifier = Modifier.weight(1f),
                                onClick = { save(settings.copy(backgroundReddish = true), rescheduleAlarm = false) }
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Brilho do mostrador: ${(settings.displayBrightness * 100).toInt()}%", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Slider(value = settings.displayBrightness, onValueChange = { save(settings.copy(displayBrightness = it), rescheduleAlarm = false) }, valueRange = 0.2f..1f)
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Brilho da tela: ${(settings.brightness * 100).toInt()}%", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Slider(value = settings.brightness, onValueChange = { save(settings.copy(brightness = it), rescheduleAlarm = false) }, valueRange = 0.1f..1f)
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Nascer do sol: ${settings.sunriseMinutes} min antes do alarme", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            listOf(20, 30, 40).forEach { d ->
                                OptionButton(
                                    label = "$d min",
                                    selected = settings.sunriseMinutes == d,
                                    modifier = Modifier.weight(1f),
                                    onClick = { save(settings.copy(sunriseMinutes = d)) }
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Formato 24h", fontSize = 16.sp)
                        Switch(checked = settings.is24h, onCheckedChange = { save(settings.copy(is24h = it), rescheduleAlarm = false) })
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Manter tela ligada", fontSize = 16.sp)
                        Switch(checked = settings.keepScreenOn, onCheckedChange = { save(settings.copy(keepScreenOn = it), rescheduleAlarm = false) })
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSettings = false }) { Text("Fechar") } }
        )
    }
}
