# Timer local

Na conversa do Orbi, toque em **Falar** ou escreva um comando explícito:

- `timer um minuto`
- `timer 50 segundos`
- `timer 80 segundos`
- `temporizador de 1 minuto e 30 segundos`
- `inicie um timer de duas horas`

Durações de 1 segundo a 24 horas são aceitas, com horas, minutos e segundos nessa
ordem quando combinados. Se a duração de um comando explícito for inválida, o Orbi
mostra um exemplo sem chamar o modelo. Perguntas e menções comuns continuam no chat.

O Android recebe `AlarmClock.ACTION_SET_TIMER` com a duração em segundos e o rótulo
`Orbi`. A permissão do intent é `com.android.alarm.permission.SET_ALARM`; o Orbi
não agenda um alarme exato próprio, não roda em segundo plano para contar o tempo e
não pede permissões de notificação para o timer. Veja [intents comuns do Android](https://developer.android.com/guide/components/intents-common?hl=en#CreateTimer).

O app pede que o Relógio inicie sem tela intermediária, mas o comportamento e o som
são do relógio instalado. O Orbi sinaliza que encaminhou o pedido, não que verificou
a contagem ou o som. Se não houver um relógio compatível, mostra um erro. Para
cancelar o timer já encaminhado, use o Relógio; **Interromper** só afeta o pedido
ativo no Orbi, não um timer já enviado.

Não precisa de chave da IA, nem de internet se digitado e houver relógio compatível.
O reconhecimento de voz continua usando o serviço de fala do aparelho, que pode
exigir rede. O timer fica apenas no chat visível, sem alimentar o contexto do modelo
nem o Log do agente. Se outro pedido estiver rodando, um comando digitado aguarda
na fila normal; não interrompe o pedido atual. O Orbi precisa estar aberto no momento
de encaminhar a ação.

## Verificação

- `TimerCommandTest` cobre exemplos, durações combinadas, limites e textos que não são comandos.
- No aparelho, testar os três exemplos de 50, 60 e 80 segundos, por voz e texto. Conferir
  que o Relógio iniciou a contagem e emitiu aviso com tela apagada, inclusive no Xiaomi.
- Repetir em modo avião sem chave de IA (via teclado); verificar erro com relógio não
  disponível e comando inválido. Enfileirar um timer durante uma consulta e confirmar
  que só é encaminhado depois que a consulta termina normalmente.
