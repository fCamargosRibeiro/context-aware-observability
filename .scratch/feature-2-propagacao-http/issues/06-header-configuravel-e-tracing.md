# 06: Header configurável e coexistência com o tracing, com e sem tracer

**Spec:** SPEC-002 · **CAs:** CA-06, CA-07, CA-08, CA-09 · **RF/RNF:** RF-01, RF-02, RF-04, RF-05 · **ADR:** ADR-0002, ADR-0008, ADR-0009

**What to build:** O header de saída usa o nome efetivo de `context-aware.correlation.header`, o mesmo da entrada. O starter não lê, grava, registra nem remove nada do baggage: o `traceparent` e os campos de baggage independentes da aplicação chegam intactos. Sem tracing, a propagação do header de correlação é a mesma. Uma chave homônima no `baggage` W3C recebido é a limitação aceita do ADR-0009 e não é tratada como erro.

Na suíte de componente, a variante sem tracing do CA-08 exclui a auto-configuração do tracer (o spike 02 mostrou que `management.tracing.enabled=false` ainda produzia `traceparent`).

**Blocked by:** 03 (Tracer bullet), 04 (Header explícito) e 05 (Chamadas sem contexto). O CA-08 repete os cenários dos CAs 01, 02 e 04.

**Status:** ready-for-agent

- [x] CA-06: com `header=X-Fluxo`, `trust-inbound=true` e a entrada `X-Fluxo: custom-1`, o destinatário recebe exatamente `X-Fluxo: custom-1` e nenhum `X-Correlation-Id`
- [x] CA-07: com tracing ativo, `traceparent` conhecido na entrada e um campo de baggage independente em `remote-fields`, o destinatário recebe o mesmo trace, o campo independente intacto e exatamente um header de correlação
- [x] CA-08: sem tracer, os cenários dos CAs 01, 02 e 04 produzem o mesmo header de correlação e nenhum `traceparent`
- [x] CA-09: com `trust-inbound=false`, `X-Correlation-Id: forjado` e `baggage: X-Correlation-Id=forjado` na entrada, o header de correlação recebido traz exatamente o ID dos logs; o reenvio da chave dentro do `baggage` não é verificado como erro
- [x] `.\gradlew.bat check` executado com sucesso, sem regressão

## Comments

### Implementação (agente, 2026-12-07)

- **Código de produção:** nenhuma mudança. O header vem de `context-aware.correlation.header` desde o ticket 03, e o starter não toca no baggage nem depende do tracer.
- **Testes (seam 1), em `RestClientPropagationComponentTest`:**
  - CA-06 (`GivenCustomCorrelationHeader`): chega exatamente `X-Fluxo: custom-1` e nenhum `X-Correlation-Id`.
  - CA-07 (`GivenIndependentBaggageFieldConfiguredByTheApplication`): com `remote-fields=X-Other`, chegam o `traceparent` do trace de entrada, `X-Other: other-1` e exatamente um `X-Correlation-Id`. O campo independente segue o mesmo formato do spike 02.
  - CA-08 (`GivenTracingDisabled`): exclui `OpenTelemetryTracingAutoConfiguration`, como no spike 02, e repete os cenários dos CAs 01, 04 e 02 (este com `trust-inbound=true`, em classe aninhada). O header de correlação é o mesmo, e nenhuma chamada traz `traceparent`.
  - CA-09: com `X-Correlation-Id: forjado` e `baggage: X-Correlation-Id=forjado` na entrada, o header de correlação traz exatamente o ID dos logs. O `baggage` de saída não é verificado.
- **Mutações** (código restaurado depois de cada uma):
  - Header fixo em `X-Correlation-Id` derruba o CA-06.
  - Remover `traceparent` ou `X-Other` no interceptor derruba o CA-07.
  - `@ConditionalOnBean(Tracer)`, ordenada depois da auto-configuração do tracer, derruba os três testes do CA-08 e mantém o CA-01 verde.
  - Ler o ID do baggage W3C recebido (o caminho do spike 01, simulado por reflexão) derruba só o CA-09, com `forjado` no destinatário, e mantém o CA-01 verde.
- **Constante compartilhada:** o `traceparent` conhecido passou para a classe externa (`KNOWN_TRACEPARENT`) e serve ao CA-05 e ao CA-07.

**Verificação:** `.\gradlew.bat check --rerun-tasks` → `BUILD SUCCESSFUL in 16s`, 158 testes, 0 falhas, 0 erros, 0 ignorados.

### Correções da revisão (`/code-review` sobre as alterações não commitadas, 2026-12-07)

- **Corrigido:** o CA-07 agora verifica que o header W3C `baggage` recebido, se houver, não tem chave igual ao header de correlação, sem distinguir caixa (RF-05). Antes, uma regressão que gravasse o ID no baggage passaria.
- **Corrigido:** a variante sem tracer do cenário do CA-04 (CA-08) agora verifica que o starter não emite evento, como o CA-04 original.
- **Mutações** (interceptor restaurado depois): acrescentar `baggage: X-Correlation-Id=<id>` derrubou o CA-07; um log DEBUG sem contexto derrubou o CA-04 e a sua variante no CA-08.
- **Sem mudança:** o CA-09 não confirma que o `baggage` forjado chegou ao tracer. A mutação de leitura do baggage, registrada acima, prova que o caminho é exercitado hoje. Exigir o reenvio no teste transformaria a limitação aceita do ADR-0009 em comportamento exigido.
- **Pendência de spec, fora deste ticket:** o interceptor grava o ID do escopo ativo sem validar. Um escopo aberto pela API do core com `""` envia um header vazio em vez de nenhum, e um valor com CR/LF faz a chamada da aplicação falhar. O RF-02 não define se um ID vazio ou inválido conta como "Correlation ID no contexto". Falta decidir se a validação fica no core (`withCorrelationId`) ou no interceptor. **Encaminhamento aceito pelo mantenedor (2026-12-07):**
- validar no core (`withCorrelationId`) com a regra de formato do ADR-0005, sem repetir o valor na mensagem;
- o ajuste da spec (RNF-01, novo RF e CA) e do ADR vem antes de um ticket próprio (10), que não bloqueia os tickets 07 a 09.

Comando: `.\gradlew.bat check --rerun-tasks`. Resultado: `BUILD SUCCESSFUL in 15s`, 158 testes, 0 falhas, 0 erros, 0 ignorados.
