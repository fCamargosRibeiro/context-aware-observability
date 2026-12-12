# Arquitetura — context-aware-observability

> Modelo C4 (Simon Brown) deste projeto. O agente lê este arquivo antes de projetar ou implementar.
> Base: `docs/research/initial-discovery.md` (§13 = revisão aceita) e `docs/adr/`. As questões do discovery e suas decisões estão no §9.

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
| `context` | core | Contexto de execução, `ContextScope` com restauração do anterior (ADR-0010), listeners de ativação por escopo, armazenamento pronto para `ThreadLocalAccessor`; valida o Correlation ID pelo `api` de `correlation` (feature 2); carrega os campos de negócio já protegidos (`withField`, `field`, `fields`), aceitos só como `ProtectedValue` do `api` de `security` (feature 3, ADR-0011) | `ExecutionContext`, `ContextScope`, `ContextActivationListener` | 1 e 3 |
| `correlation` | core | Resolver, validar ou gerar o Correlation ID (política do ADR-0005); a regra de formato é usada também por `context` | `CorrelationIdResolver`, `CorrelationIdResolution`, `CorrelationIdFormat` (feature 2) | 1 |
| `mdc` | starter | Projetar as chaves próprias do contexto no SLF4J MDC, sem `clear()`, como `ContextActivationListener` exposto por auto-configuração: o Correlation ID e, na feature 3, cada campo declarado, gravado se presente e removido se ausente. Valida ao fim da subida as colisões de chave do MDC e a exigência da chave do HMAC | — (interno) | 1 e 3 |
| `integration.webmvc` | starter | Filtro de entrada (abre o escopo, resolve o ID, extrai e protege os campos de header, devolve o header, reabre o escopo no dispatch `ERROR`) e `ContextFieldBodyAdvice`, o `RequestBodyAdvice` que lê os campos do body pelo `api` de `extraction` e os protege pelo `api` de `security` | — (interno) | 1 e 3 |
| `autoconfigure` | starter | Propriedades e beans; na feature 3, `fields` (nome, `header`, `policy`) e `security.hmac.key`, com a forma validada no bind | Propriedades de configuração | 1 e 3 |
| `propagation` | core | Decidir quais campos de contexto seguem numa chamada de saída e com qual header: só os campos com header de saída presentes no contexto, com o valor protegido lido pelo `api` de `context`, e só para uma origem da allowlist (esquema, host e porta, sem curinga nem DNS). Lê e valida as entradas da allowlist, com o motivo da recusa, e recusa header de saída repetido e nome de campo fora do kebab-case (SPEC-004, ADR-0012). O Correlation ID não passa por aqui (ADR-0008) | `FieldPropagation`, `PropagationDestination`, `DestinationParsing`, `DestinationRejectionReason` | 3 (SPEC-004; adiado da 2 pela SPEC-002: a feature 2 propaga só o Correlation ID, a todos os destinos) |
| `integration.restclient` | starter | Interceptor único do Correlation ID no `RestClient` do builder auto-configurado, com ou sem tracing | — (interno) | 2 |
| `extraction` | core | `@ContextField` e a leitura dos componentes anotados de um record, sem Spring: texto canônico dos tipos aceitos, `null` como ausente, records aninhados ignorados e cada componente não lido informado com o motivo, sem valor. Devolve o texto bruto; a política é aplicada pelo `api` de `security`. Os campos de header são lidos pelo filtro de `integration.webmvc` | `ContextField`, `ContextFieldReader`, `ContextFieldReading`, `ComponentIssue`, `IssueReason` | 3 |
| `security` | core | `FieldPolicy` (`ALLOW`, `MASK`, `HMAC`, `DROP`), limites de tamanho e caracteres; valida o valor bruto (a regra de `ALLOW` e `MASK` vem do `api` de `correlation`) e só entrega um `ProtectedValue` pela aplicação de uma política (ADR-0011) | `FieldPolicy`, `FieldProtector`, `FieldProtection`, `ProtectedValue`, `FieldRejectionReason` | 3 |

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
7. Se uma exceção não tratada leva o contêiner a encaminhar para a página de erro (dispatch `ERROR`), o filtro roda de novo. Ele reabre o escopo com o contexto da requisição guardado num atributo: o ID e os campos já protegidos, os de header gravados pelo filtro no passo 3 e os de body acrescentados pelo advice depois da leitura do body (feature 3). Não resolve, extrai nem valida de novo, não gera novo diagnóstico e repõe o header de resposta se ele tiver sido limpo (ex.: `response.reset()`) e a resposta ainda não tiver sido enviada. Um header gravado pela aplicação prevalece. O dispatch `ASYNC` fica fora (feature 5): nele o filtro não roda, e o advice dos campos de body não abre escopo, porque só o faz enquanto o filtro mantém o escopo da requisição aberto.

**Configuração (`ContextAwareProperties`, componente `autoconfigure`):** `context-aware.enabled` (padrão `true`) liga ou desliga o starter inteiro. A auto-configuração só vale para aplicações web servlet: fora delas, o starter não registra beans nem valida propriedades. Desligado, nenhuma auto-configuração registra beans e as validações abaixo não rodam. O valor é convertido como o binder do Spring (`true/on/yes/1`, `false/off/no/0`). Com o starter ligado, a inicialização falha nomeando a propriedade quando `context-aware.correlation.header` está em branco ou não é um nome de header HTTP válido (token da RFC 9110), ou quando `context-aware.correlation.mdc-key` está em branco, tem espaço nas pontas ou caractere de controle, ou é `traceId`/`spanId`. As demais propriedades são `return-in-response` (padrão `true`) e `trust-inbound` (padrão `false`). `context-aware.propagation.enabled` (padrão `true`, feature 2): desligada, o starter não instala o interceptor do `RestClient` nem faz a verificação de colisão do header com o baggage (passo 2 do fluxo de saída); o restante continua igual. Seja qual for essa propriedade, a inicialização também falha se a `mdc-key` efetiva constar em `management.tracing.baggage.correlation.fields` (sem distinguir caixa e sem os espaços em volta), porque o Micrometer gravaria nessa chave do MDC o valor recebido no `baggage` W3C, sem passar pela política de confiança (ADR-0009). Essa verificação fica no componente `mdc`, lê a lista pelo `Binder`, sem classes do Micrometer, e roda ao fim da subida, também com inicialização preguiçosa.

**Limitação conhecida:** o evento em que o contêiner registra a exceção não tratada com o stack trace (no Tomcat, `StandardWrapperValve`: "Servlet.service() ... threw exception") sai **sem** `correlationId`. Ele é emitido depois que o escopo do passo 6 fecha e antes de o dispatch `ERROR` reabri-lo. Os eventos da aplicação, os da página de erro e o header do 500 trazem o ID; para ligar o stack trace ao ID, a aplicação deve registrar a exceção (ex.: num `@ControllerAdvice`) enquanto o escopo está aberto.

### Fluxo de saída (feature 2)

1. Na inicialização, com o starter e `context-aware.propagation.enabled` ligados, aplicação web servlet e `RestClientCustomizer` no classpath, `integration.restclient` registra um `RestClientCustomizer`. O Spring Boot o aplica uma vez a cada `RestClient.Builder` auto-configurado (escopo protótipo), e ele acrescenta o interceptor de correlação.
2. Nas mesmas condições, a inicialização falha se o header de correlação constar em `management.tracing.baggage.remote-fields` ou `management.tracing.baggage.correlation.fields` (sem distinguir caixa), lidas pelo `Binder`, sem classes do Micrometer.
3. A aplicação faz uma chamada pelo `RestClient` criado com esse builder. A instrumentação do Boot já gravou o `traceparent` e o baggage, quando há tracing.
4. O interceptor aplica a tabela do ADR-0009, lendo `ExecutionContext.current()` naquele momento: header de correlação já presente na chamada (sem distinguir caixa), valor da aplicação preservado; ausente e com Correlation ID no contexto, grava esse ID; ausente e sem Correlation ID, segue sem o header. Não emite logs e não toca no baggage.
5. Como o ID vem do escopo ativo, escopos aninhados, a restauração após exceção e o isolamento entre threads valem também para a saída. Fora de escopo, inclusive depois que o filtro fechou o escopo da requisição, a chamada sai sem o header.

O ID que entra no contexto já passou pela regra de formato do ADR-0005: na borda HTTP, pelo `CorrelationIdResolver`; pela API do core, por `ExecutionContext.withCorrelationId`, que usa a mesma regra (`CorrelationIdFormat`) e recusa um valor inválido com exceção. **Limitação aceita (ADR-0009):** uma chave homônima ao header de correlação recebida no header W3C `baggage` é reenviada pelo propagador do tracer dentro de `baggage`; o header dedicado sai com o ID dos logs.

### Fluxo dos campos de contexto (feature 3)

1. Na inicialização, `autoconfigure` faz o bind de `context-aware.fields` e valida a forma de cada campo: nome em kebab-case minúsculo, `policy` presente e conhecida, `header` válido e fora da lista proibida (`Authorization`, `Proxy-Authorization`, `Cookie`, o header de correlação, `traceparent`, `tracestate`, `baggage`). Uma variável de ambiente só sobrepõe um campo declarado no arquivo. Ao fim da subida, `mdc` recusa um nome de campo que colida com a `mdc-key`, `traceId`, `spanId` ou `management.tracing.baggage.correlation.fields`, e a chave do HMAC ausente com um campo `HMAC`, ou presente e inválida. A mensagem nomeia a propriedade, nunca o valor da chave.
2. O filtro de `integration.webmvc` abre o escopo da requisição com o Correlation ID e os campos de header. Cada valor passa pelo `FieldProtector` do `api` de `security`, que o valida e aplica a política; só o `ProtectedValue` resultante entra no `ExecutionContext` (ADR-0011). Os campos de header independem de `trust-inbound`.
3. O adaptador `mdc` projeta o Correlation ID e os campos declarados. O filtro emite um DEBUG por valor omitido, com o nome do campo e o motivo, sem o valor, já dentro do escopo, e guarda o contexto num atributo da requisição para o dispatch `ERROR`.
4. Depois da desserialização de um `@RequestBody` cujo tipo é um record, o `ContextFieldBodyAdvice` lê os componentes anotados com `@ContextField` pelo `ContextFieldReader` do `api` de `extraction`, protege cada valor pelo `FieldProtector` e abre um escopo aninhado com o contexto atual mais esses campos. Ninguém fecha esse escopo explicitamente: o fechamento do escopo da requisição o encerra (ADR-0010). O advice atualiza o atributo da requisição e só age enquanto o filtro mantém o escopo da requisição aberto.
5. A aplicação processa a requisição. As linhas do controller, de um `@ExceptionHandler` e da página de erro trazem os campos; as anteriores à leitura do body só trazem os de header.
6. O escopo da requisição fecha, encerra o aninhado e restaura o contexto e cada chave do MDC alterada. Os campos não vão para a resposta, o tracing, o baggage nem as chamadas de saída: a propagação continua levando só o Correlation ID.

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
| 0002 | Trace pelo Micrometer e Correlation ID por interceptor único do `RestClient` |
| 0003 | Extração no MVP: YAML para headers e `@ContextField` no DTO |
| 0004 | `FieldPolicy` sem hash simples |
| 0005 | Política de confiança do Correlation ID recebido |
| 0006 | Biblioteca agnóstica de domínio |
| 0007 | Java 25 e Spring Boot 4.1.x |
| 0008 | Correlation ID em chamadas do RestClient a destinos internos e terceiros |
| 0009 | Propagar o Correlation ID do escopo ativo pelo `RestClient`, preservando o header explícito da aplicação; baggage W3C recebido é limitação aceita |
| 0010 | Fechar um `ContextScope` desempilha os escopos internos e é idempotente; em outra thread, lança exceção |
| 0011 | A política de campo é aplicada na extração, e o contexto só guarda valores protegidos |

## 8. Mapa de features

| # | Feature | Fase |
|---|---|---|
| 1 | Correlation ID de ponta a ponta, com `ContextScope` seguro | MVP |
| 2 | Propagação HTTP de saída do Correlation ID por um único interceptor do `RestClient` | MVP |
| 3 | Extração segura: headers por YAML e `@ContextField`, com `FieldPolicy` | MVP |
| 4 | Enriquecimento em métodos internos (SpEL) | Depois |
| 5 | Propagação entre threads (`ThreadLocalAccessor`, `@Async`, virtual threads) | Depois |
| 6 | Kafka | Depois |
| 7 | Benchmarks (JMH e carga) e resiliência | Depois |

## 9. Questões do discovery (todas decididas em 2026-11-28/29 via `/grill-with-docs`)

1. ~~Prefixo das propriedades~~ **Decidido (2026-11-28):** `context-aware.*` (ex.: `context-aware.enabled`, `context-aware.correlation.header`). Namespace exclusivo, sem colisão com `management.*` do Boot.
2. ~~Nomes das chaves no MDC~~ **Decidido (2026-11-29):** chave padrão `correlationId` (camelCase, como `traceId`/`spanId` do Micrometer), nome configurável em `context-aware.correlation.mdc-key`. Sem prefixo global por enquanto; reavaliar na feature 3, quando houver mais de uma chave própria. **Encerrado na feature 3 (F3.11, 2026-12-07):** sem prefixo. A chave de cada campo de contexto no MDC é o próprio nome do campo, em kebab-case minúsculo, o mesmo de `context-aware.fields.<nome>` e de `@ContextField("<nome>")` (ex.: `%X{end-to-end-id}`), sem conversão. As colisões com a `mdc-key`, `traceId`, `spanId` e `correlation.fields` do tracing são recusadas na inicialização.
3. ~~Headers padrão~~ **Decidido (2026-11-29):** um único header, configurável em `context-aware.correlation.header`, padrão `X-Correlation-Id`. `X-Request-Id` **não** é aceito como alias (Request ID ≠ Correlation ID, ver `GLOSSARY.md`). Lista de headers aceitos rejeitada por ora; pode ser acrescentada depois sem quebrar compatibilidade.
4. ~~ID inválido recebido~~ **Decidido (2026-11-29):** gera UUID novo (ADR-0005) e registra em **DEBUG** o motivo (formato inválido, tamanho excedido, caractere de controle), **nunca o valor recebido**. O log sai depois de o novo ID estar no contexto. Quando a configuração não confia em IDs externos, o descarte é esperado e não gera log. WARN rejeitado por risco de inundação; métrica de rejeições fica para quando houver Micrometer Metrics.
5. ~~Devolver o ID na resposta~~ **Decidido (2026-11-29):** ligado por padrão (`context-aware.correlation.return-in-response=true`), com o mesmo nome do header de entrada. O header é gravado **antes** de seguir pela cadeia de filtros, para estar presente em 4xx/5xx, exceções e rejeições de segurança. Se a aplicação gravar o mesmo header, prevalece o valor dela; a biblioteca não sobrescreve.
6. ~~Onde fica o adaptador `mdc`~~ **Decidido (2026-11-29):** no `observability-spring-boot-starter`, como na tabela do §4. Uma regra ArchUnit garante que `observability-core` não depende de `org.slf4j` (ADR-0001). Módulo `observability-slf4j` só quando houver consumidor fora do Spring; como o adaptador é interno, extraí-lo depois não quebra contrato.
7. ~~Chave do `HMAC`~~ **Decidido (2026-11-29):** propriedade `context-aware.security.hmac.key`, resolvida pelo `Environment` do Spring (variável de ambiente, Secret, Vault…), nunca em arquivo versionado nem em log. Falha na inicialização se algum campo usar `HMAC` sem chave ou com chave < 32 bytes. Algoritmo fixo HMAC-SHA256. SPI de chave rejeitado por ora (ADR-0003); rotação fora de escopo, declarada como limitação. Detalhamento na spec da feature 3. **Complemento da feature 3 (F3.17, 2026-12-08):** a chave é lida em Base64 padrão e precisa ter pelo menos 32 bytes decodificados (ex.: `openssl rand -base64 32`). É exigida quando algum campo tem `HMAC` e, se presente, é validada mesmo sem campo `HMAC`. Base64 inválido, chave curta ou ausente quando exigida impedem a inicialização, com mensagem que nomeia a propriedade e o motivo, nunca o valor.
