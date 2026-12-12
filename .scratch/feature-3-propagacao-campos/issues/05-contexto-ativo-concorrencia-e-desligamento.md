# 05: Contexto ativo, concorrência e desligamento

**Spec:** SPEC-004 · **CAs:** CA-08, CA-09, CA-10 · **RF/RNF:** RF-08, RF-11 · **ADR:** ADR-0009, ADR-0010, ADR-0012

**What to build:** Os campos seguem o escopo ativo no momento da chamada, como o Correlation ID:
- **Antes da leitura do body:** uma chamada feita num `HandlerInterceptor.preHandle` leva os campos de header e não o de body; feita no endpoint, leva os dois.
- **Escopo aninhado:** dentro de um escopo aberto com `ExecutionContext.empty()`, a chamada não leva nenhum campo; depois de fechá-lo, volta a levar.
- **Fora de escopo:** uma chamada numa thread própria não leva nenhum campo.
- **Concorrência:** N requisições concorrentes, sincronizadas por barreira com timeout e sem `sleep`, cada uma com valores distintos de header e de body; cada chamada recebida pelo destinatário traz exatamente os valores da sua requisição.
- **Desligamento:** com `context-aware.propagation.enabled=false`, o destinatário na allowlist não recebe nenhum header de saída nem o de correlação.

Espera-se que boa parte passe sem código novo, porque o interceptor já lê o escopo ativo; cada teste que passar de primeira precisa da prova por mutação do `AGENTS.md`.

Seam 1, com `ConcurrencyBarrierConfiguration` no CA-09.

**Blocked by:** 03

**Status:** ready-for-agent

- [ ] CA-08: chamada antes da leitura do body sem o campo de body; no endpoint, com os dois; escopo vazio aninhado sem campos e de volta depois de fechá-lo; thread própria sem campos
- [ ] CA-09: requisições concorrentes, cada chamada com exatamente os valores da sua requisição
- [ ] CA-10: com a propagação desligada, nenhum header de saída nem o de correlação
- [ ] Testes que passarem de primeira provados por mutação, registrada abaixo
- [ ] `.\gradlew.bat check` executado com sucesso, com o comando e o resultado registrados abaixo

## Comments
