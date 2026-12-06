package br.com.assistente.teste.llm

import br.com.assistente.teste.integrations.IntegrationRegistry
import br.com.assistente.teste.integrations.ToolArgumentException
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException

/** Live activity, separate from diagnostics and the provider transcript. */
sealed interface AgentActivity {
    data class Model(val step: Int) : AgentActivity
    data class Tool(val name: String, val callId: String) : AgentActivity
}

/** One conversation, one active reply. Transport and UI do not drive individual turns. */
class ChatClient(
    private val gateway: LlmGateway,
    private val integrations: IntegrationRegistry,
    private val prompts: AgentPrompts
) {
    private val recentTurns = ArrayDeque<String>()

    fun clearHistory() { recentTurns.clear() }

    fun reply(key: String, text: String, onProgress: (String) -> Unit = {},
        onTrace: (String, String) -> Unit = { _, _ -> }, onUsage: (Long?) -> Unit = {},
        onText: (String) -> Unit = {}, onActivity: (AgentActivity) -> Unit = {},
        checkActive: () -> Unit = {}): String {
        val tools = integrations.tools()
        val toolNames = (0 until tools.length()).map { tools.getJSONObject(it).getJSONObject("function").getString("name") }
        val messages = JSONArray().put(message("system", prompts.system + " " + prompts.availability(toolNames)))
        for (turn in recentTurns) {
            val previous = JSONArray(turn)
            for (i in 0 until previous.length()) messages.put(previous.getJSONObject(i))
        }
        val turnStart = messages.length()
        messages.put(message("user", text))
        fun remember() {
            val turn = JSONArray()
            for (i in turnStart until messages.length()) {
                val item = messages.getJSONObject(i)
                if (item.optString("role") != "system") turn.put(item)
            }
            recentTurns.addLast(turn.toString())
        }

        onProgress("Contexto: ${recentTurns.size} turnos anteriores; ${recentTurns.sumOf { it.length }} caracteres; 0 omitidos.")
        onProgress("Ferramentas disponíveis: ${toolNames.joinToString().ifBlank { "nenhuma selecionada ou conectada" }}")
        var repairedTextCall = false
        val seenCallIds = mutableSetOf<String>()
        var hasToolBatch = false
        try {
            repeat(12) { step ->
                checkActive()
                onActivity(AgentActivity.Model(step + 1))
                onProgress("LLM: solicitação ${step + 1}; mensagens=${messages.toString().length} caracteres; schemas=${tools.toString().length} caracteres")
                onTrace("Envio à IA · etapa ${step + 1}", JSONObject().put("messages", messages).put("tools", tools).toString())
                onText("")
                val started = System.nanoTime()
                var usageReported = false
                val response = try {
                    checkActive()
                    gateway.stream(key, messages, tools, onProgress, { tokens ->
                        usageReported = true
                        onUsage(tokens)
                    }, onText)
                } finally {
                    if (!usageReported) onUsage(null)
                }
                checkActive()
                onTrace("Resposta da IA · etapa ${step + 1} · ${(System.nanoTime() - started) / 1_000_000} ms", response.toString())
                val toolCalls = response.optJSONArray("tool_calls")
                if (toolCalls == null || toolCalls.length() == 0) {
                    val content = response.optString("content").trim()
                    check(content.isNotEmpty() && content != "null") { "O provedor retornou uma resposta vazia." }
                    if (looksLikeTextCall(content)) {
                        onProgress("Chamada recebida como texto: não executada.")
                        check(tools.length() > 0) { "Nenhuma ferramenta disponível: não conectado ou não selecionado. A chamada escrita como texto não foi executada." }
                        check(!repairedTextCall) { "A IA repetiu uma chamada como texto em vez de usar tool_calls. Essa chamada não foi executada. Copie o diagnóstico para investigar." }
                        repairedTextCall = true
                        messages.put(response).put(message("system", prompts.repair))
                        return@repeat
                    }
                    checkActive()
                    messages.put(response)
                    remember()
                    return content
                }

                onText("")
                check(seenCallIds.size + toolCalls.length() <= 40) {
                    "Limite de ações por pedido atingido. Algumas ações podem ter sido executadas; consulte o estado atual antes de repetir."
                }
                val batch = (0 until toolCalls.length()).map { index -> ToolCall.parse(toolCalls.getJSONObject(index)) }
                val ids = batch.map { it.id }
                check(ids.distinct().size == ids.size && ids.none { it in seenCallIds }) {
                    "O modelo repetiu um identificador de chamada. O lote não foi executado; consulte o estado antes de repetir."
                }
                checkActive()
                seenCallIds.addAll(ids)
                messages.put(response)
                hasToolBatch = true
                executeBatch(batch, toolNames.toSet(), messages, onActivity, onProgress, onTrace, checkActive)
            }
            error("Limite de etapas atingido. Consulte o estado atual antes de repetir o pedido; algumas ações podem ter sido executadas.")
        } catch (e: Exception) {
            if (hasToolBatch) {
                messages.put(message("assistant", "Processamento interrompido após chamadas de ferramentas. Não repita ações automaticamente. Consulte o estado se necessário."))
                remember()
            }
            throw e
        }
    }

    private data class ToolCall(val id: String, val name: String, val raw: JSONObject, val function: JSONObject) {
        companion object {
            fun parse(call: JSONObject): ToolCall {
                val id = call.opt("id") as? String
                val function = call.optJSONObject("function")
                val name = function?.opt("name") as? String
                check(!id.isNullOrBlank() && call.optString("type") == "function" && function != null && !name.isNullOrBlank()) {
                    "Chamada de ferramenta inválida. Nenhuma ação deste lote foi executada."
                }
                return ToolCall(id, name, call, function)
            }
        }

        fun result(content: String): JSONObject = message("tool", content).put("tool_call_id", id)
    }

    private fun executeBatch(batch: List<ToolCall>, offered: Set<String>, messages: JSONArray,
        onActivity: (AgentActivity) -> Unit, onProgress: (String) -> Unit,
        onTrace: (String, String) -> Unit, checkActive: () -> Unit) {
        var completed = 0
        var dispatched = false
        try {
            for (call in batch) {
                checkActive()
                val started = System.nanoTime()
                onTrace("Chamada de ferramenta · ${call.name}", call.raw.toString())
                val result = dispatch(call, offered, beforeExecute = {
                    onActivity(AgentActivity.Tool(call.name, call.id))
                    onProgress("Executando ferramenta: ${call.name}")
                    checkActive()
                    dispatched = true
                }) { args -> integrations.execute(call.name, args) }
                // Save the result before notifying observers, even if stop was pressed during the tool.
                messages.put(call.result(result))
                completed++
                dispatched = false
                onTrace("Retorno de ferramenta · ${call.name} · ${(System.nanoTime() - started) / 1_000_000} ms", result)
                checkActive()
                val error = runCatching { JSONObject(result).optString("error") }.getOrDefault("")
                onProgress(if (error.isBlank()) "Ferramenta ${call.name}: resultado recebido." else "Ferramenta ${call.name}: $error")
            }
        } finally {
            // Every announced ID needs a result, even if only part of the batch ran.
            for (index in completed until batch.size) {
                val outcome = if (index == completed && dispatched) "unknown" else "not_executed"
                messages.put(batch[index].result(toolError("Execução interrompida.", "interrupted", outcome)))
            }
        }
    }

    private fun dispatch(call: ToolCall, offered: Set<String>, beforeExecute: () -> Unit,
        execute: (JSONObject) -> String): String {
        if (call.name !in offered) return toolError("Ferramenta não disponibilizada nesta conversa.", "not_allowed", "not_executed")
        val args = try {
            val raw = call.function.opt("arguments") as? String ?: throw JSONException("arguments")
            JSONObject(raw)
        } catch (_: JSONException) {
            return toolError("Argumentos JSON inválidos.", "invalid_json", "not_executed")
        }
        beforeExecute()
        return try {
            execute(args)
        } catch (e: CancellationException) { throw e }
        catch (e: IOException) {
            toolError("Falha de conexão. O comando pode ter sido recebido; consulte o estado antes de repetir.", "transport", "unknown")
        } catch (e: ToolArgumentException) {
            toolError(e.message ?: "Argumentos inválidos.", "invalid_arguments", "not_executed")
        } catch (e: JSONException) {
            toolError("Resposta JSON inválida. Consulte o estado antes de repetir uma ação.", "invalid_json", "unknown")
        } catch (e: Exception) {
            val detail = if (e is IllegalStateException || e is IllegalArgumentException) e.message ?: "Ação inválida."
                else "Não foi possível executar a ação."
            toolError(detail, e.javaClass.simpleName, "unknown")
        }
    }

    private fun looksLikeTextCall(content: String): Boolean {
        val raw = content.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        if (raw.startsWith("<｜DSML｜") || raw.startsWith("<tool_call") || raw.startsWith("<function=")) return true
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return false
        return json.has("tool_calls") || json.has("function_call") ||
            (json.has("name") && json.has("arguments")) ||
            (json.optString("name") == "spotify" && json.has("parameters"))
    }
}

private fun message(role: String, content: String): JSONObject = JSONObject().put("role", role).put("content", content)
private fun toolError(detail: String, type: String, outcome: String): String =
    JSONObject().put("error", detail).put("error_type", type).put("outcome", outcome).toString()
