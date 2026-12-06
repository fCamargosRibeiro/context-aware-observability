# 01: Tracer bullet: Correlation ID gerado em toda requisição

**Spec:** SPEC-001 · **CAs:** CA-01, CA-07, CA-10, CA-19, CA-21 · **RF/RNF:** RF-01, RF-02, RF-07, RF-08, RF-09, RNF-01, RNF-03, RNF-04

**What to build:** Ao adicionar o starter a uma aplicação Spring MVC com a configuração padrão, cada requisição recebe um Correlation ID novo (UUID v4 canônico minúsculo). Esse ID está no contexto de execução, legível pelo `api` do core, aparece em cada evento de log na chave `correlationId` e volta ao cliente no header `X-Correlation-Id`. Com a confiança desligada (padrão), qualquer header recebido é ignorado, sem diagnóstico. Com `return-in-response=false`, a resposta sai sem o header e os logs mantêm o ID.

Esta fatia também cria o esqueleto necessário para ela funcionar de ponta a ponta:
- os módulos `observability-core` e `observability-spring-boot-starter` com Gradle Kotlin DSL e Wrapper, Java 25 e Spring Boot 4.1.x;
- a suíte `test-component` do starter, ligada ao `check`;
- a suíte de arquitetura (ArchUnit).

O `samples/payment-service` não entra aqui (ticket 07).

**Blocked by:** None (can start immediately)

**Status:** ready-for-agent

- [x] CA-01: sem header, o endpoint lê pelo `api` do core um UUID v4 canônico minúsculo; cada evento traz o ID em `correlationId`; a resposta traz o mesmo ID em `X-Correlation-Id`
- [x] CA-07 (parcial, variante omitida): com `trust-inbound` omitido, um header válido, inválido ou repetido é ignorado: UUID novo na resposta e nos eventos, sem diagnóstico do starter. A variante `false` explícita fica para o ticket 02, onde a propriedade passa a existir
- [x] CA-10: com `return-in-response=false`, a resposta não traz o header e os eventos mantêm o `correlationId`
- [x] CA-19: dentro de um escopo, o `api` do core devolve o Correlation ID; fora de qualquer escopo, não devolve nenhum
- [x] CA-21: o ArchUnit garante que o core não depende de `org.springframework..`, `org.slf4j..`, `jakarta.servlet..` nem `java.net.http..`, que não há ciclos entre componentes e que as classes internas só são acessadas pelo próprio componente
- [x] `.\gradlew.bat check` executado com sucesso, com o comando e o resultado registrados abaixo

## Evidências

**Implementado em 2026-12-03 com a skill `tdd`. Aguarda revisão independente e aceite do mantenedor.**

| CA | Teste | Ciclo |
|---|---|---|
| CA-01 | `CorrelationIdComponentTest.givenDefaultConfigurationAndNoCorrelationHeader_…` | RED (header nulo, linha 48) → GREEN |
| CA-07 | `CorrelationIdComponentTest.givenTrustInboundOmitted_…` e `GivenTrustInboundExplicitlyFalse` (3 entradas cada: válida, inválida, repetida) | Sem RED: o comportamento padrão já descarta a entrada; o teste protege o padrão quando o ticket 02 introduzir a confiança. `GivenTrustInboundExplicitlyFalse` ainda não prova a variante `false` explícita: `trust-inbound` não é lido por `ContextAwareProperties`, então o teste roda o mesmo código da variante omitida (achado da revisão de 2026-12-03). Essa variante passa a valer no ticket 02 |
| CA-10 | `CorrelationIdComponentTest.GivenReturnInResponseDisabled` | RED (header presente, linha 102) → GREEN |
| CA-19 | `ExecutionContextTest` (dentro e fora de escopo) | RED (asserção, linha 23) → GREEN; a parte "fora de escopo" passou de primeira |
| CA-21 | `CoreIndependenceTest` (core) e `ComponentBoundariesTest` (starter: ciclos e uso só do `api`) | Sem RED natural; verificado com violações temporárias nas três regras, que falharam como esperado e foram removidas |

Comando: `.\gradlew.bat check --rerun-tasks` (Gradle 9.9.2 no JDK 27 da máquina, compilação e testes no toolchain JDK 25). Resultado: `BUILD SUCCESSFUL in 18s`, 13 testes, 0 falhas, 0 erros (suítes `test` do core e do starter e `testComponent` do starter).

**Desvios e observações para a revisão:**

- A projeção no MDC está dentro do filtro (`integration.webmvc`). O componente `mdc` da tabela do §4 nasce no ticket 03, quando o adaptador passa a acompanhar escopos aninhados (RF-07).
- `ContextAwareProperties` ficou em `autoconfigure.api`, para que o uso pelo filtro respeite a regra "só o `api` entre componentes". Hoje tem só `correlation.return-in-response`; `header`, `mdc-key`, `trust-inbound` e `enabled` entram nos tickets 02 e 05.
- O armazenamento do contexto (`ContextStorage`) é package-private dentro de `context.api`, ao lado de `ExecutionContext`, para não expor o `ThreadLocal`.
- Nome do header e chave do MDC estão fixos (`X-Correlation-Id`, `correlationId`) até o ticket 05.
- **Limitação conhecida (achado 9 da revisão de 2026-12-03):** o BOM do Spring Boot entra no starter como `implementation(platform(...))` e por isso aparece nos metadados de runtime, podendo subir versões do Spring em quem consome o starter. Fica assim enquanto o starter não for publicado, porque a publicação está fora do escopo da spec e o único consumidor previsto (`samples/payment-service`, ticket 07) usa o mesmo Boot 4.1.3. Quando a publicação entrar no escopo, as dependências do Spring devem passar a vir da aplicação (`compileOnly`, com o BOM fora do runtime), sem forçar versões.

### Correções após a revisão de 2026-12-03 (feitas em 2026-12-04)

| Achado | Mudança | Verificação |
|---|---|---|
| 5 e 6 (ArchUnit) | `ComponentBoundariesTest`: a regra de ciclos usa a mesma definição de componente da regra de `api` (`integration.webmvc` e `integration.restclient` são componentes distintos); uma classe direto no pacote base vira o componente `(base)` em vez de quebrar com `StringIndexOutOfBoundsException`; o destino só é aceito se o pacote for exatamente `<base>.<componente>.api` | Cinco classes `Temp*` temporárias no `src/main` do starter (ciclo `webmvc` ↔ `restclient`, classe no pacote base usando uma classe interna, uso de `correlation.api.impl`). Com a regra antiga, a de ciclos passou e a de `api` quebrou com `StringIndexOutOfBoundsException`. Com a nova, as três violações foram reportadas. As classes foram removidas |
| 7 (`getHeaders` nulo) | `CorrelationFilter` trata `getHeaders` nulo como lista vazia | Teste no seam 1 (`CorrelationIdComponentTest.givenContainerThatDeniesAccessToCorrelationHeader_…`, requisição do `MockMvc` que devolve `null` em `getHeaders` para o header de correlação). Com a correção revertida temporariamente: RED com `NullPointerException` em `CorrelationFilter.receivedValues`; restaurada: GREEN. Substitui o `CorrelationFilterTest` unitário, que testava o filtro fora dos seams combinados (decisão do mantenedor em 2026-12-04) |
| 8 (ordem no filtro) | `CorrelationFilter` segue a ordem da spec: resolve, abre o escopo, projeta no MDC, grava o header, segue a cadeia | Sem mudança de comportamento; `check` verde com os 13 testes existentes |
| 10 (diagnóstico do CA-07) | `CapturedLogs.atDebug` captura em DEBUG e restaura o nível; o teste do CA-07 escuta `io.github.fcamargosribeiro.observability` inteiro, excluindo `componenttest` | Dois DEBUGs temporários no filtro (logger `observability.mdc` e logger do próprio filtro). Com o teste antigo, `testComponent` passou; com o novo, os seis casos do CA-07 falharam apontando os dois loggers. As linhas foram removidas |

Os demais achados foram para outros tickets ou registros: 1 → CA-26 no ticket 03 e ADR-0010; 2 → CA-25 no ticket 04; 3 → nota no ticket 02; 4 → variante `false` explícita do CA-07 no ticket 02; 9 → limitação conhecida acima.

Comando: `.\gradlew.bat check --rerun-tasks`. Resultado: `BUILD SUCCESSFUL in 6s`, 14 testes, 0 falhas, 0 erros (os 13 anteriores mais o caso do `getHeaders` nulo no seam 1). Spec reaprovada em 2026-12-04 com os CAs 25 e 26; ADRs 0009 e 0010 aceitos.

## Comments
