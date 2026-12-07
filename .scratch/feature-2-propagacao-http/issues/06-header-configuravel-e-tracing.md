# 06: Header configurável e coexistência com o tracing, com e sem tracer

**Spec:** SPEC-002 · **CAs:** CA-06, CA-07, CA-08, CA-09 · **RF/RNF:** RF-01, RF-02, RF-04, RF-05 · **ADR:** ADR-0002, ADR-0008, ADR-0009

**What to build:** O header de saída usa o nome efetivo de `context-aware.correlation.header`, o mesmo da entrada. O starter não lê, grava, registra nem remove nada do baggage: o `traceparent` e os campos de baggage independentes da aplicação chegam intactos. Sem tracing, a propagação do header de correlação é a mesma. Uma chave homônima no `baggage` W3C recebido é a limitação aceita do ADR-0009 e não é tratada como erro.

Na suíte de componente, a variante sem tracing do CA-08 exclui a auto-configuração do tracer (o spike 02 mostrou que `management.tracing.enabled=false` ainda produzia `traceparent`).

**Blocked by:** 03 (Tracer bullet), 04 (Header explícito) e 05 (Chamadas sem contexto). O CA-08 repete os cenários dos CAs 01, 02 e 04.

**Status:** ready-for-agent

- [ ] CA-06: com `header=X-Fluxo`, `trust-inbound=true` e a entrada `X-Fluxo: custom-1`, o destinatário recebe exatamente `X-Fluxo: custom-1` e nenhum `X-Correlation-Id`
- [ ] CA-07: com tracing ativo, `traceparent` conhecido na entrada e um campo de baggage independente em `remote-fields`, o destinatário recebe o mesmo trace, o campo independente intacto e exatamente um header de correlação
- [ ] CA-08: sem tracer, os cenários dos CAs 01, 02 e 04 produzem o mesmo header de correlação e nenhum `traceparent`
- [ ] CA-09: com `trust-inbound=false`, `X-Correlation-Id: forjado` e `baggage: X-Correlation-Id=forjado` na entrada, o header de correlação recebido traz exatamente o ID dos logs; o reenvio da chave dentro do `baggage` não é verificado como erro
- [ ] `.\gradlew.bat check` executado com sucesso, sem regressão

## Comments
