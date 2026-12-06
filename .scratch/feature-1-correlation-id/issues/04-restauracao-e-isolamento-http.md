# 04: Restauração e isolamento na borda HTTP

**Spec:** SPEC-001 · **CAs:** CA-08, CA-14, CA-15, CA-22, CA-25 · **RF/RNF:** RF-01, RF-07, RF-08, RF-09, RF-10

**What to build:** O Correlation ID de uma requisição nunca sobra para a próxima nem se mistura com o de outra.
- Depois de uma exceção, tratada (4xx via `@ControllerAdvice`) ou não tratada, o contexto externo é restaurado e a resposta traz o header de correlação.
- Num executor de uma thread, uma requisição com ID não contamina a seguinte.
- Um `correlationId` que já estava no MDC antes do filtro volta a valer depois dele, inclusive no caminho de exceção.
- Requisições concorrentes ficam isoladas.
- No servidor embarcado, o 500 final entregue pelo contêiner traz o mesmo ID registrado no evento.
- Os eventos registrados no encaminhamento do contêiner para a página de erro trazem o mesmo ID, sem resolver de novo.

**Blocked by:** 03 (Escopos aninhados pelo `api` do core)

**Status:** ready-for-agent

- [x] CA-08: com um contexto externo aberto pelo `api` do core, o caso tratado devolve 4xx com o ID registrado no header e o caso não tratado propaga a exceção. Nos dois casos, a leitura pelo `api` do core na mesma thread devolve o contexto externo original
- [x] CA-14: com confiança ligada e executor de 1 thread, A (`id-a`) e depois B (sem header): os eventos de A usam `id-a`, os de B usam o UUID devolvido a B, e um evento fora de cada requisição fica sem a chave. Com `correlationId=externo` antes do filtro, o evento seguinte fora do filtro volta a `externo`, tanto no término normal quanto no término por exceção
- [x] CA-15: N requisições concorrentes com IDs distintos, sincronizadas por latch ou barreira com timeout e sem `sleep`: cada evento tem o ID da própria requisição
- [x] CA-22: no servidor embarcado, uma exceção não tratada resulta em 500 com o mesmo ID do evento registrado
- [x] CA-25: no servidor embarcado, os eventos registrados no encaminhamento para a página de erro trazem o mesmo `correlationId` do evento do endpoint e do header do 500, com `trust-inbound` desligado e ligado
- [x] `.\gradlew.bat check` executado com sucesso, sem regressão

## Evidências

**Implementado em 2026-12-05 com a skill `tdd`, no seam 1 (MockMvc e servidor embarcado). Aguarda revisão independente e aceite do mantenedor.**

| CA | Teste | Ciclo |
|---|---|---|
| CA-22 | `CorrelationIdEmbeddedServerComponentTest.givenEndpointThatLogsAndThrowsUnhandledException_…` (Tomcat embarcado, `HttpClient` do JDK) | Sem RED: o Tomcat preserva o header gravado antes da cadeia no 500 vindo de exceção (risco levantado nas revisões anteriores, não confirmado). Mutação temporária (header gravado depois da cadeia): falhou; restaurado |
| CA-25 | `CorrelationIdEmbeddedServerComponentTest.givenUnhandledException_whenContainerForwardsToErrorPage_…` (confiança desligada) e `GivenTrustInboundEnabled.whenContainerForwardsToErrorPage_…` (`A`) | RED nas 2 variantes (evento da página de erro com `correlationId` nulo) → GREEN. A variante com confiança desligada prova o "sem resolver de novo": uma nova resolução geraria outro UUID |
| CA-08 | `CorrelationIsolationComponentTest.givenOuterContextOpenedByCoreApi_whenEndpointThrowsHandledException_…` (409 via `@RestControllerAdvice`) e `…UnhandledException_…` | Sem RED (pilha do ticket 03). Mutação temporária (fechamento perde o escopo pai): os 2 falharam; restaurado |
| CA-14 | `…givenSingleThreadExecutor_whenRequestWithIdIsFollowedByRequestWithoutHeader_…` e `…givenPreexistingCorrelationIdInMdc_whenRequestEndsNormallyOrByException_…` | Sem RED. Mutação temporária (projeção sempre remove a chave em vez de restaurar): o caso do valor preexistente falhou; restaurado |
| CA-15 | `CorrelationIsolationComponentTest.GivenConcurrentRequests.whenTheyOverlapInsideTheEndpoint_…` (8 requisições, `CyclicBarrier` dentro do endpoint, timeouts, sem `sleep`) | Sem RED. Mutação temporária (armazenamento do contexto compartilhado entre threads): falhou; restaurado |

**Decisões de implementação:**

- O filtro é registrado para `REQUEST` e `ERROR` (o `FilterRegistrationBean` registra só `REQUEST` por padrão) e não pula o dispatch de erro. `ASYNC` continua fora (feature 5).
- No primeiro passo, o ID resolvido fica num atributo da requisição. No dispatch de erro, o filtro reabre o escopo com esse ID, sem resolver de novo e sem novo diagnóstico (CA-25).

**Correções da revisão de 2026-12-05 (`/code-review` contra `0cd8742`):**

- O 500 perdia o header quando algo o limpava antes do erro (`response.reset()`) ou quando o contêiner não o preservava. Agora o dispatch de erro repõe o header se `return-in-response` estiver ligado, a resposta não tiver sido enviada e o header estiver ausente; o da aplicação prevalece. Teste `CorrelationIdEmbeddedServerComponentTest.givenEndpointThatResetsResponseBeforeUnhandledException_…` com o endpoint `/probe/fail-after-reset`: RED (header ausente no 500) → GREEN.
- Testes do servidor embarcado com blocos `// given`, `// when`, `// then` completos; leitura do ID registrado via `singleElement()` antes de usar o valor; barreira do CA-15 reiniciada a cada teste.
- `docs/architecture.md` §5 descreve o dispatch `ERROR`.
- **Limitação registrada** (`docs/architecture.md` §5): o evento do contêiner com o stack trace da exceção não tratada sai sem `correlationId`, porque é emitido entre o fechamento do escopo da requisição e a reabertura no dispatch de erro.
- Fixtures de teste: `/probe/fail`, `/probe/fail-handled` com `ProbeExceptionHandler` (409), `/probe/concurrent` com a barreira de `ConcurrencyBarrierConfiguration` (só nos contextos que a importam) e `ErrorPageLoggingConfiguration`, um `ErrorAttributes` que registra um evento ao montar a página de erro.
- Primeira execução do CA-15 falhou por defeito da fixture (`@RequestParam` sem nome, o build não usa `-parameters`), corrigido antes da verificação.

Comando: `.\gradlew.bat check --rerun-tasks`. Resultado: `BUILD SUCCESSFUL in 8s`, 81 testes, 0 falhas, 0 erros. Depois das correções da revisão: `BUILD SUCCESSFUL in 9s`, 82 testes, 0 falhas, 0 erros.

## Comments
