---
status: proposed
---

# Propagar o Correlation ID do escopo ativo pelo RestClient

O interceptor definido no ADR-0002 atua no `RestClient` criado pelo builder auto-configurado, quando o starter e a propagação estão habilitados. A regra considera apenas os headers da chamada de saída e o contexto de execução atual:

| Header na chamada | Contexto ativo | Efeito do interceptor |
|---|---|---|
| Valor explícito da aplicação | Qualquer | Preservar o valor para esta chamada (F2.7), sem adicionar outro nem modificar o contexto ou o MDC. |
| Ausente | Com Correlation ID | Escrever um único valor, o ID resolvido no escopo atual. |
| Ausente | Sem Correlation ID | Seguir sem acrescentar o header, mesmo que ainda exista um span ativo. |

O interceptor lê o contexto a cada chamada, inclusive após fechar um escopo aninhado ou sair por exceção. A validação de confiança na entrada continua regida pelo ADR-0005. O starter não lê o ID do baggage, não o registra como campo remoto e não o grava no baggage. Com `context-aware.propagation.enabled=false`, o starter dispensa o interceptor e a verificação de colisão. As configurações de tracing da aplicação continuam sob seu controle.

**Colisão de configuração.** Com a propagação habilitada, falhar na inicialização se o nome efetivo de `context-aware.correlation.header` (padrão `X-Correlation-Id`) constar em `management.tracing.baggage.remote-fields` ou em `management.tracing.baggage.correlation.fields`, inclusive com grafia diferente apenas na caixa. O diagnóstico nomeia as duas propriedades em conflito. A verificação em `correlation.fields` impede que a configuração leve ao MDC um valor recebido pelo baggage sem passar pela política de confiança.

**Limitação aceita: chave homônima no baggage W3C recebido.** Se a chamada recebida trouxer `baggage: X-Correlation-Id=<valor>`, o propagador W3C do tracer extrai esse valor e o reenvia, dentro do header `baggage`, nas chamadas de saída instrumentadas, como faz com qualquer chave de baggage. O starter não remove nem reescreve essa chave. O header dedicado continua levando sempre o ID dos logs, e um serviço com o starter lê só o header dedicado, então o valor reenviado não entra no contexto de execução de nenhum serviço que use a biblioteca. O README documenta essa limitação.

**Considered Options:**

- **Reescrever ou restaurar o baggage no escopo** ([ticket 01](../../.scratch/feature-2-propagacao-http/issues/01-spike-baggage-otel.md)): rejeitada. No cenário 2, o destinatário recebeu o valor descartado no header e no baggage W3C depois que o escopo fechou. No cenário 4, recebeu `A` apesar do header explícito `B`.
- **Remover do baggage recebido a chave homônima ao header:** rejeitada. Faria o starter voltar a manipular o baggage, que foi o que falhou no ticket 01, para proteger um valor que nenhum serviço com o starter lê.

**Evidência.** O [ticket 02](../../.scratch/feature-2-propagacao-http/issues/02-spike-interceptor-restclient.md) verificou os cinco cenários com o interceptor (Boot 4.1.3, bridge OTel 1.7.3), com e sem tracing. Todos atenderam no header dedicado; o reenvio pelo baggage W3C descrito acima foi a única divergência.
