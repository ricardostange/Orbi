package br.com.assistente.teste.timer

import br.com.assistente.teste.integrations.IntegrationRegistry
import br.com.assistente.teste.integrations.ToolArgumentException
import br.com.assistente.teste.llm.AgentPrompts
import br.com.assistente.teste.llm.ChatClient
import br.com.assistente.teste.llm.LlmGateway
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class TimerIntegrationTest {
    private val launches = mutableListOf<Int>()
    private var available = true
    private var selection: Set<String>? = null
    private val registry = IntegrationRegistry(listOf(TimerIntegration({ available }) { launches.add(it) })) { selection }

    private fun args(number: Any) = JSONObject().put("seconds", number)

    @Test fun `registry lists timer, validates duration and reports only handoff`() {
        assertEquals("start_timer", registry.tools().getJSONObject(0).getJSONObject("function").getString("name"))
        for (invalid in listOf(args(0), args(86401), args(1.5), args("50"), JSONObject(), args(50).put("minutes", 1))) {
            assertThrows(ToolArgumentException::class.java) { registry.execute("start_timer", invalid) }
        }
        assertTrue(launches.isEmpty())
        val result = JSONObject(registry.execute("start_timer", args(50)))
        assertEquals(listOf(50), launches)
        assertEquals("sent_to_clock", result.getString("status"))
        assertEquals(50, result.getInt("seconds"))
    }

    @Test fun `timer remains in settings but is not offered or dispatched when disabled or unavailable`() {
        selection = emptySet()
        assertEquals(1, registry.catalog().size)
        assertEquals(0, registry.tools().length())
        assertThrows(IllegalArgumentException::class.java) { registry.execute("start_timer", args(50)) }
        available = false
        selection = null
        assertEquals(0, registry.tools().length())
        assertThrows(IllegalStateException::class.java) { registry.execute("start_timer", args(50)) }
        assertTrue(launches.isEmpty())
    }

    @Test fun `provider receives both natural language turns and structured timer runs once`() {
        var requests = 0
        val gateway = LlmGateway { _, messages, tools, _ ->
            assertEquals("start_timer", tools.getJSONObject(0).getJSONObject("function").getString("name"))
            when (++requests) {
                1 -> {
                    assertEquals("cria um timer para mim", messages.getJSONObject(1).getString("content"))
                    assistant("Por quanto tempo?")
                }
                2 -> {
                    assertEquals("Por quanto tempo?", messages.getJSONObject(2).getString("content"))
                    assertEquals("cinquenta segundos, por favor", messages.getJSONObject(3).getString("content"))
                    JSONObject().put("role", "assistant").put("tool_calls", JSONArray().put(
                        JSONObject().put("id", "timer1").put("type", "function").put("function",
                            JSONObject().put("name", "start_timer").put("arguments", args(50).toString()))))
                }
                3 -> {
                    val toolReply = messages.getJSONObject(5)
                    assertEquals("timer1", toolReply.getString("tool_call_id"))
                    assertEquals("sent_to_clock", JSONObject(toolReply.getString("content")).getString("status"))
                    assistant("Enviei um timer de 50 segundos ao Relógio.")
                }
                else -> error("Consulta inesperada")
            }
        }
        val client = ChatClient(gateway, registry, AgentPrompts { File("src/main/assets/agent/prompts/$it").readText() })
        assertEquals("Por quanto tempo?", client.reply("fake-key", "cria um timer para mim"))
        assertTrue(launches.isEmpty())
        assertEquals("Enviei um timer de 50 segundos ao Relógio.", client.reply("fake-key", "cinquenta segundos, por favor"))
        assertEquals(listOf(50), launches)
        assertEquals(3, requests)
    }

    private fun assistant(content: String) = JSONObject().put("role", "assistant").put("content", content)
}
