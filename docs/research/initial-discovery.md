# Discovery inicial — context-aware-observability

> Resumo da pesquisa e das propostas feitas numa conversa com o ChatGPT ("Pesquisa de Lib MDC", nov/2026).
> **Status:** as seções 1 a 12 são as propostas originais. A seção 13 registra a revisão crítica **aceita pelo usuário em 2026-11-28**: onde houver conflito, vale a seção 13 e os ADRs em `docs/adr/`.

## 1. Problema e tese

Pedido original: uma lib que abra o MDC na entrada da requisição e feche no fim, identifique campos importantes e os coloque no MDC, gere um UUID quando não houver ID e propague esse ID nas integrações via header.

**Tese:** não é uma biblioteca de MDC. É uma biblioteca de **gerenciamento e propagação de contexto de execução e de negócio**, em que o MDC é apenas um dos adaptadores.

> A observabilidade tradicional mostra por onde uma requisição passou. A observabilidade contextual mostra qual operação de negócio está sendo executada.

Ela abrange quatro responsabilidades:

1. **Extração:** identificar informações relevantes da requisição.
2. **Enriquecimento:** acrescentar contexto técnico e de negócio, inclusive ao longo do processamento.
3. **Propagação:** levar identificadores entre serviços e threads.
4. **Ciclo de vida:** criar, manter e restaurar o contexto.

**Diferenciais**, já que "MDC + UUID + header" sozinho não é original:

- extração declarativa de dados de negócio;
- enriquecimento progressivo;
- normalização semântica dos atributos;
- propagação seletiva (allowlist por destino);
- segurança e privacidade por padrão;
- integração com o que já existe (Micrometer, OpenTelemetry);
- independência do mecanismo de logging;
- isolamento em ambientes concorrentes.

## 2. O que já existe (reutilizar ou estudar)

| Projeto | Estudar por quê |
|---|---|
| Micrometer Tracing | Base de integração: traceId e spanId no MDC, propagação, baggage (`management.tracing.baggage.*`), escopos. **Não reinventar tracing** |
| Micrometer Context Propagation | Propagação entre threads. Base para async, em vez de mecanismo próprio |
| MDC4Spring (`throwable/mdc4spring`) | Extração de negócio com annotations, SpEL e AOP; escopos aninhados |
| correlation-id-spring-boot (AayushMiglani) | Validação do ID recebido, geração, retorno no response, Feign, async, limite de tamanho |
| spring-webflux-mdc (vincenzo-racca) | Mapeamento declarativo de headers para MDC e Reactor Context |
| Zalando Logbook | Extensões, mascaramento, auto-configuração (responsabilidade diferente) |

## 3. Identificadores: não são sinônimos

| ID | Responsabilidade |
|---|---|
| `traceId` | Trace distribuído |
| `spanId` | Operação dentro do trace |
| `correlationId` | Fluxo lógico entre sistemas |
| `requestId` | Uma requisição individual |
| `transactionId` | Transação de negócio |
| `endToEndId` | Identificador do domínio Pix |
| `idempotencyKey` | Controle de repetição |

Não usar `traceId` nem `transactionId` como fallback de `correlationId`.

## 4. Correlation ID (proposta)

- Aceitar o ID recebido **se for válido e permitido**; senão, gerar um UUID.
- Devolver o ID no header da resposta e propagá-lo nas integrações.
- Pontos de extensão: `CorrelationIdResolver` (`HeaderCorrelationIdResolver`, `UuidCorrelationIdGenerator`, `CompositeCorrelationIdResolver`).

Configuração esboçada:

```yaml
context-aware:
  correlation:
    accepted-headers: [X-Correlation-Id, X-Request-Id]
    propagation-header: X-Correlation-Id
    mdc-key: correlationId
    generation-strategy: UUID
    max-length: 128
    return-in-response: true
```

Critério de aceitação já esboçado:

```gherkin
Scenario: Requisição recebida sem Correlation ID
  Given uma requisição HTTP sem X-Correlation-Id
  When a requisição for processada
  Then um UUID válido deve ser gerado
  And o UUID deve estar presente no contexto
  And o UUID deve estar presente no MDC
  And o UUID deve ser retornado no header da resposta
```

## 5. Ciclo de vida e escopos

- **Não usar `MDC.clear()`.** Ele apaga o que outros componentes (Micrometer, OpenTelemetry) colocaram no MDC.
- **`ContextScope` (`AutoCloseable`):** guarda o contexto anterior, aplica o novo e restaura o anterior no `close()`. Funciona com exceções e com escopos aninhados.
- O **contexto de execução é a fonte de verdade**. O MDC é uma projeção dele para logging.
- Estudar a integração com os escopos do Micrometer.

## 6. Extração de contexto de negócio

Estratégias avaliadas:

| Estratégia | Proposta |
|---|---|
| YAML (headers e body via JsonPath) | Para **headers** |
| Annotation no DTO (`@ContextField`) | Avaliar (acopla o domínio à lib) |
| Annotation + SpEL (`@ContextMapping(key, expression)`) | Para **dados de negócio**, também em métodos internos (enriquecimento progressivo) |
| Convenção de nomes | Desabilitada por padrão; só campos autorizados |
| SPI (`ContextExtractor<T>`) | Para regras customizadas por domínio |

**Recomendação da conversa:** YAML para headers, annotations com SpEL para negócio e SPI para extractors customizados.

Onde cada coisa é extraída:

| Ponto | Responsabilidade |
|---|---|
| `OncePerRequestFilter` | Headers, UUID, abertura do contexto |
| `HandlerInterceptor` | Metadados de rota |
| `RequestBodyAdvice` (`afterBodyRead`) | Body já desserializado, sem desserializar de novo |
| Spring AOP | Argumentos e dados de negócio |
| Client interceptors | Propagação de saída |
| `TaskDecorator` | Propagação assíncrona |

## 7. Segurança e LGPD

- **Negar por padrão:** só extrair campos autorizados.
- `FieldPolicy`: `ALLOW`, `MASK`, `HASH`, `DROP`.
- **Bloqueados:** senha, JWT, `Authorization`, cartão, cookies.
- **Chave Pix:** bloqueada por padrão.
- **CPF/CNPJ e conta:** restritos ou mascarados.
- Hash simples de dado de baixa entropia é reversível. Usar HMAC com chave protegida.
- Limites de quantidade de campos, tamanho, profundidade e caracteres de controle.
- SpEL só a partir de expressões do desenvolvedor, nunca vindas da requisição.

## 8. Propagação

- Interceptors consultam o **contexto de execução**, não o MDC.
- Allowlist do que é propagado, de preferência por destino. Nada de propagar tudo.
- Prioridades sugeridas:
  - **Alta:** RestClient, RestTemplate, OpenFeign, Kafka, `@Async`.
  - **Média:** WebClient, RabbitMQ, `CompletableFuture`, `@Scheduled`.
  - **Baixa:** gRPC.

## 9. Concorrência

- O MDC é thread-local. Em `@Async`, pools, virtual threads e Reactor, o contexto não acompanha a execução sozinho.
- Base proposta: Micrometer Context Propagation.
- No WebFlux, não manter o MDC aberto durante toda a cadeia reativa.

## 10. Estrutura e distribuição

**Pacote raiz:** `io.github.fcamargosribeiro.observability`. Componentes-alvo, cada um com seu `api/`:

| Componente | Responsabilidade |
|---|---|
| `context` | Ciclo de vida, armazenamento e enriquecimento do contexto |
| `correlation` | Resolução, validação e geração de identificadores |
| `extraction` | Extração declarativa de atributos de negócio |
| `propagation` | Contratos e políticas de propagação |
| `mdc` | Integração com SLF4J MDC |
| `security` | Validação, filtragem e proteção de atributos |
| `integration.*` | Adaptadores: webmvc, restclient, (depois) webflux, kafka, micrometer |
| `autoconfigure` | Auto-configuração Spring Boot |

**Módulos Gradle para o MVP:**

- `observability-core`;
- `observability-spring-boot-starter`;
- `samples/` com `payment-service` e `account-service`.

Os demais módulos (`-slf4j`, `-spring-webmvc`, `-spring-kafka`, `-micrometer`, `-spring-boot-autoconfigure`…) só surgem quando uma spec pedir.

**Publicação:**

- groupId `io.github.fcamargosribeiro`;
- artifactId `context-aware-observability-spring-boot-starter`;
- versão `0.1.0-SNAPSHOT`.

Validar a titularidade do namespace antes de publicar no Maven Central.

**ADRs candidatos:**

1. Execution Context as the Source of Truth.
2. Package-by-Component Architecture.
3. Modular Library Distribution.
4. Public API and Internal Encapsulation.

## 11. Mapa de features

| # | Feature | MVP |
|---|---|---|
| 000 | Visão, objetivos e limites (vira `docs/architecture.md`, não uma spec) | — |
| 001 | Criação, enriquecimento e restauração do contexto | ✓ |
| 002 | Resolução, validação e geração de Correlation ID (depende de 001) | ✓ |
| 003 | Propagação entre serviços HTTP | ✓ |
| 004 | Extração segura de contexto de negócio | ✓ |
| 005 | Propagação entre threads | |
| 006 | Propagação via Kafka | |
| 007 | Integração com observabilidade distribuída (Micrometer, OpenTelemetry) | |
| 008 | Benchmarks, concorrência e resiliência | |

Roadmap esboçado:

1. Core e MVP.
2. Extração.
3. Contexto distribuído (Feign, Kafka, Async, Micrometer, OTel).
4. Performance (JMH, concorrência, vazamento, virtual threads).
5. Publicação open source.

## 12. Testes considerados obrigatórios

| Cenário | Esperado |
|---|---|
| Requisição sem ID | Gerar UUID |
| Requisição com ID válido | Preservar |
| ID inválido ou não confiável | Novo ID conforme política |
| Exceção no processamento | Restaurar contexto |
| Reutilização de thread | Não vazar |
| Requisições concorrentes | Isolamento completo |
| Escopos aninhados | Restaurar o externo |
| Integração HTTP | Propagar só o autorizado |
| Campo sensível | Bloquear ou mascarar |
| Micrometer ativo | Preservar traceId e spanId |
| Campo nulo | Não interromper |
| Biblioteca desabilitada | Não interferir |
| Kafka, async, reativo | Fases posteriores |

**Performance (fase 4):** JMH e carga em 4 cenários:

1. sem a lib;
2. com MDC básico;
3. com extração;
4. com extração e propagação.

Medir p50, p95 e p99, throughput, alocação e CPU. Não anunciar números sem medir.

## 13. Revisão crítica (aceita em 2026-11-28)

| # | Mudança | Substitui | Registro |
|---|---|---|---|
| 1 | Propagação apoiada no Micrometer: baggage quando presente, interceptor do `RestClient` como alternativa. O armazenamento do contexto fica pronto para virar `ThreadLocalAccessor` | §8 (mecanismo próprio para todos os clientes) | ADR-0002 |
| 2 | As features 001 e 002 viram uma fatia vertical: o Correlation ID de ponta a ponta, com o `ContextScope` seguro | §11 | `docs/architecture.md` §8 |
| 3 | Extração no MVP: headers por YAML e `@ContextField` no DTO via `RequestBodyAdvice`. Sem convenção, sem JsonPath. SpEL na fase 2. SPI só sob demanda | §6 | ADR-0003 |
| 4 | `FieldPolicy` = `ALLOW`, `MASK`, `HMAC`, `DROP` (sem `HASH`) | §7 | ADR-0004 |
| 5 | Política de confiança do ID recebido: formato, sem caracteres de controle, opção para não confiar em IDs externos | §4 | ADR-0005 |
| 6 | Biblioteca agnóstica de domínio: nada de Pix na biblioteca, só nos exemplos | §6, §7 | ADR-0006 |
| 7 | Testar pelo log capturado (`ListAppender`) e provar o não vazamento com um executor de uma thread | §12 | `CODING_STANDARDS.md` §6 |
| — | Java 25 e Spring Boot 4.1.x. Os módulos de tracer do Boot 4 são declarados explicitamente | Stack | ADR-0007 |
| — | Um exemplo (`payment-service`) no começo; o `account-service` entra com a propagação HTTP | §10 | `docs/architecture.md` §3 |
