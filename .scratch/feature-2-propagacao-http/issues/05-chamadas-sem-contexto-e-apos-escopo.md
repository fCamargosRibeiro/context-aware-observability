# 05: Chamadas sem contexto, escopo manual e chamada após o fim do escopo

**Spec:** SPEC-002 · **CAs:** CA-04, CA-05 · **RF/RNF:** RF-02, RF-03, RF-08 · **ADR:** ADR-0009

**What to build:** Sem Correlation ID no contexto, a chamada segue sem o header e sem log, mesmo com um span de tracing ativo (terceira linha da tabela do ADR-0009).
- Código fora de requisição (job, thread própria) chama sem header; ao abrir um escopo pela API do core com um ID próprio, esse ID é propagado.
- Uma chamada feita depois que o filtro de correlação fechou o escopo da requisição, ainda dentro do span HTTP de entrada, sai sem o header de correlação e mantém o trace no `traceparent`.

Na suíte de componente:
- o CA-04 executa o código fora de requisição numa thread própria da fixture;
- o CA-05 reaproveita a fixture `ObservationProbeConfiguration`, que envolve o filtro real de observação HTTP, para fazer a chamada depois da saída do filtro de correlação, ainda dentro do span.

**Blocked by:** 03 (Tracer bullet)

**Status:** ready-for-agent

- [x] CA-04: fora de requisição e de escopo, com tracing ativo e sem span prévio, o destinatário não recebe o header de correlação e o starter não emite evento; dentro de um escopo `job-1` aberto pela API do core, recebe exatamente `job-1`
- [x] CA-05: com o span HTTP de entrada ainda ativo depois do fechamento do escopo da requisição, a chamada chega sem o header de correlação e com `traceparent` do mesmo trace da entrada
- [x] `.\gradlew.bat check` executado com sucesso, sem regressão

## Comments

### Implementação (agente, 2026-12-07)

- **Código de produção:** nenhuma mudança. O interceptor dos tickets 03 e 04 já segue sem header quando não há Correlation ID e não emite logs.
- **CA-04 (`RestClientPropagationComponentTest`):** numa thread própria, a chamada sem escopo chega sem `X-Correlation-Id` e com `traceparent`, o que prova que o tracing está ativo. Dentro de um escopo `job-1` aberto pela API do core, chega exatamente `job-1`. Os eventos do starter, capturados em DEBUG, ficam vazios.
- **CA-05 (`GivenOutboundCallAfterTheCorrelationFilterInsideTheHttpSpan`):** a entrada traz um `traceparent` conhecido. A chamada feita depois do fechamento do escopo da requisição chega sem `X-Correlation-Id` e com o `traceparent` do mesmo trace.
- **Fixtures:**
  - `ObservationProbeConfiguration` ganhou um gancho opcional, `AfterCorrelationFilter`, executado depois do filtro de correlação, ainda dentro do span. Sem um bean desse tipo, o comportamento do CA-16 da SPEC-001 não muda.
  - `CallAfterCorrelationFilterConfiguration` faz a chamada de saída nesse ponto, pelo builder auto-configurado.
- **Testes que passaram de primeira, provados por mutação** (código restaurado depois de cada uma):
  - Gerar um UUID quando não há contexto derruba o CA-04.
  - Um log DEBUG sem contexto derruba o CA-04.
  - Reaproveitar o último ID visto derruba o CA-05 (e o CA-10).

**Verificação:** `.\gradlew.bat check --rerun-tasks` → `BUILD SUCCESSFUL in 14s`, 152 testes, 0 falhas, 0 erros, 0 ignorados.

### Correções da revisão (`/code-review` sobre as alterações não commitadas, 2026-12-07)

- **Corrigido:** `CallAfterCorrelationFilterConfiguration` só faz a chamada de saída quando a requisição traz o parâmetro `call`. Antes, uma requisição sem ele fazia uma chamada oculta a `/calls/null`.
- **Corrigido:** no CA-04, a asserção "o starter não emite evento" agora exclui os loggers da aplicação de teste (`...observability.componenttest`) com `eventsOutside`. Antes, o prefixo capturado também cobria as fixtures, e um log delas seria atribuído ao starter.
- **Sem mudança:** o gancho `AfterCorrelationFilter` rodaria também no dispatch ASYNC. O contexto do CA-05 não tem endpoint assíncrono, então o caso é hipotético.
- **Sem mudança:** `ObjectProvider.ifAvailable` falharia com dois beans `AfterCorrelationFilter`. Só existe um, então o caso também é hipotético.

Comando: `.\gradlew.bat check --rerun-tasks`. Resultado: `BUILD SUCCESSFUL in 22s`, 152 testes, 0 falhas, 0 erros, 0 ignorados.
