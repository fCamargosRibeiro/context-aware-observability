# Arquitetura — context-aware-observability

> Modelo C4 (Simon Brown) deste projeto. O agente lê este arquivo antes de projetar ou implementar.
> Base: `docs/research/initial-discovery.md` (§13 = revisão aceita) e `docs/adr/`. As questões ainda abertas estão no §9.

## 1. Drivers

| Tipo | Item | Como saber se foi atendido |
|---|---|---|
| Qualidade | Isolamento entre requisições | Duas requisições em sequência num executor de **1 thread**: a segunda não herda nenhum valor da primeira. N requisições concorrentes: cada linha de log tem o próprio `correlationId` |
| Qualidade | Não interferir no que já existe | Com Micrometer Tracing ativo, `traceId` e `spanId` continuam nos logs. Com a biblioteca desabilitada, o comportamento da aplicação é idêntico |
| Qualidade | Segurança por padrão | Campo não autorizado não aparece em log nem em header. ID externo inválido nunca entra no contexto |
| Qualidade | Overhead conhecido | Medido com JMH e carga antes de qualquer afirmação (fase de benchmarks) |
| Restrição | Java 25, Spring Boot 4.1.x, Gradle Kotlin DSL | ADR-0007 |
| Restrição | Core sem Spring, sem MDC, sem transporte | ADR-0001 |
| Restrição | Biblioteca agnóstica de domínio | ADR-0006 |
| Princípio | Reutilizar o Micrometer; não competir com ele | ADR-0002 |

## 2. Contexto (C4 nível 1)

```mermaid
flowchart LR
    dev["Pessoa: desenvolvedor"] -->|"adiciona o starter e configura"| app["Serviço Spring Boot<br/>(usa o starter)"]
    client["Cliente / serviço chamador"] -->|"HTTP + X-Correlation-Id"| app
    app -->|"HTTP + contexto autorizado"| down["Serviço downstream"]
    app -->|"logs com contexto"| logs["Backend de logs"]
    app -.->|"traces, se Micrometer Tracing presente"| traces["Backend de tracing"]
```

O starter não é um sistema à parte: ele roda **dentro** do serviço que o usa.

## 3. Containers (C4 nível 2)

A biblioteca não é um container. Os containers são os serviços de exemplo:

| Container | Tecnologia | Responsabilidade | Entra na |
|---|---|---|---|
| `samples/payment-service` | Spring Boot 4.1 | Demonstrar correlação, extração e (depois) propagação, com dados fictícios de Pix | Feature 1 |
| `samples/account-service` | Spring Boot 4.1 | Receber chamadas do `payment-service` para demonstrar a propagação | Feature 2 |

Módulos Gradle (**não** são containers):

| Módulo | Conteúdo |
|---|---|
| `observability-core` | Componentes sem dependência de Spring, MDC ou transporte |
| `observability-spring-boot-starter` | Auto-configuração e adaptadores Spring (Web MVC, RestClient, MDC) |
| `samples/*` | Serviços de exemplo |

Outros módulos (`-micrometer`, `-kafka`…) só quando uma feature exigir.

## 4. Componentes (C4 nível 3)

Pacote base: `io.github.fcamargosribeiro.observability`. **Cada linha é um pacote**, e só é criado quando a feature indicada chegar.

| Componente (pacote) | Módulo | Responsabilidade | Interface pública (`api`) | Feature |
|---|---|---|---|---|
| `context` | core | Contexto de execução, `ContextScope` com restauração do anterior, armazenamento pronto para `ThreadLocalAccessor` | `ExecutionContext`, `ContextScope` | 1 |
| `correlation` | core | Resolver, validar ou gerar o Correlation ID (política do ADR-0005) | `CorrelationIdResolver` | 1 |
| `mdc` | starter | Projetar as chaves próprias do contexto no SLF4J MDC, sem `clear()` | — (interno) | 1 |
| `integration.webmvc` | starter | Filtro de entrada (abre o escopo, resolve o ID, devolve o header) e `RequestBodyAdvice` | — (interno) | 1 e 3 |
| `autoconfigure` | starter | Propriedades e beans | Propriedades de configuração | 1 |
| `propagation` | core | Decidir o que propagar (allowlist) | `PropagationPolicy` | 2 |
| `integration.restclient` | starter | Interceptor do `RestClient` quando não houver Micrometer | — (interno) | 2 |
| `integration.micrometer` | starter | Campos autorizados como baggage do Micrometer | — (interno) | 2 |
| `extraction` | core | `@ContextField` e mapeamento de headers | `ContextField` | 3 |
| `security` | core | `FieldPolicy` (`ALLOW`, `MASK`, `HMAC`, `DROP`), limites de tamanho e caracteres | `FieldPolicy` | 3 |

Regras:

- Componente novo ou fronteira alterada → atualizar esta tabela no mesmo ticket.
- A revisão compara esta tabela com os pacotes reais. Divergência é achado.

## 5. Fluxo da feature 1 (C4 dinâmico)

1. O filtro do Web MVC recebe a requisição e abre um `ContextScope`.
2. O `CorrelationIdResolver` aceita o `X-Correlation-Id`, se ele for válido e confiável, ou gera um UUID.
3. O ID entra no `ExecutionContext`, e o adaptador `mdc` o projeta no MDC.
4. A aplicação processa a requisição. Os logs trazem o `correlationId`.
5. A resposta sai com o header do ID.
6. O escopo fecha e restaura o contexto e o MDC anteriores, inclusive em caso de exceção.

## 6. Riscos

| Risco | Prob. | Impacto | O que fazer |
|---|---|---|---|
| Vazamento de contexto entre requisições por reutilização de thread | Média | Alto | Teste com executor de 1 thread desde a feature 1 |
| Apagar chaves do MDC de outros instrumentadores | Média | Alto | Restaurar o anterior, nunca `clear()` (ADR-0001); teste com Micrometer ativo |
| Injeção em log via header de correlação | Média | Alto | Política de confiança (ADR-0005) |
| Divergir do Micrometer e duplicar a propagação | Média | Médio | ADR-0002 |
| Tracing "sumir" no exemplo por causa dos módulos do Boot 4 | Média | Baixo | Declarar os módulos do tracer explicitamente (ADR-0007) |

## 7. Decisões

| ADR | Decisão |
|---|---|
| 0001 | O contexto de execução é a fonte de verdade; o MDC é um adaptador |
| 0002 | Propagação apoiada no Micrometer |
| 0003 | Extração no MVP: YAML para headers e `@ContextField` no DTO |
| 0004 | `FieldPolicy` sem hash simples |
| 0005 | Política de confiança do Correlation ID recebido |
| 0006 | Biblioteca agnóstica de domínio |
| 0007 | Java 25 e Spring Boot 4.1.x |

## 8. Mapa de features

| # | Feature | Fase |
|---|---|---|
| 1 | Correlation ID de ponta a ponta, com `ContextScope` seguro | MVP |
| 2 | Propagação HTTP de saída: baggage do Micrometer ou interceptor do `RestClient` | MVP |
| 3 | Extração segura: headers por YAML e `@ContextField`, com `FieldPolicy` | MVP |
| 4 | Enriquecimento em métodos internos (SpEL) | Depois |
| 5 | Propagação entre threads (`ThreadLocalAccessor`, `@Async`, virtual threads) | Depois |
| 6 | Kafka | Depois |
| 7 | Benchmarks (JMH e carga) e resiliência | Depois |

## 9. Questões abertas (para a `/grill-with-docs`)

1. Prefixo das propriedades (`context-aware.*`? `observability.context.*`?).
2. Nomes das chaves no MDC (`correlationId` ou `correlation_id`) e se o prefixo é configurável.
3. Headers padrão: só `X-Correlation-Id`, ou também aceitar `X-Request-Id` na entrada?
4. ID inválido recebido: gerar um novo em silêncio ou registrar um aviso (sem o valor recebido)?
5. Devolver o ID na resposta: ligado por padrão?
6. O adaptador `mdc` fica no starter (como está acima) ou num módulo `observability-slf4j`?
7. De onde vem a chave do `HMAC` (feature 3)?
