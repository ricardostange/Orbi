package br.com.assistente.teste.timer

import org.junit.Assert.assertEquals
import org.junit.Test

class TimerCommandTest {
    @Test fun `accepts durations seen in speech recognition and typed chat`() {
        val examples = mapOf(
            "timer um minuto" to 60,
            "timer 50 segundos" to 50,
            "timer 80 segundos" to 80,
            "Temporizador de oitenta segundos!" to 80,
            "Inicie um timer de 1 minuto e 30 segundos, por favor." to 90,
            "coloque um temporizador de uma hora, dois minutos e três segundos" to 3723,
            "timer vinte e um segundos" to 21,
            "timer duas horas" to 7200
        )
        for ((phrase, seconds) in examples) assertEquals(phrase, TimerCommand.Result.Start(seconds), TimerCommand.parse(phrase))
    }

    @Test fun `rejects missing and out of range durations without launching a timer`() {
        for (phrase in listOf("timer", "timer de", "timer 0 segundos", "timer -1 minuto", "timer 25 horas",
            "timer 100000000000 horas", "timer um mês", "timer 1,5 minuto", "timer 20 segundos e desligue o Spotify")) {
            assertEquals(phrase, TimerCommand.Result.InvalidDuration, TimerCommand.parse(phrase))
        }
        assertEquals(TimerCommand.Result.Start(1), TimerCommand.parse("timer 1 segundo"))
        assertEquals(TimerCommand.Result.Start(86_400), TimerCommand.parse("timer 24 horas"))
    }

    @Test fun `mentions and questions are not timer commands`() {
        for (phrase in listOf("qual é o melhor timer de 50 segundos", "Timer de 50 segundos é suficiente?",
            "timer de 1 minuto?", "como funciona um temporizador?", "\"timer 30 segundos\"", "timer123")) {
            assertEquals(phrase, TimerCommand.Result.NotTimer, TimerCommand.parse(phrase))
        }
    }
}
