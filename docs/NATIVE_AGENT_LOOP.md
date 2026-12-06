# Loop nativo do Orbi inspirado no Pi

## Decisão

O Orbi roda um único loop em Kotlin, dentro do APK. A proposta anterior de usar o SDK do Pi em um processo no Termux seria útil se o objetivo fosse controlar **a sessão do Pi real**, mas não é necessária para reproduzir seu fluxo no aplicativo. Não há ponte, serviço local nem dependência de Node. A tela não faz requisições individuais ao provedor e não despacha ferramentas.

Referências consultadas: `pi-agent-core/dist/agent-loop.js` (`runLoop`, fila de follow-up, execução de ferramentas) e [How Pi Works](https://github.com/earendil-works/pi/blob/main/packages/coding-agent/docs/how-pi-works.md). O Orbi adota o fluxo do Pi, não seu protocolo nem suas ferramentas de terminal.

## Fluxo desta etapa

```text
Voz ou texto → ChatModel → ChatClient → LlmGateway → provedor
                              ↑ ↓                      │
                              │ └── IntegrationRegistry ← chamadas estruturadas
                              └──── resultados para a próxima etapa
ChatModel ← texto em streaming e atividade do loop → tela
```

- `llm/ChatClient.kt` é dono do contexto enviado ao modelo. Um pedido pode passar por várias etapas de modelo e lotes sequenciais de ferramentas antes de retornar. O diagnóstico e o texto mantêm seus canais existentes; `AgentActivity` indica a etapa ou ferramenta atual sem interpretar strings de log. Retorno ou exceção encerra o pedido, não o fim de uma chamada HTTP intermediária.
- `ChatModel.kt` coordena um pedido ativo por vez. Pelo teclado, o usuário pode deixar **uma** próxima mensagem, ainda editável. Após conclusão normal, ela começa como um pedido separado, com contexto atualizado e registro próprio no Log. Nunca entra no meio de um lote. Após erro ou interrupção, fica não enviada e pode voltar ao editor. A fila não sobrevive ao fechamento do processo.
- **Interromper** cancela a requisição ao modelo e bloqueia as próximas etapas e novas chamadas de ferramentas. Uma ferramenta já iniciada pode ter produzido efeito; o app espera seu retorno antes de liberar o próximo pedido e não tenta desfazê-la. O histórico do modelo retém cada resultado conhecido e completa os IDs restantes do lote como não executados ou de resultado desconhecido, sem replay. Reiniciar a conversa pelo atalho existente também limpa a próxima mensagem.
- As permissões e o catálogo Android não mudam. Mantêm-se a validação de lote e de argumentos, os limites de 12 etapas e 40 chamadas por pedido, execução sequencial e nenhuma tentativa HTTP automática. Nenhuma ferramenta de shell, código arbitrário ou instalação foi adicionada.

## Plano de evolução

1. **Loop nativo e ergonomia:** manter um único dono da execução, mostrar atividade, interromper sem disparar o restante do lote e oferecer uma fila de follow-up. Implementado nesta etapa; validar interface e integrações no aparelho antes de distribuir.
2. **Sessões retomáveis:** definir um formato local e versionado para histórico do provedor e da interface. Gravar pares completos de chamadas/resultados e marcar interrupções; restaurar sem executar ferramentas. Incluir exclusão, política de retenção e testes de recuperação após queda. O Log atual não é fonte para replay e continua separado.
3. **Contexto longo:** medir uso com sessões reais e definir compactação explícita, preservando pares chamada/resultado, confirmações e ações pendentes. Sem resumir silenciosamente nem alterar histórico original. Separar testes de restauração dos testes de janela de contexto.
4. **Controle avançado:** decidir se ramificações e mensagens de correção durante o pedido valem a complexidade no celular. Se adicionar correção, só introduzi-la em ponto seguro, sem iniciar ferramentas que ainda não começaram. Não confundir com a fila de follow-up já existente.

## Aceitação

- JVM: resposta com ferramenta gera etapas modelo → ferramenta → modelo; interrupção no lote não executa as chamadas restantes e mantém IDs válidos no contexto do pedido seguinte. Testes em `ChatClientTest` usam transporte simulado.
- Aparelho: conferir o fluxo de voz e texto, streaming, agenda/listas/Spotify conforme as permissões, rotação e status da ferramenta; enfileirar texto durante um pedido e verificar a ordem e os registros separados; editar a fila antes do envio; interromper durante streaming e durante uma integração e conferir que a fila não é enviada e o resultado externo não é presumido. Exercitar também o atalho de nova conversa e um pedido que falha com fila pendente.
- Build completo: `bash scripts/test.sh` em ambiente com Gradle 8.9, Java 17 e Android SDK 35. Os testes do motor sem Android não substituem compilação Compose nem teste em aparelho.
