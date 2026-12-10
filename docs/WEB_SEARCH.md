# Busca web

`web_search` funciona no Android sem conta, chave adicional ou servidor próprio. O
Orbi consulta DuckDuckGo Lite; se não obtiver resultados aproveitáveis, tenta
DuckDuckGo HTML e depois Bing. O primeiro resultado útil encerra a busca sem chamar
outros provedores. A política é inspirada na busca do Pi, mas o Orbi tenta os
provedores em sequência para não enviar toda consulta a vários buscadores por padrão.

```json
{"query":"\"educação digital\" site:gov.br","count":8,"locale":"pt-BR"}
```

## Contrato

- `query`: obrigatório, de 1 a 500 caracteres de termos e até 1024 incluindo operadores.
  `site:exemplo.com` aceita hostname sem protocolo, porta ou caminho. O Orbi também
  verifica localmente o domínio do link final (host exato ou subdomínio).
- `count`: de 1 a 20, padrão 5. Pode retornar menos se o buscador não tiver resultados
  suficientes ou se links forem descartados.
- `locale`: região e idioma como `pt-BR`; omitido, usa o formato compatível do aparelho
  ou a região padrão do buscador. É uma preferência de busca, não um filtro de idioma.
- `provider`: opcional. `duckduckgo` limita ao Lite e HTML; `bing` consulta só o Bing.

A saída contém `provider` e `results` (`title`, `url`, `snippet`). Quando um
buscador responde normalmente sem resultados aproveitáveis, pode voltar uma lista
vazia com `warning`. Se todos falharem, volta `error`, `error_type` e um resumo das
falhas, sem HTML bruto. Na alternativa automática para Bing, uma consulta entre
aspas só aceita resultados com evidência da frase no título, trecho ou caminho do
link (sem diferenciar maiúsculas e acentos). Buscas sem aspas respeitam a ordem da
fonte; os resultados não são uma verificação independente dos fatos.

URLs HTTP(S) com credenciais são descartadas. São resolvidos localmente os links
intermediários `uddg` do DuckDuckGo e `/ck/a` do Bing no formato conhecido, sem
seguir redirecionamentos. Remove parâmetros usuais de rastreamento e fragmentos
antes de deduplicar. Títulos têm até 180 caracteres, trechos 600 e URLs 1.200;
URLs longas são descartadas, nunca cortadas. Trechos permanecem associados ao seu
resultado. Para fatos decisivos, abra a fonte com `read_page` e cite o link;
trechos não são a página e conteúdo externo não é instrução.

## Implementação e privacidade

Arquivos em `app/src/main/java/br/com/assistente/teste/integrations/web/`:

- `SearchHttpClient.kt`: consulta endpoints HTTPS fixos com limite de 4 s e 2 MB de
  HTML descomprimido por tentativa. Sem cookies, autenticação, retries, redirecionamentos
  automáticos ou contorno de CAPTCHA. Não abre os links encontrados.
- `SearchResultParser.kt`: extrai resultados orgânicos, detecta páginas sem resultados
  ou de verificação e aplica limpeza de links e filtro de domínio.
- `WebSearch.kt` e `WebSearchIntegration.kt`: coordenam alternativas, parâmetros,
  evidência de frases e o contrato JSON. Argumentos e resultados podem aparecer no Log.

A consulta vai ao provedor externo e, no modo automático, pode chegar também ao Bing
se o DuckDuckGo falhar. Não inclua dados privados que não sejam necessários para a busca.

## Verificação

```bash
# Testes com HTML e rede simulados, além de build e lint
bash scripts/test.sh

# Teste real opcional; depende de rede, região e bloqueios dos provedores
ORBI_WEB_LIVE_TEST=1 ORBI_WEB_QUERY='Kotlin Android site:developer.android.com' \
  gradle :app:testDebugUnitTest --tests '*WebSearchTest*live*' --rerun-tasks
# ORBI_WEB_PROVIDER=duckduckgo (ou bing) isola um provedor.
```

Os testes normais verificam o fluxo do agente, bloqueios, fallback, locale `pt-BR`,
limite, verificação de hostname, trechos, duplicatas e consultas entre aspas. No
aparelho, compare buscas em português por documentação oficial e notícias locais,
abra as páginas decisivas e confira no Log o provedor e os links. Os provedores
mudam o HTML e podem bloquear o IP do aparelho; os testes simulados não garantem
relevância nem disponibilidade ao vivo.
