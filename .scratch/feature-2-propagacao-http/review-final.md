# Revisão final da Feature 2 (SPEC-002)

**Data:** 2026-12-07 · **Base:** `main` em `03f35da`, mais as alterações desta revisão · **Revisor:** agente, a pedido do mantenedor

**Verificação:** `.\gradlew.bat check --rerun-tasks` → `BUILD SUCCESSFUL in 18s`, 217 testes, 0 falhas, 0 erros, 0 ignorados (core, starter e `samples/payment-service`, que sobe também o `account-service`).

## Conclusão

Cada um dos 19 critérios de aceite tem teste no seam definido pela spec, e os 11 RFs e 6 RNFs estão atendidos. Não há conflito aberto entre spec, ADRs e código. Os 9 tickets de implementação (03 a 11) estão implementados, revisados e commitados; os spikes 01 e 02 já estavam resolvidos. Os achados abaixo são menores e não bloqueiam o encerramento da SPEC-002.

## Critérios de aceite

Os testes do seam 1 ficam em `RestClientPropagationComponentTest`.

| CA | Seam | Teste | Ticket |
|---|---|---|---|
| CA-01 | 1 | CA-01 | 03 |
| CA-02 | 1 | `GivenTrustInboundEnabled`: o header explícito com as duas caixas (RF-04) e o header explícito vazio. Os logs trazem `A`, `A`, `A`, e a leitura pela API do core devolve `A` | 04 |
| CA-03 | 1 | `GivenTrustInboundEnabled`, com e sem exceção dentro do escopo aninhado | 04 |
| CA-04 | 1 | CA-04: chamada numa thread própria, com `traceparent` e sem evento da biblioteca em DEBUG; depois, `job-1` dentro do escopo | 05 |
| CA-05 | 1 | `GivenOutboundCallAfterTheCorrelationFilterInsideTheHttpSpan`, com o `ObservationProbeConfiguration` | 05 |
| CA-06 | 1 | `GivenCustomCorrelationHeader` | 06 |
| CA-07 | 1 | `GivenIndependentBaggageFieldConfiguredByTheApplication`, incluindo as chaves do `baggage` W3C sem o ID (RF-05) | 06 |
| CA-08 | 1 | `GivenTracingDisabled`, com os cenários dos CAs 01, 04 e 02 | 06 |
| CA-09 | 1 | CA-09 | 06 |
| CA-10 | 1 | `GivenConcurrentRequests`, com barreira e timeout | 04 |
| CA-11 | Inicialização | `RestClientPropagationStartupComponentTest`: colisões, inicialização preguiçosa, espaços em volta, campos alheios | 07 |
| CA-12 | Inicialização e 1 | `RestClientPropagationStartupComponentTest`, com a propagação desligada e as grafias de `enabled=false`; `GivenPropagationDisabled` no seam 1 | 08 |
| CA-13 | Inicialização | `RestClientPropagationStartupComponentTest`: sem Micrometer, com e sem colisão; sem `spring-boot-restclient`; fora de servlet | 07 |
| CA-14 | Artefato | `ConfigurationMetadataTest` (seis propriedades) | 08 |
| CA-15 | ArchUnit | `ComponentBoundariesTest` e `CoreIndependenceTest`, sem regra nova (marcador `CA-15 da SPEC-002` acrescentado nesta revisão) | 03 |
| CA-16 | Exemplo | `PaymentServiceComponentTest` | 09 |
| CA-17 | 1 | `GivenTrustInboundEnabled`, com `set` e com `add` | 04 |
| CA-18 | Core e 1 | `ExecutionContextTest`: inválidos, vazios, nulo e válidos até 128 caracteres; no seam 1, o escopo com CR/LF, sem nenhuma chamada recebida | 10 |
| CA-19 | Inicialização | `MdcKeyCollisionStartupComponentTest` | 11 |

## Requisitos

| Requisito | Atendido por |
|---|---|
| RF-01: um interceptor por builder auto-configurado, com as condições | CA-01 e CA-17 (exatamente um valor por chamada), CA-08, CA-12, CA-13 |
| RF-02: regra do ADR-0009 | CA-01 a CA-05, CA-08, CA-09, CA-17 |
| RF-03: contexto lido a cada chamada | CA-03, CA-05, CA-10 |
| RF-04: nome do header configurado; detecção sem distinguir caixa | CA-01, CA-02 (as duas caixas), CA-06 |
| RF-05: nada no baggage | CA-07 (chaves do `baggage` recebido), CA-09 |
| RF-06: colisão do header, sem classes do Micrometer | CA-11, CA-13 |
| RF-07: `propagation.enabled` | CA-12; CA-19 com a propagação desligada (a verificação do RF-11 continua) |
| RF-08: o interceptor não registra logs | CA-04 e CA-08 (nenhum evento da biblioteca em DEBUG); não há `Logger` em `integration.restclient` |
| RF-09: exemplos e README | CA-16; README conferido numa execução real nesta revisão (ver abaixo) |
| RF-10: validação em `withCorrelationId` | CA-18 |
| RF-11: `mdc-key` em `correlation.fields` | CA-19 |
| RNF-01: core sem Spring, MDC ou transporte; única mudança no core é o RF-10 | CA-15; `CorrelationIdFormat` em `correlation.api`, sem dependência nova |
| RNF-02: sem chave de domínio na biblioteca | `grep -rniE "pix\|endToEnd\|transactionId\|account"` no código Java de `observability-core/src` e `observability-spring-boot-starter/src`, fora da aplicação de teste: nenhuma ocorrência |
| RNF-03: Java 25, Boot 4.1.x, nenhuma dependência de runtime nova | `spring-boot-restclient` como `compileOnly` no starter; sem `implementation` novo |
| RNF-04: nenhum log acima de DEBUG por chamada | o único log da biblioteca continua sendo o `LOG.debug` de rejeição em `CorrelationFilter` |
| RNF-05: metadata da nova propriedade | CA-14 |
| RNF-06: nenhuma afirmação de overhead | README e arquitetura sem afirmação de desempenho; o único "overhead" no §1 da arquitetura remete à medição futura |

## Decisões de implementação conferidas no código

- **`integration.restclient`:**
  - customizador mais interceptor, com as condições `StarterEnabled`, `PropagationEnabled`, servlet e `RestClientCustomizer`;
  - verificação de colisão por `Binder`, num `SmartInitializingSingleton`.
- **`mdc`:** a verificação do RF-11 fica num `SmartInitializingSingleton`, condicionada só ao starter habilitado e a servlet.
- **`propagation` (core):** não foi criado; o §4 da arquitetura o registra para a feature 3.
- **`autoconfigure`:** grupo `propagation.enabled` no record de propriedades.
- **Exemplos:** dependências como na spec, sem exporter, e só o `payment-service` declara `spring-boot-starter-restclient`.
- **`docs/architecture.md`:** §4 e §5 atualizados; o §3 já previa o `account-service`.
- **ADRs:** 0001 a 0010 com `status: accepted`.

## Verificações desta revisão

- **Fronteira do novo componente (CA-15):** as regras ArchUnit são genéricas, então provei que alcançam `integration.restclient`.
  - Mutação temporária: o interceptor passou a referenciar `mdc.MdcAutoConfiguration`, que fica fora do `api`.
  - Resultado: `ComponentBoundariesTest > componentsOnlyUseTheApiOfOtherComponents FAILED`. O arquivo foi restaurado.
- **README contra execução real:** os dois exemplos rodaram com `gradlew :samples:<serviço>:run`, cada um num processo, e as chamadas do README foram refeitas.
  - Sem header: resposta 200 com `X-Correlation-Id`, e as linhas "Pix payment queried" e "Account queried" com o mesmo `correlationId` e o mesmo `traceId`.
  - Borda com `pedido-123`: o ID é descartado e um UUID novo vai para os dois serviços.
  - `account-service` direto com `pedido-123`: o ID é preservado.
  - `account-service` direto com `pedido 123`: o ID é trocado por um UUID.
  - Os valores mudam a cada execução; o comportamento é o descrito no README. Os processos foram encerrados.

## Achados

1. **(menor, corrigido) CA-15 sem marcador.** `ComponentBoundariesTest` e `CoreIndependenceTest` citavam só o CA-21 da SPEC-001. Os marcadores `CA-15 da SPEC-002` foram acrescentados nesta revisão, e a cobertura foi provada pela mutação acima.
2. **(informativo) CA-08, variante vazia.** O CA-08 repete os cenários principais dos CAs 01, 02 e 04 sem tracing, mas não a variante do CA-02 com o header explícito vazio. O interceptor não depende do tracer, e a variante é coberta com tracing.
3. **(informativo) Header explícito "em branco".** "Casos de erro" fala em valor "vazio ou em branco", e o teste usa só `""`, que é o que o CA-02 pede. O interceptor trata qualquer valor presente como explícito, sem olhar o conteúdo.
4. **(informativo) Limite do teste do CA-16.** Os dois serviços dividem o Logback na JVM do teste, então o teste não verifica o formato de log de cada exemplo separadamente. A execução real, com processos separados, mostra os dois formatos corretos.
5. **(informativo) §4 da arquitetura.** A linha do componente `mdc` não menciona a verificação do RF-11, que está descrita no §5. A spec só exige no §4 a decisão sobre `propagation`.
6. **(informativo) Windows.** O script `bin\<serviço>.bat` gerado pelo `installDist` falha com "A linha de entrada é muito longa", porque o classpath passa do limite do `cmd`. O README usa `gradlew run`.

## Pendências fora da Feature 2

- **Feature 3:**
  - o componente `propagation`, com `FieldPolicy` e allowlist de destinos;
  - a reavaliação das justificativas rejeitadas no ADR-0008.
- **Feature 5:** propagação entre threads.
- **Herdadas da SPEC-001, ainda abertas:**
  - um listener que devolve restauração nula só é detectado no fechamento do escopo;
  - um valor inválido de `context-aware.enabled` cai no erro genérico de conversão do Spring;
  - fora de requisições, a projeção no MDC não acontece, mas a propagação de um escopo manual funciona (CA-04).
- **Encerramento da spec:** a linha `Status: done` no topo da SPEC-002 fica com o mantenedor, como na Feature 1.

## Conferência da revisão (2026-12-07, segunda sessão)

Esta revisão já estava no disco, sem commit, quando o mantenedor pediu a revisão final. Nesta sessão, conferi o que ela afirma.

**Confirmado:**
- **Contagens:** a spec tem 19 CAs, 11 RFs e 6 RNFs.
- **Tickets:** os tickets 03 a 11 estão com `Status: done` e sem critério aberto. Os spikes 01 e 02 estão `resolved`.
- **RNF-02:** o `grep -rniE "pix|endToEnd|transactionId|account"` no Java de `observability-core/src` e `observability-spring-boot-starter/src/main` não encontrou nada.
- **RF-08 e RNF-04:** não há `Logger` em `integration.restclient`. O único log da biblioteca é o `LOG.debug` de `CorrelationFilter`.
- **RNF-03:** o `spring-boot-restclient` é `compileOnly`, e não há dependência de runtime nova.
- **CA-12:** as grafias `false`, `FALSE`, `0`, `no` e `off` estão testadas na auto-configuração da propagação, como pedia a nota da revisão do ticket 07.
- **CA-15:** repeti a mutação. Com o interceptor referenciando `mdc.MdcAutoConfiguration`, `ComponentBoundariesTest > componentsOnlyUseTheApiOfOtherComponents` falhou. O arquivo foi restaurado.
- **Verificação:** `.\gradlew.bat check --rerun-tasks` → `BUILD SUCCESSFUL in 14s`, 217 testes, 0 falhas, 0 erros, 0 ignorados.

**Não refeito nesta sessão:** a execução real dos exemplos descrita em "Verificações desta revisão".

**Achados novos:**

7. **(médio, anterior à Feature 2) A metadata perde as descrições numa compilação incremental.**
   - **Reprodução:** alterar só uma classe do starter que não seja `ContextAwareProperties` (aqui, `CorrelationPropagationInterceptor`, editado e depois restaurado) e rodar `.\gradlew.bat :observability-spring-boot-starter:test`.
   - **Resultado:** `ConfigurationMetadataTest` falha com `[description of context-aware.enabled] Expecting not blank but was: null`. Falhou duas vezes, inclusive depois da restauração, que também é uma recompilação incremental. Com `--rerun-tasks` (compilação completa), passa.
   - **Consequência:** o comando padrão do `AGENTS.md` (`.\gradlew.bat check`, sem `--rerun-tasks`) pode falhar depois de uma edição comum. Além disso, um JAR gerado por compilação incremental pode sair sem as descrições na metadata (RNF-05).
   - **Causa:** não investiguei. A hipótese é que o processamento incremental do `spring-boot-configuration-processor` regera o JSON sem o Javadoc de `ContextAwareProperties`.
   - **Decisão do mantenedor:** investigar e corrigir num ticket próprio.
   - **Corrigido no [ticket 12](issues/12-metadata-sem-descricoes-na-compilacao-incremental.md).** A causa é o processador `aggregating`, que recebe as classes inalteradas sem Javadoc. A correção desliga a compilação incremental só no starter.
8. **(informativo) Linha `Approved:` e alterações da spec.** A SPEC-002 foi alterada duas vezes depois de `Approved: 2026-12-06`, as duas com autorização do mantenedor e registradas em "Status da spec" (RF-10 e RF-11). A linha `Approved:` e o encerramento (`Status: done`) ficam com o mantenedor.

## Conferência final (2026-12-07, `main` em `50a4d82`)

- **Ticket 12:**
  - Antes da edição, a metadata compilada tinha 6 descrições.
  - Acrescentei um comentário a `CorrelationPropagationInterceptor` e rodei `.\gradlew.bat :observability-spring-boot-starter:test`: `BUILD SUCCESSFUL`, e a metadata continuou com 6 descrições. A classe foi restaurada.
  - O ticket passou para `Status: done`.
- **`check` na forma do `AGENTS.md`:**
  - `.\gradlew.bat check` → `BUILD SUCCESSFUL`.
  - `.\gradlew.bat check --rerun-tasks` → `BUILD SUCCESSFUL in 16s`, 217 testes, 0 falhas, 0 erros, 0 ignorados.
- **Execução real dos exemplos**, refeita com `gradlew :samples:<serviço>:run`:
  - sem header: 200, e as linhas "Pix payment queried" e "Account queried" com o mesmo `correlationId`, igual ao header da resposta, e o mesmo `traceId`;
  - borda com `pedido-123`: um UUID novo, o mesmo nos dois serviços;
  - `account-service` com `pedido-123`: o ID é preservado;
  - `account-service` com `pedido 123`: o ID é trocado por um UUID.
- **Falhas de inicialização do README**, reproduzidas com a mesma mensagem documentada:
  - header de correlação em `remote-fields`;
  - `mdc-key` em `correlation.fields`, com a propagação desligada.

  Os processos foram encerrados, e as portas 8080 e 8081 ficaram livres.

Nada novo a corrigir. A SPEC-002 está pronta para o encerramento pelo mantenedor.
