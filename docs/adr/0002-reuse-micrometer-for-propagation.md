---
status: accepted
---

# Propagação do trace pelo Micrometer e do Correlation ID pelo RestClient

O Micrometer cuida do trace distribuído e da propagação de tracing, incluindo `traceparent` e o baggage independente da correlação. Para a feature 2, o starter instala um único interceptor no `RestClient.Builder` auto-configurado pelo Boot. Com ou sem tracer, o interceptor consulta o `ExecutionContext` a cada chamada. Se a aplicação já forneceu o header configurado, prevalece o valor dela (F2.7). Caso o header esteja ausente, o interceptor grava o ID do escopo ativo, se houver. A política de destinos segue o ADR-0008.

O starter reserva o header de correlação para esse caminho. Com o starter e a propagação habilitados, uma colisão entre o nome efetivo do header e qualquer item de `management.tracing.baggage.remote-fields` ou `management.tracing.baggage.correlation.fields` impede a inicialização. A comparação ignora maiúsculas e minúsculas. A falha identifica as duas propriedades. O starter preserva os demais campos da aplicação. A propagação entre threads continua prevista via `ThreadLocalAccessor`; identificadores de negócio serão tratados na feature 3.

**Motivo da revisão.** No [spike com baggage](../../.scratch/feature-2-propagacao-http/issues/01-spike-baggage-otel.md), restaurar o baggage reexpôs o ID descartado quando o span sobreviveu ao escopo. Em outra chamada, o propagador sobrescreveu o header explícito. O interceptor decide no ponto em que o contexto ativo e os headers da chamada estão disponíveis. O ADR-0009 detalha o contrato a verificar no destinatário.

> **Nota (2026-12-12, com a SPEC-004, aceita em 2026-12-12):** o mesmo interceptor passa a gravar também os campos de contexto com header de saída. A política de destinos do ADR-0008 vale para o Correlation ID; a dos campos segue o ADR-0012.
