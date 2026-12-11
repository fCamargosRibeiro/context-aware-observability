# 02: Campos no `ExecutionContext`

**Spec:** SPEC-003 · **CAs:** CA-04 · **RF/RNF:** RF-05, RF-06, RNF-01 · **ADR:** ADR-0001, ADR-0010, ADR-0011

**What to build:** O `ExecutionContext` do core passa a carregar campos de negócio:
- leitura: `field(nome)` (`Optional<String>`) e `fields()` (mapa imutável);
- escrita: `withField(nome, ProtectedValue)`, que devolve um novo contexto com o Correlation ID e os demais campos mantidos. Não existe escrita com `String` (ADR-0011).

O nome é validado pelo RF-02 (kebab-case minúsculo, começando por letra). Um nome inválido lança exceção cuja mensagem não traz o nome nem o valor. `context` passa a depender de `security.api`, sem ciclo.

A projeção dos campos no MDC não entra aqui: ela depende dos campos declarados na configuração e nasce no ticket 03.

Seam 2 (unitário no core), como `ExecutionContextTest`.

**Blocked by:** 01

**Status:** ready-for-agent

- [x] CA-04: com campos protegidos e escopos aninhados abertos pela API do core, `field` e `fields` devolvem os valores do escopo ativo, o Correlation ID é mantido, o escopo externo volta ao fechar (inclusive com exceção) e `fields()` é imutável; um nome fora do kebab-case é recusado, e a mensagem não contém o nome nem o valor
- [x] Suíte de arquitetura verde (`context` → `security.api` sem ciclo)
- [x] `.\gradlew.bat check` executado com sucesso, com o comando e o resultado registrados abaixo

## Comments

### 2026-12-11: implementação

Seam 2, combinado no ticket: `ExecutionContextTest`, só pelo `api` do core. Os valores protegidos dos testes vêm de `FieldProtector.withoutHmacKey().protect(ALLOW, ...)`, o único caminho para um `ProtectedValue` (ADR-0011).

- **Interface:** `withField(String, ProtectedValue)` acrescenta ou substitui o campo e mantém o Correlation ID e os demais campos; `withCorrelationId` mantém os campos; `field(String)` devolve `Optional<String>`; `fields()` devolve um `Map<String, String>` imutável (`Map.copyOf`). O contexto guarda o texto já protegido, e não o `ProtectedValue`, porque a leitura é por `String` (RF-06).
- **Nome (RF-02):** `[a-z][a-z0-9-]*`. Fora disso, `IllegalArgumentException` com a mensagem `field name must be lowercase kebab-case, starting with a letter`, sem o nome nem o valor. Nome ou valor nulos lançam `NullPointerException`. A regra fica privada no `context`; o ticket 04, que valida os nomes na configuração, decide se ela passa a ser compartilhada.
- **Ciclos vermelho → verde:** (1) campo lido e Correlation ID mantido nos dois sentidos; (2) campos acompanhando escopos aninhados, com e sem exceção, e `fields()` imutável; (3) nomes `endToEndId`, `1-campo`, `end_to_end`, `-campo`, `campo x` e vazio recusados, e quatro nomes válidos aceitos. Cada ciclo falhou antes da implementação.
- **Arquitetura:** `context` passa a depender de `security.api`, sem ciclo; a suíte de arquitetura passa sem alteração.

```
.\gradlew.bat check --rerun-tasks
BUILD SUCCESSFUL in 16s
279 testes (265 anteriores + 14 novos em ExecutionContextTest), 0 falhas, 0 erros, 0 ignorados
```

### 2026-12-11: code review

Seis achados, todos `nit`, conferidos contra o código, a spec e os padrões.

**Corrigidos:**
1. `field(null)` lançava uma NPE sem mensagem, de dentro do `Map.copyOf`. Agora faz `requireNonNull(name, "name")`, com `@throws` no Javadoc, como o `withField`. Teste novo `givenNullName_whenFieldIsRead_thenItThrowsNullPointerExceptionNamingTheArgument`, que falhou antes da correção.
2. A linha de `context` no `docs/architecture.md` §4 passa a citar os campos (`withField`, `field`, `fields`), o `ProtectedValue` de `security.api` e a feature 3.

**Registrados sem mudança:**
3. Sem limite de tamanho no nome: o RF-02 não define limite, e o nome vem da configuração validada na inicialização, não de entrada externa.
4. `a-` e `a--b` aceitos: é o que o RF-02 diz (letras minúsculas, dígitos e `-`, começando por letra). Endurecer seria emenda à spec.
5. `assertThatThrownBy` em vez de `assertThrows`: é o padrão de fato do projeto (24 usos contra 0).
6. `Status` continua `ready-for-agent`: o `done` é do mantenedor.

```
.\gradlew.bat check --rerun-tasks
BUILD SUCCESSFUL in 19s
280 testes, 0 falhas, 0 erros, 0 ignorados
```
