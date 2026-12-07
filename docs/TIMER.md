# Timer do agente

Fale ou escreva como quiser. Por exemplo:

1. **Você:** Cria um timer para mim.
2. **Orbi:** Por quanto tempo?
3. **Você:** Cinquenta segundos, por favor.
4. O modelo chama `start_timer` com `seconds: 50` e o Orbi encaminha o pedido ao Relógio.

Se já disser **“coloca um timer de um minuto e meio”**, o modelo pode converter a duração e chamar a ferramenta no mesmo pedido. Não há atalhos que interceptem frases, gramática local nem duração padrão. Todos os pedidos passam pelo provedor configurado (DeepSeek por padrão) e requerem conexão e chave de API.

Em **Configurações → Ferramentas**, `start_timer` aparece no catálogo e segue a regra de seleção no início de cada conversa. O agente só recebe a ferramenta quando ela está habilitada e a tela do Orbi pode encaminhar a ação. Se o pedido digitado entrar na fila, só será interpretado quando chegar a vez dele. O Log registra a solicitação ao modelo e a chamada estruturada.

## O que o Relógio faz

O Android recebe `AlarmClock.ACTION_SET_TIMER` com a duração inteira de 1 a 86.400 segundos e o rótulo `Orbi`. A permissão do intent é `com.android.alarm.permission.SET_ALARM`; o Orbi não conta em segundo plano nem agenda um alarme exato próprio. Veja [intents comuns do Android](https://developer.android.com/guide/components/intents-common?hl=en#CreateTimer).

O Orbi pede que o Relógio inicie sem tela intermediária, mas o comportamento e o som são do relógio instalado. O retorno `sent_to_clock` significa encaminhamento, não verificação da contagem ou do som. Sem um Relógio compatível, a ferramenta retorna erro. Para cancelar um timer já encaminhado, use o próprio Relógio: **Interromper** só afeta o pedido ativo no Orbi.

## Verificação

- `TimerIntegrationTest` cobre catálogo, seleção, argumentos, o resultado de encaminhamento e uma conversa simulada em duas mensagens. O teste não avalia como um provedor real interpreta cada frase.
- No Xiaomi, testar pelo teclado e pela voz, com a chave configurada. Pedir “cria um timer para mim”, responder “50 segundos” e conferir `start_timer` no Log. Verificar se o Relógio toca com tela apagada e se há erro claro sem aplicativo compatível.
