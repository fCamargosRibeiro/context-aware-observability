# 03: Escopos aninhados pelo `api` do core

**Spec:** SPEC-001 · **CAs:** CA-17, CA-18, CA-26 · **RF/RNF:** RF-07, RF-09, RF-10 · **ADR:** ADR-0001, ADR-0010

**What to build:** Um desenvolvedor abre, pelo `api` do core, um escopo de contexto aninhado dentro do escopo da requisição. Ao fechá-lo, inclusive quando o código dentro dele lança exceção (try-with-resources), o contexto externo é restaurado. Ao fechar o escopo externo, volta o contexto anterior a ele. Um fechamento fora do uso correto não restaura um contexto antigo: fechar de novo não tem efeito, fechar um escopo com internos ainda abertos encerra também os internos, e fechar em outra thread lança `IllegalStateException` (achado 1 da revisão de 2026-12-03). Na borda HTTP, os eventos de log acompanham o escopo ativo: o adaptador `mdc` projeta o ID do escopo aninhado enquanto ele está aberto e restaura o anterior ao fechar. O core continua sem SLF4J.

**Blocked by:** 02 (Confiança em IDs recebidos e diagnóstico de rejeição). A parte HTTP do CA-17 envia `X-Correlation-Id: A` com a confiança ligada.

**Status:** ready-for-agent

- [x] CA-17 (seam 2): com um escopo externo `A`, abrir e fechar um aninhado `B` gera as leituras `A → B → A`. Fechar o externo restaura o contexto anterior a `A`
- [x] CA-17 (seam 1): com confiança ligada e `X-Correlation-Id: A`, o endpoint emite um evento antes, dentro e depois do escopo aninhado `B`, e o `ListAppender` captura `correlationId` na sequência `A → B → A`
- [x] CA-18: exceção dentro de um escopo (try-with-resources) restaura o contexto anterior
- [x] CA-26 (seam 2): com `A`, `B` aninhado e `C` aninhado em `B`: fechar `B` duas vezes não altera o contexto na segunda vez; fechar `B` com `C` aberto volta a `A`, e o fechamento posterior de `C` não altera nada; fechar um escopo em outra thread lança `IllegalStateException` sem alterar o contexto de nenhuma das threads
- [x] O ArchUnit (CA-21) continua verde: o core sem SLF4J
- [x] `.\gradlew.bat check` executado com sucesso, sem regressão

## Evidências

**Implementado em 2026-12-05 com a skill `tdd`, nos seams combinados. Aguarda revisão independente e aceite do mantenedor.**

| CA | Teste | Ciclo |
|---|---|---|
| CA-17 (seam 2) | `ExecutionContextTest.givenOuterScopeA_whenNestedScopeBIsOpenedAndClosed_…` | Sem RED: o armazenamento do ticket 01 já restaurava o anterior no aninhamento correto |
| CA-18 | `ExecutionContextTest.givenOpenScope_whenCodeInsideThrows_…` | Sem RED: try-with-resources já restaurava |
| CA-26 | `givenClosedScope_whenClosedAgain_…`, `givenNestedScopesABC_whenBIsClosedWithCOpen_…`, `givenScopeOpenedOnThisThread_whenClosedOnAnotherThread_…` | RED nos 3 (`D` virou `A`; fechar `C` reativou `B`; nenhuma exceção em outra thread), mais um vazamento colateral para o teste seguinte na mesma thread → GREEN com a pilha de escopos por thread (ADR-0010) |
| CA-17 (seam 1) | `GivenTrustInboundEnabled.whenEndpointOpensNestedScopeB_…` (endpoint `/probe/nested`) | RED (`A, A, A`) → GREEN (`A, B, A`) com o listener de ativação e o componente `mdc` |
| RF-07 / ADR-0010 (contrato do listener) | `ExecutionContextTest.givenListenerOnOuterScope_whenNestedScopeIsLeftOpenAndOuterCloses_…` | Sem RED (escrito depois do GREEN do CA-17); verificado com mutação temporária (desempilhar sem rodar as restaurações): falhou; código restaurado |

**Decisões de implementação (desenho aprovado em 2026-12-05):**

- `api` do core: `ContextActivationListener` (`Runnable onActivation(ExecutionContext)`) e `ExecutionContext.open(listener)`. O listener fica preso ao escopo onde é registrado e vale para os escopos abertos dentro dele na mesma thread, em vez de um registro global: na suíte de testes, vários contextos Spring ficam vivos ao mesmo tempo, e um registro global faria os listeners de todos atuarem em toda requisição.
- As restaurações rodam na ordem inversa das ativações, inclusive quando um fechamento desempilha escopos internos esquecidos abertos.
- Componente `mdc` (starter): `MdcProjection` (package-private) implementa o listener; `MdcAutoConfiguration` o expõe como bean do tipo do `api` do core. O filtro recebe o bean pelo nome (`@Qualifier("contextAwareMdcProjection")`, desde 2026-12-05; antes, pelo tipo) e a auto-configuração do Web MVC usa `afterName`, sem dependência de classe para o `mdc` (regra de arquitetura verde).
- O filtro deixou de manipular o MDC diretamente.
- `docs/architecture.md` §4: linhas `context` e `mdc` atualizadas.

Comando: `.\gradlew.bat check --rerun-tasks`. Resultado: `BUILD SUCCESSFUL in 7s`, 47 testes, 0 falhas, 0 erros.

### Correções após a revisão de 2026-12-05

| Item | Mudança | Teste e ciclo |
|---|---|---|
| 1 (listener falha na ativação) | `ContextStorage.activate`: se um listener lança exceção, as ativações já feitas são desfeitas, o topo volta ao escopo anterior e a exceção do listener sobe (uma falha ao desfazer fica como suprimida) | `ExecutionContextTest.givenListenerThatFailsOnActivation_…` (seam 2): RED (contexto atual `B` em vez de `A`: escopo preso na thread) → GREEN |
| 2 (restauração falha) | `Frame.pop`: cada restauração roda isolada, o topo volta ao pai num `finally`; a primeira falha sobe e as seguintes ficam como suprimidas | `givenRestorationThatFails_whenNestedScopeCloses_…` (seam 2): RED (a outra restauração não rodou) → GREEN |
| 3 (NPE no `close()`) | `close()` desempilha até o próprio escopo mesmo que um interno falhe e lança a primeira falha no fim; se o escopo já não está na pilha, só o marca como fechado | `givenRestorationThatFailsInNestedScope_whenOuterClosesWithNestedOpen_…` (seam 2): RED (o fechamento parou em `B`) → GREEN. O caso "fora da pilha" não é alcançável pelo `api` depois dos itens 1 e 2; a proteção é defensiva |
| 4 (`ContextActivationListener` da aplicação) | `WebMvcCorrelationAutoConfiguration` injeta a projeção por `@Qualifier("contextAwareMdcProjection")`; um tipo interno não foi usado porque o `mdc` não tem `api` e o ArchUnit proíbe o acesso | `CorrelationIdComponentTest.GivenApplicationDeclaresItsOwnActivationListener` (seam 1): RED (`NoUniqueBeanDefinitionException ... found 2: applicationListener,contextAwareMdcProjection`) → GREEN |

Os três testes do seam 2 rodaram em RED um de cada vez, para que o estado deixado na thread por um não contaminasse os outros.

**Limitação mantida:** se a aplicação excluir `MdcAutoConfiguration`, a inicialização falha por falta do bean `contextAwareMdcProjection`. O RF-07 exige a projeção, e falhar na inicialização é mais claro que rodar sem MDC.

**Não corrigido (de acordo com a spec):** item 5, o MDC só acompanha escopos abertos dentro do filtro. O RF-07 limita a projeção ao processamento síncrono da requisição.

Comando: `.\gradlew.bat check --rerun-tasks`. Resultado: `BUILD SUCCESSFUL in 7s`, 51 testes, 0 falhas, 0 erros (os 47 anteriores mais os 4 novos).

## Comments
