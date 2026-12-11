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

- [ ] CA-04: com campos protegidos e escopos aninhados abertos pela API do core, `field` e `fields` devolvem os valores do escopo ativo, o Correlation ID é mantido, o escopo externo volta ao fechar (inclusive com exceção) e `fields()` é imutável; um nome fora do kebab-case é recusado, e a mensagem não contém o nome nem o valor
- [ ] Suíte de arquitetura verde (`context` → `security.api` sem ciclo)
- [ ] `.\gradlew.bat check` executado com sucesso, com o comando e o resultado registrados abaixo

## Comments
