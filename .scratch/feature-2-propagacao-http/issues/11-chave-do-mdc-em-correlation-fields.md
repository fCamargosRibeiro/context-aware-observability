# 11: Recusar a chave do MDC em `correlation.fields`

**Spec:** SPEC-002 · **CAs:** CA-19 · **RF/RNF:** RF-11, RF-07 · **ADR:** ADR-0005, ADR-0008, ADR-0009 (acréscimo de 2026-12-07)

**What to build:** A inicialização falha se a chave do MDC do starter estiver em `management.tracing.baggage.correlation.fields`. Sem isso, o Micrometer grava nessa chave o valor recebido no `baggage` W3C, e os logs mostram um ID que não passou pela política de confiança.
- Com o starter habilitado numa aplicação web servlet, seja qual for `context-aware.propagation.enabled`, falhar se o valor efetivo de `context-aware.correlation.mdc-key` (padrão `correlationId`, inclusive omitido) constar em `correlation.fields`. A comparação não distingue caixa e ignora os espaços em volta.
- A mensagem nomeia `context-aware.correlation.mdc-key` e `management.tracing.baggage.correlation.fields`.
- A verificação lê a lista pelo `Binder`, sem classes do Micrometer, e falha num bean que não é preguiçoso, como a do ticket 07. Ela fica com a auto-configuração do MDC (componente `mdc`), e não com a da propagação.
- `remote-fields` não entra nessa regra: sem `correlation.fields`, o Micrometer não grava no MDC.

**Documentação:**
- README: a nova falha, e que ela vale também com a propagação desligada. Hoje o README diz que, com a propagação desligada, "a verificação de colisão não roda", e precisa distinguir as duas verificações.
- `docs/architecture.md` §5, parágrafo de configuração: a mesma distinção.

Origem: achado da revisão do ticket 09, confirmado por experimento (ver os comentários do ticket 09).

**Blocked by:** nenhum. O ticket 09 pode ser commitado antes. Este ticket deve entrar antes do encerramento da feature 2.

**Status:** ready-for-agent

- [ ] CA-19: com o starter habilitado, `mdc-key` efetiva (padrão omitido ou configurada) em `correlation.fields`, com a mesma grafia, com caixa diferente ou com espaços em volta num valor indexado, faz a inicialização falhar, com a mensagem nomeando as duas propriedades. O mesmo vale com `propagation.enabled=false`, sem o Micrometer, sem o `spring-boot-restclient` e com inicialização preguiçosa. Com `mdc-key` só em `remote-fields`, ou com um campo alheio, o contexto inicia. Com `enabled=false` ou fora de servlet, a colisão não impede a inicialização
- [ ] README e `docs/architecture.md` §5 distinguem as duas verificações
- [ ] `.\gradlew.bat check` executado com sucesso, sem regressão

## Comments
