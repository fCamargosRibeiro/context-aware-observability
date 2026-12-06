# 02: Confiança em IDs recebidos e diagnóstico de rejeição

**Spec:** SPEC-001 · **CAs:** CA-02, CA-03, CA-04, CA-05, CA-06, CA-07 (variante `false` explícita) · **RF/RNF:** RF-02, RF-03, RF-04, RF-05, RF-06, RNF-06 · **ADR:** ADR-0005

**What to build:** Com `context-aware.correlation.trust-inbound=true`, um serviço interno mantém o Correlation ID recebido no header, quando ele é válido: um único valor que casa integralmente com `[A-Za-z0-9._-]{1,128}`, preservado com a grafia exata. Fora disso:
- header ausente, ou com um único valor vazio ou só com espaços ASCII: gera um UUID sem diagnóstico;
- dois ou mais valores (mesmo iguais ou vazios, em linhas separadas ou numa única linha separada por vírgula), formato inválido, mais de 128 caracteres, caractere de controle, tabulação, CR/LF, espaço interno ou espaços nas pontas do valor recebido pelo resolver (os das pontas do header o contêiner HTTP já remove, RFC 9110): gera um UUID novo e emite **um único** evento DEBUG com o motivo e o novo `correlationId`, **nunca** com o valor recebido.

A quantidade de valores é verificada antes do conteúdo. O `CorrelationIdResolver` do core devolve o ID e o resultado (aceito, gerado por ausência, gerado por rejeição com motivo, gerado por desconfiança).

**Mudança no `api` do core:** `CorrelationIdResolver.resolve` troca a assinatura do ticket 01 (`String resolve(List<String>)`) pelo contrato da spec (§`correlation`): recebe também a configuração de confiança e devolve o ID com o resultado. A troca foi aprovada pelo mantenedor em 2026-12-04 e não exige ADR (exceção à §2 do `CODING_STANDARDS.md`): o `api` ainda não foi publicado, o único chamador é o `CorrelationFilter` do starter e o contrato final já está na spec aprovada (achado 3 da revisão de 2026-12-03).

**Blocked by:** 01 (Tracer bullet: Correlation ID gerado em toda requisição)

**Status:** ready-for-agent

- [x] CA-02: com `X-Correlation-Id: abc-123.X_9` e confiança ligada, os logs e a resposta usam exatamente `abc-123.X_9`
- [x] CA-03: com confiança ligada e valor inválido (` AbC-9 `, 129 caracteres, controle, tab, CR/LF), o resolver retorna um UUID novo e o motivo (seam 2). Na borda HTTP, com espaço interno no lugar de ` AbC-9 `, a resposta e os eventos usam o mesmo UUID novo, há exatamente um DEBUG com o motivo e o novo ID, e o valor rejeitado não aparece em nenhum evento do starter
- [x] CA-04: um valor válido de 128 caracteres é aceito exatamente como recebido (seam 2)
- [x] CA-05: um único valor vazio ou só com espaços ASCII gera um UUID, sem DEBUG de rejeição
- [x] CA-06: dois valores (distintos, iguais ou ambos vazios) geram um UUID novo e um único DEBUG com o motivo de repetição, sem os valores recebidos
- [x] CA-06 (linha única com vírgula, achado 2 da revisão de 2026-12-04): um único valor com vírgula, como `a, b`, é tratado como repetição: UUID novo e um único DEBUG com `REPEATED`, sem os valores recebidos
- [x] CA-07 (variante `false` explícita, pendente do ticket 01): com `trust-inbound=false` explícito, um header válido, inválido ou repetido é ignorado: UUID novo na resposta e nos eventos, sem diagnóstico do starter. O teste `GivenTrustInboundExplicitlyFalse` do ticket 01 passa a valer quando a propriedade for lida, com o CA-02 mostrando que `true` muda o comportamento
- [x] `.\gradlew.bat check` executado com sucesso, sem regressão nos CAs do ticket 01

## Evidências

**Implementado em 2026-12-04 com a skill `tdd`, nos seams combinados (borda HTTP e `api` do core). Aguarda revisão independente e aceite do mantenedor.**

| CA | Teste | Ciclo |
|---|---|---|
| CA-02 | `CorrelationIdComponentTest.GivenTrustInboundEnabled.whenValidCorrelationIdArrives_…` | RED (resposta com UUID em vez de `abc-123.X_9`) → GREEN |
| CA-03 (seam 2) | `CorrelationIdResolverTest.givenTrustInboundAndInvalidValue_…` (8 valores: espaços nas extremidades, espaço interno, não ASCII, barra, 129 caracteres, `\u0001`, tab, CR/LF) | RED nos 8 (resultado `ACCEPTED`) → GREEN |
| CA-03 (seam 1) | `GivenTrustInboundEnabled.whenInvalidCorrelationIdArrives_…` (5 valores com o marcador `FORJADO`) | RED nos 5 (nenhum diagnóstico) → GREEN: um único DEBUG com o motivo e o novo `correlationId`; o marcador não aparece na mensagem nem no MDC. Em 2026-12-04, o valor ` FORJADO-9 ` foi trocado por `FORJADO 9` (espaço interno): um teste descartável no Tomcat embarcado mostrou que o contêiner remove espaços e tabs das pontas do header (` AbC-9 ` chega como `AbC-9` e é aceito), então só o MockMvc entregava aquela entrada (RF-06 ajustado) |
| CA-04 | `CorrelationIdResolverTest.givenTrustInboundAndValidValueWith128Characters_…` | Sem RED: teste de fronteira; o limite `> 128` já vinha do ciclo do CA-03 |
| CA-05 | `GivenTrustInboundEnabled.whenSingleEmptyOrBlankValueArrives_…` (`""` e `"   "`) | RED (DEBUG `INVALID_FORMAT` emitido) → GREEN |
| CA-06 | `GivenTrustInboundEnabled.whenCorrelationHeaderArrivesTwice_…` (distintos, iguais, ambos vazios) | RED nos 3 (nenhum diagnóstico) → GREEN: `REPEATED`, sem os valores recebidos |
| CA-06 (vírgula, seam 1) | `GivenTrustInboundEnabled.whenCorrelationHeaderArrivesAsSingleCommaSeparatedLine_…` (`FORJADO-a, FORJADO-b`) | 2026-12-04: RED (DEBUG `INVALID_FORMAT` em vez de `REPEATED`) → GREEN |
| CA-06 (vírgula, seam 2) | `CorrelationIdResolverTest.givenTrustInboundAndSingleCommaSeparatedValue_…` (distintos com e sem espaço, iguais, ambos vazios `, `, e `abc\u0001, def` para a quantidade antes do conteúdo) | 2026-12-04: RED nos 5 (`INVALID_FORMAT`; `CONTROL_CHARACTER` no último) → GREEN |
| CA-07 (`false` explícito) | `GivenTrustInboundExplicitlyFalse` (do ticket 01) | Passa a valer com a propriedade lida. Verificado com mutação temporária (confiança forçada a `true`): as duas variantes do CA-07, omitida e explícita, falharam nos 6 casos. Código restaurado |

**Decisões de implementação:**

- `CorrelationIdResolver.resolve(List<String>, boolean trustInbound)` devolve `CorrelationIdResolution` (ID, `Outcome` e `Optional<RejectionReason>`), conforme a troca aprovada em 2026-12-04. `Outcome`: `ACCEPTED`, `GENERATED_ABSENT`, `GENERATED_REJECTED`, `GENERATED_UNTRUSTED`. `RejectionReason`: `REPEATED`, `CONTROL_CHARACTER`, `TOO_LONG`, `INVALID_FORMAT`.
- Ordem das verificações com a confiança ligada: quantidade de valores (RF-04; desde 2026-12-04, um valor único com vírgula também conta como repetição), vazio ou só U+0020 (RF-03), caractere de controle (`Character.isISOControl`, inclui tab, CR e LF), tamanho, formato `[A-Za-z0-9._-]`. Um valor com mais de um problema recebe o primeiro motivo dessa ordem.
- O DEBUG sai do logger do `CorrelationFilter` depois da projeção no MDC, com o nome do motivo e sem o valor recebido: `Inbound correlation ID rejected (<MOTIVO>); a new one was generated`.
- Propriedade `context-aware.correlation.trust-inbound`, padrão `false`, em `ContextAwareProperties`.
- `docs/architecture.md` §4: `CorrelationIdResolution` acrescentado ao `api` do `correlation`.

Comando: `.\gradlew.bat check --rerun-tasks`. Resultado: `BUILD SUCCESSFUL in 7s`, 34 testes, 0 falhas, 0 erros (core: 12; starter `test`: 2; starter `testComponent`: 20).

Após os achados 1 e 2 da revisão de 2026-12-04 (RF-06 e vírgula no RF-04): `.\gradlew.bat check --rerun-tasks`, `BUILD SUCCESSFUL in 5s`, 40 testes, 0 falhas, 0 erros.

## Comments
