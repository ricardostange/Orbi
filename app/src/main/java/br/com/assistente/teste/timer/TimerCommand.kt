package br.com.assistente.teste.timer

import java.text.Normalizer
import java.util.Locale

/** Only explicit commands can open the clock. Questions and embedded mentions stay in chat. */
internal object TimerCommand {
    sealed interface Result {
        data object NotTimer : Result
        data object InvalidDuration : Result
        data class Start(val seconds: Int) : Result
    }

    private const val MAX_SECONDS = 86_400
    private val prefix = Regex("^(?:(?:inicie|ative|coloque|defina|crie|ponha) (?:(?:um|o) )?)?(?:timer|temporizador)(?: |$)")
    private val opening = Regex("^(?:de|para) ")
    private val component = Regex("(\\d{1,5}|[a-z]+(?: e [a-z]+)?) (horas?|minutos?|segundos?)")
    private val separator = Regex("(?: | e |, |, e )")
    private val whitespace = Regex("\\s+")
    private val marks = Regex("\\p{M}+")
    private val small = listOf("zero", "um", "dois", "tres", "quatro", "cinco", "seis", "sete", "oito", "nove", "dez", "onze",
        "doze", "treze", "catorze", "quinze", "dezesseis", "dezessete", "dezoito", "dezenove")
    private val tens = listOf("vinte", "trinta", "quarenta", "cinquenta", "sessenta", "setenta", "oitenta", "noventa")

    fun parse(text: String): Result {
        val input = Normalizer.normalize(text, Normalizer.Form.NFD).replace(marks, "")
            .lowercase(Locale.ROOT).trim().replace(whitespace, " ")
        if ('?' in input) return Result.NotTimer
        val command = input.trimEnd('.', '!')
        val beginning = prefix.find(command) ?: return Result.NotTimer
        val duration = opening.replaceFirst(command.substring(beginning.range.last + 1).trim(), "")
            .removeSuffix(", por favor").removeSuffix(" por favor").trim()
        var end = 0
        var lastUnit = Int.MAX_VALUE
        var seconds = 0L
        for (part in component.findAll(duration)) {
            val gap = duration.substring(end, part.range.first)
            if (if (end == 0) gap.isNotEmpty() else !separator.matches(gap)) return Result.InvalidDuration
            val value = quantity(part.groupValues[1]) ?: return Result.InvalidDuration
            val unit = when (part.groupValues[2].first()) {
                'h' -> 3600
                'm' -> 60
                else -> 1
            }
            if (unit >= lastUnit) return Result.InvalidDuration
            seconds += value.toLong() * unit
            lastUnit = unit
            end = part.range.last + 1
        }
        return if (end == duration.length && seconds in 1..MAX_SECONDS.toLong()) Result.Start(seconds.toInt())
        else Result.InvalidDuration
    }

    fun format(seconds: Int): String = listOf(seconds / 3600 to "h", seconds / 60 % 60 to "min", seconds % 60 to "s")
        .filter { (value, _) -> value > 0 }.joinToString(" e ") { (value, unit) -> "$value $unit" }

    private fun quantity(value: String): Int? {
        value.toIntOrNull()?.let { return it }
        fun single(word: String): Int? = when (word) {
            "uma" -> 1
            "duas" -> 2
            "quatorze" -> 14
            else -> small.indexOf(word).takeIf { it >= 0 }
        }
        single(value)?.let { return it }
        val ten = tens.indexOf(value.substringBefore(" e ")).takeIf { it >= 0 } ?: return null
        val units = if (" e " in value) single(value.substringAfter(" e "))?.takeIf { it in 1..9 } ?: return null else 0
        return (ten + 2) * 10 + units
    }
}
