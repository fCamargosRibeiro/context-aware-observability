# 04: Header explícito da aplicação, escopos aninhados e concorrência

**Spec:** SPEC-002 · **CAs:** CA-02, CA-03, CA-10, CA-17 · **RF/RNF:** RF-02, RF-03 · **ADR:** ADR-0009, ADR-0010

**What to build:** O interceptor aplica a tabela completa do ADR-0009 e lê o contexto a cada chamada, sem guardar valor entre chamadas.
- Se a aplicação já definiu o header de correlação na chamada, o valor dela prevalece e sai uma única vez, inclusive vazio. A detecção não distingue caixa. O contexto de execução e o MDC locais não mudam, e a chamada seguinte, sem header, volta a levar o ID do escopo.
- Um escopo aninhado aberto pela API do core muda o ID enviado dentro dele; depois que fecha, inclusive por exceção, volta o anterior.
- Requisições concorrentes propagam cada uma o próprio ID.
- Um interceptor da aplicação executado depois do do starter decide o resultado: `set` substitui, `add` resulta em dois valores (comportamento documentado no ticket 09).

Na suíte de componente, o endpoint de teste ganha as variações de chamada que os CAs pedem, e a aplicação de teste registra um interceptor próprio no builder injetado (CA-17).

**Blocked by:** 03 (Tracer bullet)

**Status:** ready-for-agent

- [x] CA-02: com `trust-inbound=true` e a entrada `A`, a chamada com header `B` chega com exatamente `B` e a seguinte, sem header, com exatamente `A`; os eventos antes, entre e depois trazem `correlationId=A` e o `api` do core devolve `A`. Com header `""` na primeira, o destinatário não recebe o ID do contexto no header de correlação
- [x] CA-03: chamadas antes, dentro e depois de um escopo aninhado `B` chegam como `A → B → A`, também quando o código em `B` lança exceção capturada fora dele
- [x] CA-10: N requisições concorrentes com IDs distintos, sincronizadas por latch ou barreira com timeout e sem `sleep`; cada chamada de saída chega com exatamente o ID da requisição que a fez
- [x] CA-17: com interceptor da aplicação depois do do starter, `set` com `B` chega como exatamente `B`; `add` com `B` chega como dois valores, `A` e `B`
- [x] `.\gradlew.bat check` executado com sucesso, sem regressão

## Comments

### Implementação (agente, 2026-12-07)

- **Interceptor:** grava o header só quando a chamada ainda não o tem (`HttpHeaders.containsHeader`, sem distinguir caixa). Um valor da aplicação prevalece, inclusive vazio. É a primeira linha da tabela do ADR-0009, adiada do ticket 03.
- **Testes (seam 1), em `RestClientPropagationComponentTest.GivenTrustInboundEnabled`:**
  - CA-02: parametrizado com o nome do header em duas grafias (`X-Correlation-Id` e `x-correlation-id`, RF-04), mais a variante com valor vazio. Vermelho antes da mudança: o destinatário recebeu `[A], [A]` em vez de `[B], [A]`.
  - CA-03: sem e com exceção dentro de `B`. Passou de primeira, porque o interceptor já lia o contexto a cada chamada.
  - CA-10: 8 requisições sincronizadas pela `CyclicBarrier` com timeout, cada uma com o seu identificador de chamada. Passou de primeira.
  - CA-17: `set` resulta em `[B]` e `add` em `[A, B]`. Passou de primeira; registra o comportamento que decorre da ordem dos interceptores do Spring.
- **Mutação:** um interceptor que guarda o primeiro ID lido e o reaproveita derruba as duas variantes do CA-03 e o CA-10. Código restaurado. Para o CA-17 não encontrei mutação plausível do starter que ele detecte: o resultado depende da ordem dos interceptores, que vem do Spring.
- **Cache de contexto:** `GivenConcurrentRequests` declara as duas importações (`OutboundReceiverConfiguration` e `ConcurrencyBarrierConfiguration`). Só com a barreira, a chave do contexto coincidia com a do CA-15 da SPEC-001, e na execução completa o cache entregava um contexto sem o destinatário.
- **Fixture:** `OutboundCallController` ganhou os endpoints `explicit-header`, `nested`, `concurrent` e `app-interceptor`.

**Verificação:** `.\gradlew.bat check --rerun-tasks` → `BUILD SUCCESSFUL in 15s`, 150 testes, 0 falhas, 0 erros, 0 ignorados.
