# 10: Validação do Correlation ID definido pela API do core

**Spec:** SPEC-002 · **CAs:** CA-18 · **RF/RNF:** RF-10, RNF-01 · **ADR:** ADR-0001, ADR-0005 (nota de 2026-12-07)

**What to build:** Um Correlation ID inválido definido pela aplicação na API do core é recusado quando o contexto é montado. Assim, ele nunca chega ao MDC nem ao header das chamadas de saída.
- `ExecutionContext.withCorrelationId` aplica a regra de formato do ADR-0005: até 128 caracteres de `[A-Za-z0-9._-]`, sem vazio e sem caractere de controle.
- Com `null`, lança `NullPointerException`; com valor fora da regra, `IllegalArgumentException`. A mensagem nomeia o motivo (vazio, caractere de controle, tamanho ou formato) sem repetir o valor.
- A regra é uma só: `context.api` a usa pelo `api` de `correlation.api`, sem duplicar e sem criar ciclo (hoje `correlation` não depende de `context`). Como expô-la no `api` fica para este ticket decidir.
- O interceptor do `RestClient` não muda.

Origem: pendência registrada na revisão do ticket 06.

**Blocked by:** nenhum. Não bloqueia os tickets 07 a 09.

**Status:** ready-for-agent

- [x] CA-18 (core): IDs válidos (`job-1`, um UUID, 128 caracteres permitidos) montam o contexto. `null`, `""`, `" "`, CR/LF ou tabulação, 129 caracteres e caractere fora do formato (`pedido 123`) falham com a exceção do RF-10. A mensagem nomeia o motivo e não contém o valor, e o contexto ativo na thread continua o anterior
- [x] CA-18 (seam 1): tentar abrir um escopo com CR/LF antes de uma chamada lança a exceção, e nenhuma chamada chega ao destinatário
- [x] Suíte de arquitetura sem ciclo nem dependência nova no core (RNF-01)
- [x] `.\gradlew.bat check` executado com sucesso, sem regressão

## Comments

### Implementação (agente, 2026-12-07)

- **Como a regra foi exposta:** uma classe pública nova em `correlation.api`, `CorrelationIdFormat`, com:
  - `isEmpty(String)`: vazio ou só espaço ASCII, como o resolver já tratava;
  - `violationOf(String)`: devolve `Optional<RejectionReason>`, verificando caractere de controle, depois tamanho, depois formato. Nunca devolve `REPEATED`.

  `CorrelationIdResolver` deixou de ter a regra privada e passou a usar essa classe. `ExecutionContext.withCorrelationId` usa a mesma classe pelo `api`. A dependência é `context.api` → `correlation.api`, sem ciclo, porque `correlation` não depende de `context`.
- **`ExecutionContext.withCorrelationId`:**
  - `null` → `NullPointerException`.
  - Vazio → `IllegalArgumentException("correlationId must not be empty")`.
  - Demais violações → `IllegalArgumentException`, com uma mensagem por motivo: caractere de controle, 128 caracteres ou formato `[A-Za-z0-9._-]`. A mensagem nunca repete o valor.
  - `ExecutionContext.empty()` não muda.
- **Testes:**
  - Core (`ExecutionContextTest`, marcados "CA-18 da SPEC-002", para não confundir com o CA-18 da SPEC-001 que já está nessa classe):
    - IDs válidos: `job-1`, um UUID e 128 caracteres permitidos.
    - Inválidos: CR/LF, tabulação, 129 caracteres e `pedido 123`. A mensagem nomeia o motivo e não contém o valor, e o contexto ativo continua `A`.
    - Vazios: `""` e `" "`.
    - Nulo.
    - Antes da implementação, os 7 casos inválidos falhavam.
  - Seam 1 (`RestClientPropagationComponentTest`): o endpoint `/probe/outbound/invalid-scope` tenta abrir um escopo com CR/LF. A causa raiz é a `IllegalArgumentException` do core, com "control character" e sem o valor, e nenhuma chamada chega ao destinatário.
- **Mutações** (código restaurado depois de cada uma):
  - Sem a validação em `withCorrelationId`: falham os 7 casos inválidos do core e o teste do seam 1.
  - `isEmpty` aceitando só `""`: falham o caso `" "` do contexto e o caso "só espaços ASCII" de `CorrelationIdResolverTest`. A regra é mesmo uma só para os dois caminhos.
- **Achado da mutação no seam 1:** sem a validação do core, o próprio `HttpClient` do JDK recusa o header, mas lança uma `IllegalArgumentException` cuja mensagem repete o valor (`invalid header value: "job-1\r\nforjado"`). Por isso o teste verifica a mensagem, e não só o tipo da exceção.
- **`docs/architecture.md` §4:** as linhas de `context` e de `correlation` registram a nova dependência e o `CorrelationIdFormat` no `api`.
- **RNF-01:** `CoreIndependenceTest` e `ComponentBoundariesTest` verdes, sem regra nova nem dependência nova no core.

**Verificação:** `.\gradlew.bat check --rerun-tasks` → `BUILD SUCCESSFUL in 15s`, 198 testes, 0 falhas, 0 erros, 0 ignorados.

### Correções da revisão (`/code-review` sobre as alterações não commitadas, 2026-12-07)

- **Corrigido:** o Javadoc de `CorrelationIdFormat` documenta que `violationOf` espera um valor que já passou por `isEmpty` (um vazio resultaria em `INVALID_FORMAT`). Também documenta que os dois métodos lançam `NullPointerException` com `null`.
- **Corrigido:** os testes de erro do CA-18 (`ExecutionContextTest` e o do seam 1) usam `assertThatThrownBy`, como o resto do projeto (`CODING_STANDARDS.md` §3), em vez de `catchThrowable`. A leitura do contexto ativo vem depois da asserção.
- **Corrigido:** o README, na seção do escopo aninhado, documenta o formato aceito por `withCorrelationId` e as exceções (`CODING_STANDARDS.md` §5, porque o contrato mudou).
- **Sem mudança:** o teste do seam 1 lança a exceção antes de qualquer chamada e não passa pelo interceptor. É o que o CA-18 do seam 1 pede, e a verificação da mensagem distingue a validação do core da recusa do `HttpClient`.

Comando: `.\gradlew.bat check --rerun-tasks`. Resultado: `BUILD SUCCESSFUL in 14s`, 198 testes, 0 falhas, 0 erros, 0 ignorados.
