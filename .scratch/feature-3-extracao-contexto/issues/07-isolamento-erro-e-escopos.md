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

- [ ] CA-10: uma requisição com campos de header e de body e, em seguida, outra sem nenhum, num executor de 1 thread: a segunda não traz campo da primeira; um valor preexistente no MDC sob a chave de um campo declarado volta ao MDC depois de cada requisição, inclusive com exceção tratada e não tratada no endpoint
- [ ] CA-11: N requisições concorrentes, com barreira e timeout e sem `sleep`, cada uma com valores distintos de header e de body: cada evento do endpoint traz exatamente os valores da sua requisição
- [ ] CA-12: uma exceção não tratada depois da leitura do body, no servidor embarcado: os eventos da página de erro trazem o Correlation ID e todos os campos protegidos da requisição original, sem novo DEBUG de campo; com `@ExceptionHandler`, o evento dele traz os campos do body
- [ ] CA-13: dentro de um escopo aninhado aberto com `ExecutionContext.empty()` no endpoint, os eventos não trazem os campos da requisição, e os eventos depois de fechá-lo voltam a trazê-los
- [ ] `.\gradlew.bat check` executado com sucesso, com o comando e o resultado registrados abaixo

## Comments
