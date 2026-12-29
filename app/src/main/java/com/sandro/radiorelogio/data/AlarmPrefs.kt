package com.sandro.radiorelogio.data

import android.content.Context

enum class AlarmMode {
    CLASSIC, SUNRISE_ONLY, BOTH
}

data class AlarmSettings(
    val hour: Int = 7,
    val minute: Int = 0,
    val enabled: Boolean = false,
    val mode: AlarmMode = AlarmMode.BOTH,
    val sunriseMinutes: Int = 30,
    val is24h: Boolean = true,
    val keepScreenOn: Boolean = true,
    val brightness: Float = 0.6f,
    val backgroundReddish: Boolean = false,
    val displayBrightness: Float = 1.0f
)

class AlarmPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("radio_relogio", Context.MODE_PRIVATE)

    fun load(): AlarmSettings {
        val modeName = prefs.getString("mode", AlarmMode.BOTH.name) ?: AlarmMode.BOTH.name
        val mode = try { AlarmMode.valueOf(modeName) } catch (e: Exception) { AlarmMode.BOTH }
        // Postel também na leitura: valor salvo fora da faixa (dado antigo
        // ou corrompido) é ajustado para a faixa válida em vez de quebrar
        // o agendamento ou o mostrador. Um campo ruim não derruba os outros.
        return AlarmSettings(
            hour = prefs.getInt("hour", 7).coerceIn(0, 23),
            minute = prefs.getInt("minute", 0).coerceIn(0, 59),
            enabled = prefs.getBoolean("enabled", false),
            mode = mode,
            // Encaixa numa das opções da tela (20/30/40) para o grupo
            // nunca abrir sem nada pré-selecionado.
            sunriseMinutes = listOf(20, 30, 40).minBy {
                kotlin.math.abs(it - prefs.getInt("sunriseMinutes", 30))
            },
            is24h = prefs.getBoolean("is24h", true),
            keepScreenOn = prefs.getBoolean("keepScreenOn", true),
            brightness = prefs.getFloat("brightness", 0.6f).coerceIn(0.1f, 1f),
            backgroundReddish = prefs.getBoolean("backgroundReddish", false),
            displayBrightness = prefs.getFloat("displayBrightness", 1.0f).coerceIn(0.2f, 1f)
        )
    }

    fun save(s: AlarmSettings) {
        prefs.edit()
            .putInt("hour", s.hour)
            .putInt("minute", s.minute)
            .putBoolean("enabled", s.enabled)
            .putString("mode", s.mode.name)
            .putInt("sunriseMinutes", s.sunriseMinutes)
            .putBoolean("is24h", s.is24h)
            .putBoolean("keepScreenOn", s.keepScreenOn)
            .putFloat("brightness", s.brightness)
            .putBoolean("backgroundReddish", s.backgroundReddish)
            .putFloat("displayBrightness", s.displayBrightness)
            .apply()
    }
}
