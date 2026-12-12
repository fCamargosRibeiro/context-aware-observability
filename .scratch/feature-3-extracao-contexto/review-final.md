# Revisão final da Feature 3, primeira parte (SPEC-003)

**Data:** 2026-12-12 · **Base:** `main` em `eda2ea3`, mais as alterações desta revisão · **Revisor:** agente, a pedido do mantenedor

**Verificação:**
- `.\gradlew.bat check` → `BUILD SUCCESSFUL in 2s`.
- `.\gradlew.bat check --rerun-tasks` → `BUILD SUCCESSFUL in 18s`, 408 testes, 0 falhas, 0 erros, 0 ignorados. A contagem cobre core, starter e `samples/payment-service`, que sobe também o `account-service`.

## Conclusão

Cada um dos 22 critérios de aceite tem teste no seam definido pela spec. Os 16 RFs e os 6 RNFs estão atendidos.

Há um conflito entre spec e código, já resolvido: o RNF-02, achado no ticket 08 e corrigido com a aprovação do mantenedor. Fora ele, não há conflito aberto entre spec, ADRs e código.

Os 8 tickets estão implementados, revisados e commitados. Os achados abaixo são menores e não bloqueiam o encerramento da SPEC-003.

## Critérios de aceite

| CA | Seam | Teste | Ticket |
|---|---|---|---|
| CA-01 | 2 | `FieldProtectorTest`: as quatro políticas, os limites de 7 e 8 caracteres de `MASK`, os códigos de referência com duas chaves | 01 |
| CA-02 | 2 | `FieldProtectorTest`: inválidos de `ALLOW`/`MASK` e de `HMAC`, `HMAC` com espaço, `@` e 256 caracteres, vazio e só espaços | 01 |
| CA-03 | 2 | `FieldProtectorTest.givenSecurityApi_whenProtectedValueIsInspected_...` | 01 |
| CA-04 | 2 | `ExecutionContextTest`: os quatro testes marcados `CA-04 da SPEC-003` | 02 |
| CA-05 | 2 | `ContextFieldReaderTest` | 06 |
| CA-06 | 1 | `HeaderFieldComponentTest` | 03 |
| CA-07 | 1 | `BodyFieldComponentTest.givenBodyAndHeaderFields_...` | 06 |
| CA-08 | 1 | `HeaderFieldValidationComponentTest` (header) e `BodyFieldComponentTest.givenInvalidBodyFieldsAndANullOne_...` (body) | 05 e 06 |
| CA-09 | 1 | `BodyFieldComponentTest.givenComponentsThatCannotBeRead_...` | 06 |
| CA-10 | 1 | `ContextFieldsIsolationComponentTest` (MockMvc) e `ContextFieldsThreadReuseComponentTest` (contêiner real, 1 thread, despachos `ERROR` e `ASYNC`) | 07 |
| CA-11 | 1 | `ContextFieldsIsolationComponentTest.GivenConcurrentRequests`, com barreira e timeout | 07 |
| CA-12 | 1 (servidor embarcado) | `ContextFieldsEmbeddedServerComponentTest` | 07 |
| CA-13 | 1 | `ContextFieldsIsolationComponentTest.givenNestedScopeWithEmptyContext_...` | 07 |
| CA-14 | Inicialização | `ContextFieldsStartupComponentTest`: forma inválida, política desconhecida, entrada vazia, inicialização preguiçosa, dois campos no mesmo header | 04 |
| CA-15 | Inicialização | `ContextFieldsStartupComponentTest`: colisões, inclusive com `DROP` e sem o Micrometer Tracing | 04 |
| CA-16 | Inicialização | `ContextFieldsStartupComponentTest`: chave ausente, inválida, curta, vazia, com espaços; `toString` sem a chave | 04 |
| CA-17 | Inicialização | `ContextFieldsStartupComponentTest`: starter desligado nas grafias do binder, fora de servlet, sem Spring MVC | 04 e 06 |
| CA-18 | 1 | `HeaderFieldEnvironmentOverrideComponentTest` | 05 |
| CA-19 | 1 | `HeaderFieldComponentTest` e `BodyFieldComponentTest.givenBodyField_whenEndpointCallsThroughAutoConfiguredBuilder_...` | 03 e 06 |
| CA-20 | Artefato | `ConfigurationMetadataTest` | 03 |
| CA-21 | ArchUnit | `CoreIndependenceTest` e `ComponentBoundariesTest`, sem regra nova, com marcador `CA-21 da SPEC-003` e provados por mutação | 08 |
| CA-22 | Exemplo | `PaymentServiceComponentTest.givenSampleFieldConfiguration_whenReadmePostIsMade_...` | 08 |

## Requisitos

| Requisito | Atendido por |
|---|---|
| RF-01: registro de campos, duas fontes, campo não declarado fora | CA-06, CA-07, CA-09, CA-14 (dois campos no mesmo header), CA-18 |
| RF-02: nome em kebab-case, sem prefixo nem conversão | CA-04, CA-14, CA-18 |
| RF-03: validação do valor antes da política | CA-02, CA-08 |
| RF-04: as quatro políticas | CA-01, CA-07 |
| RF-05: só `ProtectedValue` no contexto | CA-03, CA-04, CA-07 (nenhum evento com o valor original) |
| RF-06: `field` e `fields` pela API do core | CA-04; CA-06 (leitura pela API) |
| RF-07: campos de header na abertura, sem depender de `trust-inbound` | CA-06, CA-07 |
| RF-08: campos do body depois da desserialização, em escopo aninhado | CA-05, CA-07, CA-10 |
| RF-09: um DEBUG por omissão, sem valor | CA-08, CA-09 |
| RF-10: projeção e restauração no MDC | CA-06, CA-10, CA-13 |
| RF-11: despacho `ERROR` com os campos já protegidos | CA-12; `ContextFieldsThreadReuseComponentTest` |
| RF-12: validação na inicialização | CA-14, CA-15, CA-16 |
| RF-13: chave do HMAC em Base64, nunca exposta | CA-16 (inclusive o `toString` das propriedades) |
| RF-14: campos só no contexto e no MDC | CA-19 |
| RF-15: starter desligado e ausência de campos | CA-17; as suítes das SPECs 001 e 002 continuam passando |
| RF-16: exemplo e README | CA-22; README com saídas reais (ticket 08) |
| RNF-01: core sem Spring, SLF4J/MDC ou transporte; HMAC pelo JDK | CA-21; `observability-core/build.gradle.kts` sem dependência de produção; `javax.crypto.Mac` em `FieldProtector` |
| RNF-02: biblioteca agnóstica de domínio | `grep -rniE "pix\|document\|cpf\|cnpj\|conta\|account\|payer\|payment\|endtoend\|end-to-end"` em `src/main` do core e do starter: só o verbo "conta" em Javadoc, depois da troca de `end-to-end-id` por `order-id` no ticket 08 |
| RNF-03: Java 25, Boot 4.1.x, nenhuma dependência de runtime nova | desde a aprovação da spec (`b819b68`), a única mudança de build é `spring-boot-starter-security-test` na suíte `testComponent` do starter |
| RNF-04: nenhum log acima de DEBUG; nenhum valor bruto nem a chave | os logs da biblioteca são os `LOG.debug` de `CorrelationFilter` e `ContextFieldBodyAdvice`; CA-02, CA-08, CA-09 e CA-16 verificam a ausência de valor e de chave |
| RNF-05: metadata das novas propriedades | CA-20 |
| RNF-06: nenhuma afirmação de overhead | README e arquitetura sem afirmação de desempenho; o "custo da leitura sem campos de body" ficou registrado para quando houver medição (ticket 06) |

## Decisões de implementação conferidas no código

- **`security` (core):** `FieldPolicy`, `FieldProtector`, `FieldProtection`, `ProtectedValue` e `FieldRejectionReason`, todos em `security.api`. `ProtectedValue` não tem construtor nem fábrica pública. A regra de `ALLOW` e `MASK` vem de `CorrelationIdFormat`.
- **`extraction` (core):** `ContextField`, `ContextFieldReader`, `ContextFieldReading`, `ComponentIssue` e `IssueReason`, em `extraction.api`, sem Spring.
- **`context` (core):** `withField(String, ProtectedValue)`, `field` e `fields`.
- **`autoconfigure`:** `fields` e `security.hmac.key` no record de propriedades, com a forma validada no bind e `FieldPolicyConverter`.
- **`mdc`:** projeção dos campos declarados; colisões e chave do HMAC verificadas ao fim da subida, também com inicialização preguiçosa.
- **`integration.webmvc`:** o filtro extrai os campos de header, guarda o contexto protegido para o despacho `ERROR` e marca o escopo da requisição. `ContextFieldBodyAdvice` só abre o escopo do body dentro dessa marca.
- **`propagation`:** não foi criado; nasce na SPEC-004, como a spec define.
- **Exemplo:** `POST /pix/payments` como a spec descreve. O `GET` e o `account-service` não mudaram.
- **ADRs:** 0001 a 0011 com `status: accepted`, e o acréscimo ao ADR-0004 aceito em 2026-12-11.
- **Documentação:** README, `docs/architecture.md` §4, §5 e §9 e `GLOSSARY.md`, no ticket 08.

## Verificações desta revisão

- **CA-21 repetido:**
  - mutação: `FieldProtector` passou a referenciar `java.net.http.HttpClient`;
  - resultado: `CoreIndependenceTest > coreDoesNotDependOnFrameworksLoggingOrTransport FAILED`;
  - o arquivo foi restaurado de uma cópia, sem diferença no `git diff`, e o teste voltou a passar.
- **Exemplos executados:** os do README foram executados no ticket 08, nesta mesma data, com uma chave gerada para cada execução:
  - o `POST` e a correlação pelo código;
  - a falha sem a chave;
  - o `DROP` por variável de ambiente;
  - a variável para um campo que não está no arquivo;
  - a política `HASH`;
  - o `GET` com os dois serviços.

  Não repeti essas execuções nesta revisão.
- **Tickets:** os tickets 01 a 07 têm todos os critérios marcados. O ticket 08 tem os critérios desmarcados, e os tickets 05 a 08 estão com `Status: ready-for-agent`.

## Achados

1. **(menor, corrigido) §7 da arquitetura sem o ADR-0011.** A tabela de decisões ia até o ADR-0010. A linha do ADR-0011 foi acrescentada nesta revisão, com autorização do mantenedor.
2. **(retirado) `ContextStorage` fora da §4.** Na revisão geral, apontei que a §4 não listava `ContextStorage` como interface pública de `context`. A classe é package-private, então a §4 está certa. Nenhuma mudança.
3. **(informativo) Rotação da chave do HMAC.** A spec a declara fora de escopo e remete à decisão 7 do §9 da arquitetura, que registra a limitação. O README não a menciona: trocar a chave muda todos os códigos, e as linhas antigas deixam de casar com as novas. A spec não pede o item no README.
4. **(informativo) Variável de ambiente para um campo fora do arquivo.** Ela é ignorada sem aviso, mesmo com uma política inválida (verificado no ticket 08). O comportamento está documentado no README. Avisar exigiria uma regra nova na spec.
5. **(informativo) `@ControllerAdvice` encontrado pelo component scan.** Só afeta uma aplicação cujo pacote raiz cubra `io.github.fcamargosribeiro`. Está registrado no ticket 06, item 5.
6. **(informativo) Limite do teste do CA-22.** Os dois serviços dividem o Logback na JVM do teste, e o teste sobe o `account-service` com o formato do `payment-service`. A execução real, com processos separados, mostra o formato de cada exemplo, como no achado 4 da revisão da feature 2.

## Pendências fora da SPEC-003

- **SPEC-004 (F3.1):**
  - a propagação de saída dos campos de contexto;
  - o componente `propagation` e a allowlist por destino;
  - a reavaliação das opções rejeitadas no ADR-0008.
- **Feature 5:** propagação entre threads. O despacho `ASYNC` continua fora: o advice não abre escopo nele.
- **Feature 7:** benchmarks. Destravam as decisões adiadas pelo RNF-06.
- **Herdadas das SPECs 001 e 002, ainda abertas:** as listadas em "Pendências fora da Feature 2" da revisão final da SPEC-002.
- **Encerramento da spec:** fica com o mantenedor, como nas features 1 e 2:
  - marcar `Status: done` nos tickets 05 a 08 e os critérios do ticket 08;
  - marcar `Status: done` no topo da SPEC-003.
