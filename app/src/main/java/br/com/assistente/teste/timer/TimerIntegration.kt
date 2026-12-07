package br.com.assistente.teste.timer

import br.com.assistente.teste.integrations.Integration
import org.json.JSONObject

internal class TimerIntegration(private val available: () -> Boolean, private val launch: (Int) -> Unit) : Integration {
    override val id = "android_clock"
    override val connected get() = available()
    override val tools get() = listOf(JSONObject("""{
        "type":"function","function":{"name":"$TOOL",
        "description":"Envia um timer ao Relógio do Android. Só use a pedido do usuário, com duração definida; se faltar, pergunte sem assumir. Informe que foi enviado ao Relógio, sem afirmar que o som ou a contagem foram verificados.",
        "parameters":{"type":"object","properties":{"seconds":{"type":"integer","minimum":1,"maximum":86400}},
        "required":["seconds"],"additionalProperties":false}}
    }"""))

    override fun execute(tool: String, arguments: JSONObject): String {
        require(tool == TOOL) { "Ferramenta de timer desconhecida." }
        val seconds = (arguments.opt("seconds") as? Number)?.toDouble()
        require(seconds != null && seconds in 1.0..86_400.0 && seconds % 1 == 0.0) { "Informe de 1 a 86400 segundos inteiros." }
        launch(seconds.toInt())
        return JSONObject().put("status", "sent_to_clock").put("seconds", seconds.toInt()).toString()
    }

    companion object { const val TOOL = "start_timer" }
}
