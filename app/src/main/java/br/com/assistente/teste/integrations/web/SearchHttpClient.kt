package br.com.assistente.teste.integrations.web

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit

/** Dedicated, unauthenticated HTTP for the three fixed search endpoints. */
class SearchHttpClient(client: OkHttpClient = OkHttpClient()) : SearchHtmlSource {
    private val http = client.newBuilder()
        .connectTimeout(3, TimeUnit.SECONDS).readTimeout(4, TimeUnit.SECONDS)
        .callTimeout(4, TimeUnit.SECONDS).retryOnConnectionFailure(false)
        .followRedirects(false).followSslRedirects(false).build()

    override fun fetch(engine: SearchEngine, query: String, locale: String?): String {
        val url = engine.endpoint.toHttpUrl().newBuilder().addQueryParameter("q", query).apply {
            if (locale != null) {
                val language = locale.substringBefore('-')
                val region = locale.substringAfter('-').lowercase()
                if (engine == SearchEngine.BING) {
                    addQueryParameter("setlang", locale).addQueryParameter("cc", region)
                } else addQueryParameter("kl", "$region-$language")
            }
        }.build()
        val request = Request.Builder().url(url).header("Accept", "text/html")
            .header("User-Agent", "Orbi/1.0").build()
        try {
            http.newCall(request).execute().use { response ->
                if (response.code in listOf(202, 403, 429)) {
                    throw WebSearchException("blocked", "O buscador bloqueou a consulta.")
                }
                if (!response.isSuccessful) {
                    throw WebSearchException("http_error", "Busca indisponível (HTTP ${response.code}).")
                }
                val body = response.body ?: throw WebSearchException("invalid_response", "Busca sem conteúdo.")
                val type = body.contentType()
                if (type?.type != "text" || type.subtype != "html") {
                    throw WebSearchException("invalid_response", "O buscador não retornou HTML.")
                }
                val source = body.source()
                if (source.request(MAX_BYTES + 1)) {
                    throw WebSearchException("response_too_large", "Resposta do buscador excedeu o limite.")
                }
                return source.readString(type.charset(Charsets.UTF_8) ?: Charsets.UTF_8)
            }
        } catch (_: InterruptedIOException) {
            throw WebSearchException("timeout", "A busca excedeu o tempo de espera.")
        } catch (_: IOException) {
            throw WebSearchException("network", "Não foi possível conectar ao buscador.")
        }
    }

    private companion object {
        // Bing pages often exceed the old Lite-specific 512 KB ceiling.
        const val MAX_BYTES = 2_000_000L
    }
}
