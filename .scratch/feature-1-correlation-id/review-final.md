# Revisão final da Feature 1 (SPEC-001)

**Data:** 2026-12-06 · **Base:** `main` em `85653f3`, mais a atualização dos tickets desta revisão · **Revisor:** agente, a pedido do mantenedor

**Verificação:** `.\gradlew.bat check --rerun-tasks` → `BUILD SUCCESSFUL in 14s`, 141 testes, 0 falhas, 0 erros, 0 ignorados (core, starter e `samples/payment-service`).

## Conclusão

Os 26 critérios de aceite têm teste no seam definido pela spec, e os 13 RFs e 7 RNFs estão atendidos. Não há conflito aberto entre spec, ADRs e código. Os 7 tickets estão implementados, revisados e commitados. Os achados abaixo são menores e não bloqueiam o encerramento da SPEC-001.

## Critérios de aceite

| CA | Seam | Teste | Ticket |
|---|---|---|---|
| CA-01 | 1 | `CorrelationIdComponentTest` (CA-01) | 01 |
| CA-02 | 1 | `CorrelationIdComponentTest` (CA-02) | 02 |
| CA-03 | 1 e 2 | `CorrelationIdComponentTest` (CA-03, seam 1); `CorrelationIdResolverTest` (CA-03, seam 2) | 02 |
| CA-04 | 2 | `CorrelationIdResolverTest` (CA-04) | 02 |
| CA-05 | 1 | `CorrelationIdComponentTest` (CA-05); também no seam 2 em `CorrelationIdResolverTest` | 02 |
| CA-06 | 1 | `CorrelationIdComponentTest` (CA-06, linhas separadas e linha única com vírgula); também no seam 2 | 02 |
| CA-07 | 1 | `CorrelationIdComponentTest` (CA-07, propriedade omitida e `false`); também no seam 2 | 01 e 02 |
| CA-08 | 1 | `CorrelationIsolationComponentTest` (exceção tratada e não tratada) | 04 |
| CA-09 | 1 (servidor embarcado) | `SecurityRejectionComponentTest` (401 e 403) | 06 |
| CA-10 | 1 | `CorrelationIdComponentTest` (CA-10) | 01 |
| CA-11 | 1 | `ApplicationResponseHeaderComponentTest` | 06 |
| CA-12 | 1 | `CustomCorrelationNamesComponentTest` | 05 |
| CA-13 | 1 (servidor embarcado) | `StarterDisabledComponentTest` | 05 |
| CA-14 | 1 | `CorrelationIsolationComponentTest` (reuso de thread e valor preexistente) | 04 |
| CA-15 | 1 | `CorrelationIsolationComponentTest.GivenConcurrentRequests` | 04 |
| CA-16 | 1 | `TracingCoexistenceComponentTest` (com e sem a observação do Security) | 06 |
| CA-17 | 1 e 2 | `CorrelationIdComponentTest` (seam 1); `ExecutionContextTest` (seam 2) | 03 |
| CA-18 | 2 | `ExecutionContextTest` (CA-18) | 03 |
| CA-19 | 2 | `ExecutionContextTest.givenOpenScopeWithCorrelationId_…` e `…givenNoOpenScope_…` (marcador `// CA-19` acrescentado nesta revisão) | 01 |
| CA-20 | Inicialização | `StarterStartupComponentTest` (inválidos, desabilitado, omitidas, grafias de `enabled`, aplicação não web) | 05 |
| CA-21 | ArchUnit | `CoreIndependenceTest` (core sem Spring, SLF4J, Servlet, `java.net.http`); `ComponentBoundariesTest` (ciclos e acesso só pelo `api`) | 01 |
| CA-22 | 1 (servidor embarcado) | `CorrelationIdEmbeddedServerComponentTest` (CA-22 e `response.reset()`) | 04 |
| CA-23 | Artefato | `ConfigurationMetadataTest` (lê o JAR) | 05 |
| CA-24 | Exemplo | `PaymentServiceComponentTest` | 07 |
| CA-25 | 1 (servidor embarcado) | `CorrelationIdEmbeddedServerComponentTest` (confiança desligada e ligada) | 04 |
| CA-26 | 2 | `ExecutionContextTest` (fechar de novo, fechar com internos abertos, outra thread) | 03 |

## Requisitos

| Requisito | Atendido por |
|---|---|
| RF-01 escopo por requisição, fechado com exceção | CA-08, CA-14, CA-15, CA-22 |
| RF-02 a RF-06 header único, confiança, ausente/vazio, repetição, rejeição com DEBUG, formato | CA-02 a CA-07, CA-12 |
| RF-07 projeção no MDC só da chave configurada, restauração, sem `MDC.clear()` | CA-01, CA-12, CA-14, CA-16, CA-17 |
| RF-08 header de resposta antes da cadeia; o da aplicação prevalece | CA-09, CA-10, CA-11, CA-22 |
| RF-09 leitura do contexto pelo `api` do core | CA-19 |
| RF-10 escopo `AutoCloseable` com restauração, aninhado e com exceção | CA-17, CA-18, CA-26 |
| RF-11 `enabled=false` sem beans | CA-13, CA-20 |
| RF-12 padrões e validação na inicialização (texto reaprovado em 2026-12-06) | CA-20 |
| RF-13 exemplo e README | CA-24, README |
| RNF-01 core sem Spring, MDC e transporte | CA-21 |
| RNF-02 sem chave de domínio na biblioteca | `grep -rniE "pix\|endToEnd\|transactionId"` em `observability-core/src` e `observability-spring-boot-starter/src`: nenhuma ocorrência |
| RNF-03 Java 25, Boot 4.1.x, Kotlin DSL com Wrapper | toolchain 25 nos 3 módulos, `springBootVersion=4.1.3`, Gradle Wrapper 9.9.2 |
| RNF-04 armazenamento pronto para `ThreadLocalAccessor`, sem `InheritableThreadLocal` | `ContextStorage`: um `ThreadLocal` simples; CA-15 prova o isolamento |
| RNF-05 nenhuma afirmação de overhead sem medição | README e arquitetura sem afirmação de desempenho; o único "overhead" no §1 da arquitetura remete à medição futura |
| RNF-06 nenhum log acima de DEBUG por requisição | único log da biblioteca: `LOG.debug` de rejeição em `CorrelationFilter` |
| RNF-07 metadata para a IDE | CA-23 |

Decisões de implementação da spec conferidas no código: ordem `HIGHEST_PRECEDENCE + 2`, dispatch `REQUEST` e `ERROR` sem `ASYNC`, sequência resolve → abre escopo → projeta → grava header → cadeia → fecha, auto-configuração só em aplicação web servlet, `docs/architecture.md` §4 coerente com os pacotes reais.

## Achados

1. **(menor, corrigido) CA-19 sem marcador.** Os dois testes do CA-19 em `ExecutionContextTest` não tinham o comentário `// CA-19`. Marcadores acrescentados nesta revisão.
2. **(menor, spec, resolvido) Texto desatualizado.** A seção "Questões abertas" falava em "rascunho" e numa aprovação de 2026-11-29, e a linha "Status da spec" não citava a reescrita do CA-16. Atualizadas pelo mantenedor em 2026-12-06, junto com o encerramento da spec (`Status: done`).
3. **(menor, resolvido) Critério do ticket 07.** "Nenhuma chave de domínio fora de `samples/`" confirmado pelo mantenedor em 2026-12-06: a biblioteca é agnóstica de domínio; chaves de domínio entram pela configuração da aplicação (feature 3, ADR-0003) e o Pix só aparece no exemplo (ADR-0006).
4. **(informativo) Async dispatch sem teste.** A spec diz que o filtro não roda de novo no async dispatch. O registro exclui `ASYNC` e o `OncePerRequestFilter` o pula por padrão, mas nenhum teste exercita esse caminho. Não há CA para ele; o MVC assíncrono é a feature 5.

## Pendências fora da Feature 1

- Nota da ADR-0008: a justificativa da rejeição da allowlist se apoiava no baggage (revisar na Feature 2).
- Listener que devolve restauração nula só é detectado no fechamento do escopo.
- Valor inválido de `context-aware.enabled` (ex.: `maybe`) cai no erro genérico de conversão do Spring.
- Projeção no MDC fora de requisições (`@Scheduled`, `CommandLineRunner`): o escopo carrega o ID, mas os logs saem sem `correlationId` (registrado no README).
