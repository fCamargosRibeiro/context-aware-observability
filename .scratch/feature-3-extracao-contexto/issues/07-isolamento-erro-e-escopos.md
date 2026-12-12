# 07: Isolamento, concorrência, despacho `ERROR` e escopos aninhados

**Spec:** SPEC-003 · **CAs:** CA-10, CA-11, CA-12, CA-13 · **RF/RNF:** RF-07, RF-08, RF-10, RF-11 · **ADR:** ADR-0010, ADR-0011

**What to build:**
- **Despacho `ERROR` (RF-11):**
  - o filtro guarda num atributo da requisição o Correlation ID e os campos já protegidos, de header e de body;
  - o advice do ticket 06 atualiza esse atributo;
  - no despacho `ERROR`, o filtro reabre o escopo com o Correlation ID e esses campos, sem nova extração, nova validação nem novo DEBUG.
- **Verificações de isolamento e restauração**, que devem passar com o código dos tickets anteriores. Um teste que passe de primeira é provado por mutação, como na feature 2.

Seam 1, com o servidor embarcado no CA-12 (como `CorrelationIdEmbeddedServerComponentTest`) e a barreira com timeout no CA-11 (como `ConcurrencyBarrierConfiguration`).

**Blocked by:** 06

**Status:** ready-for-agent

- [x] CA-10: uma requisição com campos de header e de body e, em seguida, outra sem nenhum, num executor de 1 thread: a segunda não traz campo da primeira; um valor preexistente no MDC sob a chave de um campo declarado volta ao MDC depois de cada requisição, inclusive com exceção tratada e não tratada no endpoint
- [x] CA-11: N requisições concorrentes, com barreira e timeout e sem `sleep`, cada uma com valores distintos de header e de body: cada evento do endpoint traz exatamente os valores da sua requisição
- [x] CA-12: uma exceção não tratada depois da leitura do body, no servidor embarcado: os eventos da página de erro trazem o Correlation ID e todos os campos protegidos da requisição original, sem novo DEBUG de campo; com `@ExceptionHandler`, o evento dele traz os campos do body
- [x] CA-13: dentro de um escopo aninhado aberto com `ExecutionContext.empty()` no endpoint, os eventos não trazem os campos da requisição, e os eventos depois de fechá-lo voltam a trazê-los
- [x] `.\gradlew.bat check` executado com sucesso, com o comando e o resultado registrados abaixo

## Comments

### 2026-12-12: implementação

Seams combinados com o mantenedor:
- **Seam 1, MockMvc (CAs 10, 11 e 13):** nova `ContextFieldsIsolationComponentTest`.
- **Seam 1, servidor embarcado (CA-12):** nova `ContextFieldsEmbeddedServerComponentTest`, com `ErrorPageLoggingConfiguration`.
- **Endpoints de prova:** `ContextFieldsProbeController` ganhou os `POST` que faltavam: falha tratada e não tratada, concorrente, com a barreira de `ConcurrencyBarrierConfiguration`, e aninhado. Ganhou também um `@ExceptionHandler` local, para não mexer no `ProbeExceptionHandler`, que a suíte inteira compartilha.

O que mudou em produção (RF-11):
- O atributo da requisição deixou de guardar só o Correlation ID (`RESOLVED_ID_ATTRIBUTE`) e passou a guardar o `ExecutionContext` já protegido (`REQUEST_CONTEXT_ATTRIBUTE`), que só carrega `ProtectedValue` (ADR-0011).
- O filtro grava esse contexto depois dos campos de header.
- O advice acrescenta os campos do body ao contexto **guardado** e não ao atual. Assim, um escopo vazio aberto pela aplicação não apaga a requisição do despacho `ERROR`.
- No despacho `ERROR`, o filtro reabre o contexto guardado, sem extração, validação ou DEBUG novos.
- `CorrelationFilter.isWithinRequestScope` deu lugar a `requestContext`, que devolve `null` fora do escopo da requisição, e a `rememberRequestContext`.

Cadeia de segurança só do CA-12:
- No servidor real não há o `csrf()` do MockMvc. `FailingProbeSecurity`, importada só por essa classe, cria uma cadeia com `@Order(HIGHEST_PRECEDENCE)` e `securityMatcher("/probe/body-fields/fail")`, com o CSRF desligado só nesse caminho.
- A cadeia da suíte continua igual.

Vermelhos:
- `givenUnhandledExceptionAfterBodyIsRead_...` (CA-12): a página de erro só tinha o Correlation ID, o `traceId` e o `spanId`.

Testes que passaram de primeira, como o ticket previa, e foram provados por mutação. O código foi restaurado depois de cada mutação.

| Mutação | Testes que falharam |
|---|---|
| Advice não guarda os campos do body no atributo | `givenUnhandledExceptionAfterBodyIsRead_...` |
| Advice não abre o escopo aninhado | `givenHandledExceptionAfterBodyIsRead_...` |
| Despacho `ERROR` tratado como requisição nova | `givenUnhandledExceptionAfterBodyIsRead_...` |
| Despacho `ERROR` repete o DEBUG dos campos de header, com o contexto original | `givenUnhandledExceptionAfterBodyIsRead_...` (3 DEBUGs em vez de 2) |
| Projeção no MDC não remove o campo ausente | `givenNestedScopeWithEmptyContext_...` (CA-13) |
| Projeção no MDC não restaura o valor anterior | os três testes do CA-10 e do CA-13 sem barreira |
| Fechar um escopo não encerra os internos (ADR-0010) | os dois testes do CA-10 |
| Advice abre o contexto da requisição anterior | os quatro testes da classe, inclusive o do CA-11 |
| Filtro abre o contexto da requisição anterior | os quatro testes da classe, inclusive o do CA-11 |

Dois tropeços nos testes, corrigidos antes do resultado acima:
- **Logger do handler:** ele era filho do logger do endpoint (`...ContextFieldsProbeController.handler`), e a captura do endpoint recebia o evento do handler. Passou a ser `...ContextFieldsProbeControllerHandler`.
- **Ordem das chaves:** a ordem das chaves do mapa devolvido não é estável. As comparações do body da resposta passaram a usar `JSONAssert` estrito.

```
.\gradlew.bat check --rerun-tasks
BUILD SUCCESSFUL in 19s
405 testes (399 anteriores + 2 de ContextFieldsEmbeddedServerComponentTest + 4 de ContextFieldsIsolationComponentTest), 0 falhas, 0 erros, 0 ignorados
```

### 2026-12-12: revisão

Revisão com `/code-review`: seis achados. O mantenedor aceitou corrigir os itens 2 a 6 e registrar o 1.

Seam: seam 1 com o servidor embarcado, na nova `ContextFieldsThreadReuseComponentTest`. O Tomcat roda com 1 thread de atendimento, e um filtro de teste à frente de todos registra o contexto da thread na entrada de cada requisição. O que uma requisição deixa na thread aparece na entrada da seguinte, antes do filtro de correlação.

Correções:

2. **O advice abria um escopo que ninguém fechava no despacho `ASYNC`.** Este problema vinha do ticket 06. O atributo com o contexto continuava na requisição depois que o filtro retornava, e o filtro não roda no `ASYNC`. Um `AsyncContext.dispatch` para um endpoint de body abria o escopo do body sem o da requisição em volta. Agora o filtro mantém a marca `WITHIN_SCOPE_ATTRIBUTE` só enquanto atende, com remoção num `finally`, e `requestContext` devolve `null` sem ela.
   - Vermelho: `givenAsyncDispatchToBodyEndpoint_whenNextRequestReusesTheThread_...`, em que a requisição seguinte começava com `{pix-key=***2b1a, end-to-end-id=E2E-1}` na thread. O endpoint de prova novo é `POST /probe/body-fields/async-dispatch`.
3. **Faltava um teste do despacho `ERROR` real que verificasse a thread depois dele.** O teste novo é `givenUnhandledExceptionAfterBodyIsRead_whenNextRequestReusesTheThread_...`. Ele passou de primeira e foi provado por mutação, com o código restaurado depois:

   | Mutação | Testes que falharam |
   |---|---|
   | Despacho `ERROR` reabre o contexto original sem fechá-lo | `givenUnhandledExceptionAfterBodyIsRead_whenNextRequestReusesTheThread_...`, com `{end-to-end-id=E2E-1, channel-id=mobile, pix-key=***2b1a}` na entrada da requisição seguinte. O teste do item 2 caiu junto porque herdou a thread contaminada. |

4. **`docs/architecture.md` §5, passo 7:** descreve o contexto guardado, com o ID e os campos de header e de body, e diz que, no `ASYNC`, o advice não abre escopo.
5. **Javadoc do atributo:** ele guarda valores já tratados pela política, e com `ALLOW` é o valor recebido. Antes dizia "nunca o valor recebido".
6. **Leitura dupla de `requestContext` no advice:** agora é uma leitura só, com saída cedo quando o resultado é nulo.

Registrado sem mudança:

1. **Uma exceção ao extrair um campo de header deixaria o despacho `ERROR` sem o contexto guardado.** O filtro grava o atributo só depois de `withHeaderFields`. A configuração validada na inicialização torna o caso inalcançável:
   - `protect` só lança exceção com `HMAC` sem chave, que o CA-16 barra, ou com `DROP`, que o filtro pula;
   - `withField` só lança exceção com um nome inválido, que o CA-14 barra.

   Sem um caminho que produza a falha, não há teste vermelho pela interface pública.

```
.\gradlew.bat check --rerun-tasks
exit=0
407 testes (405 anteriores + 2 de ContextFieldsThreadReuseComponentTest), 0 falhas, 0 erros, 0 ignorados
```

### 2026-12-12: segunda revisão

A segunda rodada de `/code-review` não achou bug no código de produção e trouxe três achados menores. O mantenedor aceitou corrigir os itens 1 e 3 e registrar o 2.

1. **O teste de reuso da thread não procurava um Correlation ID vazado.** O filtro de entrada passou a registrar também `ExecutionContext.current().correlationId()`. O teste agora exige `correlation ID none` e um MDC sem a chave `correlationId`. Os dois testes foram renomeados para `..._thenItStartsWithoutTheRequestContext`.

   | Mutação | Testes que falharam |
   |---|---|
   | Despacho `ERROR` reabre só o ID, sem campos, e não fecha o escopo | os dois de `ContextFieldsThreadReuseComponentTest`. A requisição seguinte começava com `correlation ID 39b9658c-...` e `context fields {}`. A verificação anterior, só de campos, continuaria verde. |

2. **O advice abre um contexto e guarda outro: registrado sem mudança, a diferença é intencional.** O escopo aninhado parte do contexto atual, para os logs do endpoint respeitarem um escopo que a aplicação tenha aberto. O contexto guardado parte do contexto do filtro, para o despacho `ERROR` reabrir a requisição original, e não o escopo da aplicação (RF-11). O código já diz isso no comentário "O do filtro, e não o atual", e a seção de implementação acima também.
3. **Blocos given/when/then (`CODING_STANDARDS.md` §3):** os testes de `ContextFieldsThreadReuseComponentTest` passaram a ter `// given`, `// when` e `// then` separados. O helper agora só faz a requisição e devolve o evento de entrada. `ContextFieldsEmbeddedServerComponentTest` ficou como estava: o revisor citou as linhas 206 a 217, mas o arquivo tem 141 linhas, e os testes dele já têm os três blocos.

```
.\gradlew.bat check --rerun-tasks
exit=0
407 testes, 0 falhas, 0 erros, 0 ignorados
```
