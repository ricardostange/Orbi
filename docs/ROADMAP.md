# Próximas etapas

## Solicitado, pendente
- Simplificar a tela principal e mover ajuda/configuração para um menu.
- Validar no Xiaomi, com tela apagada, o aviso do [timer encaminhado pelo agente](TIMER.md).

## Em avaliação
- Build Gradle e GitHub Actions com assinatura persistente por secrets.
- Nome Orbi na interface, mantendo o application ID.
- Provedor, modelo e chave de API configuráveis; integração de LLM com ferramentas.
- Voz local em português e inglês (avaliar Kokoro/sherpa-onnx).
- Agenda e outras ferramentas pessoais.

Timer por voz e texto: o agente interpreta o pedido e delega ao Relógio do Android. Os testes JVM cobrem o contrato da ferramenta; a validação do aviso no aparelho está pendente.
