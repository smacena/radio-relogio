package com.sandro.radiorelogio.alarm

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/**
 * Progressão do nascer do sol, baseada nos despertadores tipo
 * Philips Wake-up Light: vermelho suave -> laranja -> amarelo.
 * Duração típica: 20, 30 ou 40 minutos antes do alarme, padrão 30.
 */
object Sunrise {
    // (progresso, cor) — de vermelho bem escuro e fraco até branco quente.
    private val stops = listOf(
        0.00f to Color(0xFF1A0500),
        0.15f to Color(0xFF5A0D00),
        0.30f to Color(0xFFB81E00),
        0.50f to Color(0xFFFF4D00),
        0.68f to Color(0xFFFF7A00),
        0.82f to Color(0xFFFFA726),
        0.93f to Color(0xFFFFD54F),
        1.00f to Color(0xFFFFF3C4)
    )

    fun colorForProgress(progress: Float): Color {
        val p = progress.coerceIn(0f, 1f)
        if (p <= 0f) return stops.first().second
        if (p >= 1f) return stops.last().second
        for (i in 0 until stops.size - 1) {
            val (p0, c0) = stops[i]
            val (p1, c1) = stops[i + 1]
            if (p in p0..p1) {
                val t = (p - p0) / (p1 - p0)
                return lerp(c0, c1, t)
            }
        }
        return stops.last().second
    }

    /** Brilho da tela: começa quase apagado e sobe até o máximo. */
    fun brightnessForProgress(progress: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        return 0.05f + p * 0.95f
    }
}
