package br.com.assistente.teste.integrations.web

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okio.ByteString.Companion.decodeBase64
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

internal class SearchResultParser {
    fun parse(html: String, engine: SearchEngine, domains: Set<String> = emptySet()): List<SearchResult> {
        val doc = Jsoup.parse(html, engine.endpoint)
        if (doc.selectFirst("#challenge-form, #img-form, .anomaly-modal, form[action*=anomaly.js], #b_captcha, #b_captcha_container") != null) {
            throw WebSearchException("blocked", "O buscador pediu uma verificação humana.")
        }
        doc.select("script, style, noscript").remove()
        val selector = when (engine) {
            SearchEngine.LITE -> "a.result-link[href]"
            SearchEngine.HTML -> "a.result__a[href]"
            SearchEngine.BING -> "li.b_algo"
        }
        val nodes = doc.select(selector)
        if (nodes.isEmpty()) {
            if (doc.selectFirst(".no-results, .no-results__message, .b_no") != null ||
                (engine == SearchEngine.LITE && doc.select("td").any { it.text().startsWith("No results found for") })) return emptyList()
            throw WebSearchException("unexpected_html", "O formato da página de busca não foi reconhecido.")
        }
        val results = mutableListOf<SearchResult>()
        val seen = mutableSetOf<String>()
        var foundValidLink = false
        val base = engine.endpoint.toHttpUrl()
        for (node in nodes) {
            val link = if (engine == SearchEngine.BING) node.selectFirst("h2 a[href]") ?: continue else node
            val url = destination(link.attr("href"), base, engine) ?: continue
            val title = link.text().trim().take(180)
            if (title.isEmpty()) continue
            foundValidLink = true
            val host = url.host.removeSuffix(".")
            if (domains.isNotEmpty() && domains.none { host == it || host.endsWith(".$it") }) continue
            if (!seen.add(url.toString())) continue
            val snippet = when (engine) {
                SearchEngine.LITE -> liteSnippet(link)
                SearchEngine.HTML -> link.closest(".result")?.selectFirst(".result__snippet")?.text().orEmpty()
                SearchEngine.BING -> (node.selectFirst(".b_caption p, .b_snippet") ?: node.selectFirst("p"))?.text().orEmpty()
            }
            results += SearchResult(title, url.toString(), snippet.trim().take(600))
            if (results.size >= 40) break
        }
        if (!foundValidLink) throw WebSearchException("unexpected_html", "A busca não retornou links válidos.")
        return results
    }

    private fun liteSnippet(link: Element): String {
        var row = link.closest("tr")?.nextElementSibling()
        while (row != null && row.selectFirst("a.result-link") == null) {
            row.selectFirst(".result-snippet")?.let { return it.text() }
            row = row.nextElementSibling()
        }
        return ""
    }

    private fun destination(raw: String, base: HttpUrl, engine: SearchEngine): HttpUrl? {
        val href = raw.trim()
        if (href.isEmpty()) return null
        val host = if (engine == SearchEngine.BING) "bing.com" else "duckduckgo.com"
        var url = base.resolve(href) ?: return null
        if (url.username.isNotEmpty() || url.password.isNotEmpty()) return null
        if (url.belongsTo(host)) {
            val target = when {
                engine != SearchEngine.BING && url.encodedPath == "/l/" -> url.queryParameter("uddg")
                engine == SearchEngine.BING && url.encodedPath == "/ck/a" -> url.queryParameter("u")
                    ?.takeIf { it.startsWith("a1") }?.drop(2)?.decodeBase64()?.utf8()
                else -> null
            }
            url = target?.toHttpUrlOrNull() ?: return null
        }
        if (url.username.isNotEmpty() || url.password.isNotEmpty() || url.belongsTo(host)) return null
        val cleaned = url.newBuilder().fragment(null).apply {
            url.queryParameterNames.filter { it.startsWith("utm_", ignoreCase = true) || it in TRACKING }
                .forEach { removeAllQueryParameters(it) }
        }.build()
        return cleaned.takeIf { it.toString().length <= 1_200 }
    }

    private fun HttpUrl.belongsTo(domain: String): Boolean = host.removeSuffix(".").let { it == domain || it.endsWith(".$domain") }

    private companion object { val TRACKING = setOf("fbclid", "gclid", "msclkid") }
}
