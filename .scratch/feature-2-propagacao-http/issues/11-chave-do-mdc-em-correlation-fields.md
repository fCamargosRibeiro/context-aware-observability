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

- [x] CA-19: com o starter habilitado, `mdc-key` efetiva (padrão omitido ou configurada) em `correlation.fields`, com a mesma grafia, com caixa diferente ou com espaços em volta num valor indexado, faz a inicialização falhar, com a mensagem nomeando as duas propriedades. O mesmo vale com `propagation.enabled=false`, sem o Micrometer, sem o `spring-boot-restclient` e com inicialização preguiçosa. Com `mdc-key` só em `remote-fields`, ou com um campo alheio, o contexto inicia. Com `enabled=false` ou fora de servlet, a colisão não impede a inicialização
- [x] README e `docs/architecture.md` §5 distinguem as duas verificações
- [x] `.\gradlew.bat check` executado com sucesso, sem regressão

## Comments

### Implementação (agente, 2026-12-07)

- **Código:** o bean `contextAwareMdcKeyCollisionCheck` (`SmartInitializingSingleton`) fica em `MdcAutoConfiguration`, com as condições que ela já tinha: starter habilitado e aplicação web servlet. Ele não depende de `propagation.enabled`, do Micrometer nem do `spring-boot-restclient`.
  - Lê `management.tracing.baggage.correlation.fields` pelo `Binder`.
  - Compara com `strip().equalsIgnoreCase` com a `mdc-key` efetiva.
  - A mensagem nomeia `context-aware.correlation.mdc-key` e `management.tracing.baggage.correlation.fields`.
- **Teste:** `MdcKeyCollisionStartupComponentTest`, com `WebApplicationContextRunner` e `FilteredClassLoader`, no mesmo seam do ticket 07. São 17 execuções:
  - padrão omitido e chave configurada (`fluxoId`), com a mesma grafia e com caixa diferente, com a propagação ligada e desligada;
  - valor indexado com espaços em volta;
  - inicialização preguiçosa;
  - sem o Micrometer Tracing e sem o `spring-boot-restclient`;
  - casos em que o contexto sobe: `mdc-key` só em `remote-fields`, campo alheio (`correlationIdOrigin`), `enabled=false` e aplicação fora de servlet.
- **Vermelho antes do verde:**
  - a falha básica, antes de existir a verificação;
  - caixa diferente, antes do `equalsIgnoreCase`;
  - espaços em volta, antes do `strip()`.
- **Mutações:** os casos que passaram de primeira foram provados por mutação, com o arquivo restaurado depois de cada uma:
  - `InitializingBean` no lugar de `SmartInitializingSingleton` derruba só o caso preguiçoso;
  - `@ConditionalOnClass` do Micrometer no bean derruba só o caso sem Micrometer;
  - `@ConditionalOnClass` do `RestClientCustomizer` no bean derruba só o caso sem `spring-boot-restclient`;
  - ler `remote-fields` no lugar de `correlation.fields` derruba o caso "só em `remote-fields`", entre outros;
  - qualquer campo colidir derruba só o caso do campo alheio;
  - sem a condição de starter habilitado, derruba só o caso `enabled=false`;
  - sem a condição de servlet, derruba só o caso fora de servlet.
- **Documentação:**
  - README: a seção "Colisão com o baggage" passou a se chamar "Colisão do header com o baggage", e há uma nova seção "Chave do MDC em `correlation.fields`", com a mensagem real.
  - README: "Desligar só a propagação", a linha de `propagation.enabled` na tabela e a lista de validação distinguem as duas verificações.
  - `docs/architecture.md` §5: o parágrafo de configuração ganhou a nova verificação.
  - O Javadoc de `ContextAwareProperties.Propagation`, que é a descrição de `propagation.enabled` na metadata da IDE, também foi ajustado, porque dizia só "a verificação de colisão com o baggage".
- **Execução real:** `gradlew :samples:payment-service:run --args="--context-aware.propagation.enabled=false --management.tracing.baggage.correlation.fields=correlationId"` não subiu, com a mensagem reproduzida no README.

**Verificação:** `.\gradlew.bat check --rerun-tasks` → `BUILD SUCCESSFUL in 16s`, 216 testes, 0 falhas, 0 erros, 0 ignorados.

### Correções da revisão (`/code-review` sobre as alterações não commitadas, 2026-12-07)

- **Corrigido:** novo caso `givenConfiguredMdcKeyAndDefaultKeyInCorrelationFields_whenContextStarts_thenItStarts`. Com `mdc-key=fluxoId` e `correlation.fields=correlationId`, o contexto sobe: só a chave efetiva decide. Mutação (o predicado também recusa `correlationId`): falhou só o caso novo; código restaurado.
- **Sem mudança:** a verificação recusa a inicialização mesmo com `management.tracing.baggage.correlation.enabled=false`, `baggage.enabled=false` ou `tracing.enabled=false`, quando o Micrometer não gravaria no MDC. O RF-11 e o RF-06 dizem "constar em", e a decisão da revisão da spec vale aqui também: uma propriedade em conflito é um erro latente, que passa a valer no dia em que a chave for religada. A verificação do header (ticket 07) segue o mesmo critério.

Comando: `.\gradlew.bat check --rerun-tasks`. Resultado: `BUILD SUCCESSFUL in 15s`, 217 testes, 0 falhas, 0 erros, 0 ignorados.
