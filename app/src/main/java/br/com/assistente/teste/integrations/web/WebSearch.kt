package br.com.assistente.teste.integrations.web

import okhttp3.HttpUrl.Companion.toHttpUrl
import java.text.Normalizer
import java.util.Locale

data class SearchResult(val title: String, val url: String, val snippet: String)

data class SearchReport(val provider: String, val results: List<SearchResult>, val warning: String? = null)

class WebSearchException(val code: String, message: String, val warning: String? = null) : Exception(message)

enum class SearchEngine(val label: String, val endpoint: String) {
    LITE("DuckDuckGo Lite", "https://lite.duckduckgo.com/lite/"),
    HTML("DuckDuckGo HTML", "https://html.duckduckgo.com/html/"),
    BING("Bing", "https://www.bing.com/search")
}

fun interface SearchHtmlSource {
    fun fetch(engine: SearchEngine, query: String, locale: String?): String
}

/** Chooses providers, enforces search intent, and keeps raw HTML out of the agent. */
class WebSearch(private val source: SearchHtmlSource = SearchHttpClient()) {
    private val parser = SearchResultParser()

    fun search(query: String, count: Int = 5, locale: String? = null, provider: String? = null): SearchReport {
        val normalized = query.trim().replace(WHITESPACE, " ")
        if (normalized.length > 1024) throw WebSearchException("invalid_query", "Use até 1024 caracteres incluindo operadores.")
        val domains = linkedSetOf<String>()
        val terms = QUERY_OPERATOR.replace(normalized) { operator ->
            val value = operator.groups[1]?.value ?: return@replace operator.value
            val domain = value.lowercase(Locale.ROOT).removeSuffix(".")
            if (domain.length > 253 || !DOMAIN.matches(domain)) {
                throw WebSearchException("invalid_query", "Use site:exemplo.com sem protocolo ou caminho.")
            }
            domains += domain
            " "
        }.trim()
        if (terms.isEmpty() || terms.length > 500) throw WebSearchException("invalid_query", "Informe de 1 a 500 caracteres de termos de busca.")
        if (count !in 1..20) throw WebSearchException("invalid_count", "Informe de 1 a 20 resultados.")
        if (locale != null && !LOCALE.matches(locale)) throw WebSearchException("invalid_locale", "Use uma região como pt-BR.")
        val engines = when (provider) {
            null -> SearchEngine.entries
            "duckduckgo" -> listOf(SearchEngine.LITE, SearchEngine.HTML)
            "bing" -> listOf(SearchEngine.BING)
            else -> throw WebSearchException("invalid_provider", "Use duckduckgo ou bing.")
        }
        val warnings = mutableListOf<String>()
        var firstError: WebSearchException? = null
        var lastEmpty: SearchEngine? = null
        for (engine in engines) {
            try {
                val html = source.fetch(engine, normalized, locale)
                val results = parser.parse(html, engine, domains)
                val useful = if (engine == SearchEngine.BING && provider == null) matchQuotes(results, terms) else results
                if (useful.isNotEmpty()) return SearchReport(engine.label, useful.take(count))
                lastEmpty = engine
                warnings += "${engine.label}: sem resultados aproveitáveis."
            } catch (e: WebSearchException) {
                if (firstError == null) firstError = e
                warnings += "${engine.label}: ${e.message}"
            }
        }
        val warning = warnings.joinToString(" ")
        if (lastEmpty != null) return SearchReport(lastEmpty.label, emptyList(), warning)
        val failure = checkNotNull(firstError)
        throw WebSearchException(failure.code, failure.message.orEmpty(), warning)
    }

    private fun matchQuotes(results: List<SearchResult>, terms: String): List<SearchResult> {
        val phrases = QUOTED.findAll(terms).map { words(it.groups[1]?.value ?: it.groupValues[2]) }
            .filter { it.length >= 3 }.distinct().toList()
        if (phrases.isEmpty()) return results
        return results.map { result ->
            val fields = listOf(result.title, result.snippet, result.url.toHttpUrl().pathSegments.joinToString(" "))
                .map { " ${words(it)} " }
            result to phrases.count { phrase -> fields.any { it.contains(" $phrase ") } }
        }.filter { it.second > 0 }.sortedByDescending { it.second }.map { it.first }
    }

    private fun words(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFD)
        .replace(MARKS, "").lowercase(Locale.ROOT).replace(NON_WORD, " ").trim()

    companion object {
        private val WHITESPACE = Regex("\\s+")
        private val QUERY_OPERATOR = Regex("\"[^\"]*\"|“[^”]*”|(?<!\\S)site:(\\S*)", RegexOption.IGNORE_CASE)
        private val DOMAIN = Regex("(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?")
        private val LOCALE = Regex("[a-z]{2}-[A-Z]{2}")
        private val QUOTED = Regex("\"([^\"]+)\"|“([^”]+)”")
        private val MARKS = Regex("\\p{M}+")
        private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")
    }
}
