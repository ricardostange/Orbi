package br.com.assistente.teste.integrations

import br.com.assistente.teste.integrations.web.*
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.ByteString.Companion.encodeUtf8
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class WebSearchFallbackTest {
    private fun htmlResult(url: String, title: String, snippet: String) =
        "<div class='result'><a class='result__a' href='$url'>$title</a><a class='result__snippet'>$snippet</a></div>"
    private fun bingResult(url: String, title: String) =
        "<li class='b_algo'><h2><a href='$url'>$title</a></h2><div class='b_caption'><p>Resumo</p></div></li>"

    @Test fun `blocked Lite tries HTML with same query and privacy bound then stops`() {
        val hosts = mutableListOf<String>()
        val fixture = htmlResult("https://exemplo.br/guia", "Guia", "Trecho <b>próprio</b>")
        val source = SearchHttpClient(OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            hosts += request.url.host
            assertEquals("guia café", request.url.queryParameter("q"))
            assertEquals("br-pt", request.url.queryParameter("kl"))
            assertNull(request.header("Authorization"))
            assertNull(request.header("Cookie"))
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(if (hosts.size == 1) 429 else 200).message("test")
                .body(fixture.toResponseBody("text/html".toMediaType())).build()
        }.build())
        val result = JSONObject(WebSearchIntegration(WebSearch(source)).execute("web_search",
            JSONObject().put("query", "guia café").put("locale", "pt-BR").put("count", 1)))
        assertEquals(listOf("lite.duckduckgo.com", "html.duckduckgo.com"), hosts)
        assertEquals("DuckDuckGo HTML", result.getString("provider"))
        assertEquals("Trecho próprio", result.getJSONArray("results").getJSONObject(0).getString("snippet"))
    }

    @Test fun `site restricts actual hostname and removes duplicate destination tracking`() {
        val html = htmlResult("https://exemplo.br.outro.net/x", "Fora", "") +
            htmlResult("https://docs.exemplo.br/x?utm_source=a&amp;v=1#parte", "Certo", "") +
            htmlResult("https://docs.exemplo.br/x?v=1", "Duplicata", "") +
            htmlResult("https://exemplo.br/guia", "Guia", "")
        val report = WebSearch(SearchHtmlSource { engine, query, _ ->
            assertEquals("guia site:exemplo.br", query)
            when (engine) {
                SearchEngine.LITE -> "<div class='no-results'></div>"
                SearchEngine.HTML -> html
                SearchEngine.BING -> error("Não deve chamar Bing se HTML retornou resultados.")
            }
        }).search("guia site:exemplo.br")
        assertEquals(listOf("Certo", "Guia"), report.results.map { it.title })
        assertEquals("https://docs.exemplo.br/x?v=1", report.results.first().url)
    }

    @Test fun `Bing fallback unwraps direct links but does not replace a quoted search with unrelated results`() {
        val target = "https://exemplo.br/guia#secao".encodeUtf8().base64Url().trimEnd('=')
        val bing = "<ol>" + bingResult("https://outro.net/noticia", "Outro resultado") +
            bingResult("/ck/a?u=a1$target", "Guia de Café no Brasil") + "</ol>"
        val attempts = mutableListOf<SearchEngine>()
        val search = WebSearch(SearchHtmlSource { engine, _, _ ->
            attempts += engine
            when (engine) {
                SearchEngine.LITE -> throw WebSearchException("timeout", "Tempo esgotado.")
                SearchEngine.HTML -> "<div class='no-results'></div>"
                SearchEngine.BING -> bing
            }
        })
        val report = search.search("história “cafe no Brasil”")
        assertEquals(listOf(SearchEngine.LITE, SearchEngine.HTML, SearchEngine.BING), attempts)
        assertEquals("Bing", report.provider)
        assertEquals(listOf("https://exemplo.br/guia"), report.results.map { it.url })
        val noMatch = search.search("\"expressão inexistente\"")
        assertTrue(noMatch.results.isEmpty())
        assertTrue(noMatch.warning!!.contains("Bing: sem resultados aproveitáveis"))
    }

    @Test fun `explicit Bing sends only Bing request with its locale parameters and honors count`() {
        val fixture = (1..12).joinToString("", "<ol>", "</ol>") { bingResult("https://exemplo.br/$it", "Resultado $it") }
        var requests = 0
        val source = SearchHttpClient(OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requests++
            assertEquals("www.bing.com", request.url.host)
            assertEquals("pt-BR", request.url.queryParameter("setlang"))
            assertEquals("br", request.url.queryParameter("cc"))
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("test")
                .body(fixture.toResponseBody("text/html".toMediaType())).build()
        }.build())
        val report = WebSearch(source).search("notícias", count = 8, locale = "pt-BR", provider = "bing")
        assertEquals(1, requests)
        assertEquals((1..8).map { "Resultado $it" }, report.results.map { it.title })
    }
}
