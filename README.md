# context-aware-observability
A Spring Boot Starter for context-aware observability, providing automatic correlation ID management, business context extraction, MDC lifecycle management, and secure context propagation across distributed systems.

> **Prova de conceito.** Esta versão (`0.1.0-SNAPSHOT`) entrega as features 1 e 2: o Correlation ID de ponta a ponta numa aplicação Spring MVC, com escopo de contexto seguro, e a propagação desse ID nas chamadas HTTP de saída pelo `RestClient`. Extração de contexto de negócio e execução assíncrona são features seguintes (`docs/architecture.md` §8).

## O que o starter faz

Adicionando só a dependência, sem escrever código:

- cada requisição Spring MVC recebe um Correlation ID, gerado como UUID v4 ou, se você confiar na origem, preservado do header recebido;
- o ID vai para o MDC durante o processamento síncrono da requisição, e todas as linhas de log da requisição o trazem;
- o cliente recebe o mesmo ID no header de resposta, inclusive em erros (4xx, 5xx e as recusas 401/403 do Spring Security);
- ao fim da requisição, o contexto e o valor anterior da chave no MDC são restaurados, inclusive após exceção. O ID não vaza para a próxima requisição atendida pela mesma thread;
- o starter só altera a própria chave do MDC. Nunca chama `MDC.clear()`, então `traceId` e `spanId` do Micrometer Tracing continuam nos logs;
- as chamadas feitas pelo `RestClient` criado a partir do `RestClient.Builder` auto-configurado levam o mesmo ID no header de correlação, e o serviço chamado mostra nos logs o mesmo `correlationId` do chamador.

## Requisitos

- Java 25 e Spring Boot 4.1.x.
- Aplicação web servlet (Spring MVC). Em outros tipos de aplicação, o starter não registra nada.
- Para a propagação de saída: `spring-boot-starter-restclient` na aplicação. Sem ele, o starter não registra nada da propagação, e o resto funciona igual.

## Instalação

O starter ainda não está publicado num repositório Maven (publicação fora do escopo da POC). Neste repositório, um módulo o usa como dependência de projeto, como fazem os exemplos:

```kotlin
dependencies {
    implementation(project(":observability-spring-boot-starter"))
    // Só para a propagação de saída pelo RestClient:
    implementation("org.springframework.boot:spring-boot-starter-restclient")
}
```

Coordenadas do artefato: `io.github.fcamargosribeiro:observability-spring-boot-starter:0.1.0-SNAPSHOT`.

Para exibir o ID nos logs, inclua a chave do MDC no formato de log. Os exemplos mostram também o `traceId` do Micrometer Tracing. Em `application.properties`:

```properties
logging.pattern.console=%d{HH:mm:ss.SSS} %-5level [correlationId=%X{correlationId:-} traceId=%X{traceId:-}] %logger{36} - %msg%n
```

## Exemplo: `payment-service` chamando `account-service`

Dois serviços com dados fictícios, sem nenhum código de correlação:

- `samples/payment-service` (porta 8080) é o serviço de **borda**: consulta um pagamento Pix e, para isso, consulta a conta recebedora no `account-service` pelo `RestClient` do builder auto-configurado;
- `samples/account-service` (porta 8081) é um serviço **interno**: só recebe tráfego do `payment-service`, então confia no Correlation ID recebido (`trust-inbound=true`).

Os dois usam Micrometer Tracing com o bridge OpenTelemetry, sem exporter: o `traceId` aparece nos logs, e nada é enviado para fora. A URL do `account-service` vem da propriedade `account-service.base-url` do `payment-service`, com padrão `http://localhost:8081`.

Suba cada serviço num terminal, primeiro o `account-service`. O `payment-service` depende dele: sem o `account-service` no ar, a consulta responde 500.

```bash
./gradlew :samples:account-service:run          # Linux / macOS
.\gradlew.bat :samples:account-service:run      # Windows (PowerShell)
```

```bash
./gradlew :samples:payment-service:run          # Linux / macOS
.\gradlew.bat :samples:payment-service:run      # Windows (PowerShell)
```

Faça a chamada:

```bash
curl -i http://localhost:8080/pix/payments/E00000000202612061200FAKE0000001
```

A resposta traz o Correlation ID gerado pela borda:

```text
HTTP/1.1 200
X-Correlation-Id: b2776c06-55d8-4acb-91e9-a66d62eb035a
Content-Type: application/json

{"endToEndId":"E00000000202612061200FAKE0000001","amount":150.00,"status":"SETTLED","receiverAccount":{"accountId":"0001-123456","status":"ACTIVE"}}
```

A linha do `payment-service` e a do `account-service` trazem o mesmo `correlationId` e o mesmo `traceId`:

```text
22:18:40.682 INFO  [correlationId=b2776c06-55d8-4acb-91e9-a66d62eb035a traceId=cabde1a9c70c1874faec17186869d1bd] i.g.f.s.payment.PixPaymentController - Pix payment queried
```

```text
22:18:40.776 INFO  [correlationId=b2776c06-55d8-4acb-91e9-a66d62eb035a traceId=cabde1a9c70c1874faec17186869d1bd] i.g.f.s.account.AccountController - Account queried
```

Filtrando por esse `correlationId`, você encontra todas as linhas do fluxo nos dois serviços.

### Serviço de borda (padrão): o ID recebido é ignorado

Com a configuração padrão, o serviço se comporta como borda: qualquer `X-Correlation-Id` recebido é descartado e um UUID novo é gerado. Todo fluxo que entra na sua rede começa com um ID gerado por você (ADR-0005). O ID descartado também não segue para o `account-service`: a chamada de saída leva o ID novo.

```bash
curl -i -H "X-Correlation-Id: pedido-123" http://localhost:8080/pix/payments/E00000000202612061200FAKE0000001
```

```text
X-Correlation-Id: 813b2043-1a48-4f6c-9251-c6f3b507bc80
```

```text
22:18:40.925 INFO  [correlationId=813b2043-1a48-4f6c-9251-c6f3b507bc80 traceId=3438e0dd7ac8617bbfd5c16baf9d8385] i.g.f.s.account.AccountController - Account queried
```

### Serviço interno: preservar um ID válido

Num serviço que só recebe tráfego de origem confiável, ligue `trust-inbound`, como faz o `account-service`:

```properties
context-aware.correlation.trust-inbound=true
```

Um ID válido é preservado, na resposta e no log. Chamando o `account-service` diretamente:

```bash
curl -i -H "X-Correlation-Id: pedido-123" http://localhost:8081/accounts/0001-123456
```

```text
X-Correlation-Id: pedido-123
```

```text
22:19:36.219 INFO  [correlationId=pedido-123 traceId=afd8f75235297a1ce4e1f10d91718b49] i.g.f.s.account.AccountController - Account queried
```

Um ID inválido é trocado por um UUID novo. O motivo da rejeição sai em DEBUG no logger `io.github.fcamargosribeiro.observability`, já com o novo ID e sem o valor recebido:

```bash
curl -i -H "X-Correlation-Id: pedido 123" http://localhost:8081/accounts/0001-123456
```

```text
X-Correlation-Id: aa58da71-22fd-44fc-9f0d-928f5a553835
```

Com `trust-inbound=true`, o valor recebido só é aceito se for **um único** valor que case integralmente com `[A-Za-z0-9._-]{1,128}`. São rejeitados:

- caracteres de controle e quebras de linha;
- mais de 128 caracteres;
- qualquer caractere fora do formato, inclusive espaços internos;
- header repetido, inclusive repetição numa só linha separada por vírgula.

Um header ausente ou vazio gera um ID novo sem diagnóstico.

**`trust-inbound=true` também vale para a saída.** Com a propagação ligada, o ID aceito na entrada segue em todas as chamadas do `RestClient`, inclusive para terceiros (ADR-0008). Se o chamador puder colocar no ID algo que não deva sair da sua rede, mantenha o serviço como borda.

## Propagação de saída

Em cada chamada feita por um `RestClient` criado a partir do `RestClient.Builder` auto-configurado, o starter lê o contexto de execução daquele momento:

- se a chamada já tem o header de correlação, definido pelo seu código, o seu valor prevalece e sai uma única vez, mesmo vazio. A comparação do nome não distingue maiúsculas e minúsculas;
- senão, se há um Correlation ID no contexto, o starter grava esse ID, o mesmo dos logs;
- senão, a chamada sai sem o header, sem log.

O nome do header de saída é o mesmo da entrada (`context-aware.correlation.header`). Dentro de um escopo aninhado aberto pela API do core, as chamadas levam o ID do escopo; depois que ele fecha, voltam a levar o anterior. Uma chamada feita fora de requisição, ou depois que o escopo da requisição fechou, sai sem o header, mesmo com um span de tracing ativo.

Use o builder injetado:

```java
@Service
class AccountClient {

    private final RestClient restClient;

    AccountClient(RestClient.Builder builder) {
        this.restClient = builder.baseUrl("http://localhost:8081").build();
    }
}
```

**Clientes cobertos:** só o `RestClient` criado a partir do `RestClient.Builder` auto-configurado pelo Spring Boot.

**Clientes não cobertos:** `RestClient.create()`, um `RestClient.builder()` montado à mão, `RestTemplate`, `WebClient`, OpenFeign e o `HttpClient` do JDK. Chamadas por eles não levam o ID.

**Interceptor próprio:** um interceptor seu registrado no builder injetado (`builder.requestInterceptor(...)`) roda depois do do starter. Um interceptor registrado por um `RestClientCustomizer` seu pode rodar antes; nesse caso, se ele definir o header de correlação, o starter preserva esse valor. Para trocar o valor do header de correlação, use `request.getHeaders().set(...)`. Com `add(...)`, a chamada sai com dois valores, o do starter e o seu, e o serviço chamado com `trust-inbound=true` rejeita a entrada por repetição.

**Tracing:** o Micrometer continua responsável pelo `traceparent` e pelo baggage. O starter não lê, grava nem remove nada do baggage, e a propagação funciona igual sem tracer.

**Colisão do header com o baggage.** Com a propagação ligada, a aplicação não sobe se o nome do header de correlação constar em `management.tracing.baggage.remote-fields` ou em `management.tracing.baggage.correlation.fields`, comparando sem distinguir caixa. O ID teria dois caminhos, e o do baggage não passa pela política de confiança. A mensagem nomeia as duas propriedades:

```text
java.lang.IllegalStateException: context-aware.correlation.header (X-Correlation-Id) must not be listed in management.tracing.baggage.remote-fields: the Correlation ID is propagated only by the starter interceptor (ADR-0009). Remove it from management.tracing.baggage.remote-fields.
```

**Chave do MDC em `correlation.fields`.** Com o starter habilitado, a aplicação também não sobe se a chave do MDC do starter (`context-aware.correlation.mdc-key`, padrão `correlationId`) constar em `management.tracing.baggage.correlation.fields`, comparando sem distinguir caixa. O Micrometer gravaria nessa chave do MDC o valor recebido no header W3C `baggage`, e os logs mostrariam um ID que não passou pela política de confiança. Essa verificação vale **também com a propagação desligada**, porque protege os logs da entrada:

```text
java.lang.IllegalStateException: context-aware.correlation.mdc-key (correlationId) must not be listed in management.tracing.baggage.correlation.fields: the tracer would write the inbound baggage value into it, bypassing the trust policy (ADR-0005, ADR-0009). Remove it from management.tracing.baggage.correlation.fields.
```

**Desligar só a propagação:** `context-aware.propagation.enabled=false`. Nenhum interceptor é instalado e a verificação de colisão do header não roda; a da chave do MDC continua. A entrada, a resposta e os logs ficam como antes.

> **Atenção:** com a propagação desligada, se você listar o nome do header de correlação em `remote-fields`, o tracer volta a propagar o valor **recebido** sem nenhuma validação, inclusive um ID que a política de confiança descartou. Essa configuração passa a ser sua.

## Propriedades

| Propriedade | Padrão | Descrição |
|---|---|---|
| `context-aware.enabled` | `true` | Liga ou desliga o starter inteiro. Desligado, nenhum bean dele é registrado e as validações não rodam. Aceita as grafias do Spring (`true/on/yes/1`, `false/off/no/0`) |
| `context-aware.correlation.header` | `X-Correlation-Id` | Header lido na entrada, devolvido na resposta e enviado nas chamadas de saída |
| `context-aware.correlation.mdc-key` | `correlationId` | Chave do MDC em que o ID é projetado |
| `context-aware.correlation.return-in-response` | `true` | Devolve o ID no header de resposta |
| `context-aware.correlation.trust-inbound` | `false` | Preserva um ID válido recebido. Desligado, sempre gera um novo |
| `context-aware.propagation.enabled` | `true` | Propaga o ID nas chamadas do `RestClient` do builder auto-configurado. Desligada, a verificação de colisão do header com o baggage também não roda; a da chave do MDC continua |

As propriedades têm metadata de configuração, então a IDE oferece autocomplete e documentação.

**Validação na inicialização.** Com o starter habilitado, a aplicação não sobe, e a mensagem nomeia a propriedade, quando:

- `header` está em branco ou não é um nome de header HTTP válido (token da RFC 9110);
- `mdc-key` está em branco, tem espaço nas pontas ou caractere de controle, ou é `traceId` ou `spanId`, reservadas ao tracing;
- com a propagação ligada, `header` consta em `management.tracing.baggage.remote-fields` ou `management.tracing.baggage.correlation.fields`;
- `mdc-key` consta em `management.tracing.baggage.correlation.fields`, com a propagação ligada ou desligada.

## Uso no código

O Correlation ID atual pode ser lido sem depender do MDC, pela API do core:

```java
import io.github.fcamargosribeiro.observability.context.api.ContextScope;
import io.github.fcamargosribeiro.observability.context.api.ExecutionContext;

String id = ExecutionContext.current().correlationId().orElse("none");
```

Para um trecho com outro ID dentro de uma requisição, abra um escopo aninhado. Ao fechá-lo, o contexto e o MDC anteriores voltam, inclusive com exceção:

```java
try (ContextScope scope = ExecutionContext.current().withCorrelationId("lote-42").open()) {
    // logs aqui saem com correlationId=lote-42, e as chamadas do RestClient levam lote-42
}
// logs e chamadas aqui voltam ao ID da requisição
```

O ID passado a `withCorrelationId` segue a mesma regra de formato de um ID recebido: até 128 caracteres de `[A-Za-z0-9._-]`, sem vazio e sem caractere de controle. Com `null`, o método lança `NullPointerException`; com um valor fora da regra (por exemplo `pedido 123`), `IllegalArgumentException`, com uma mensagem que nomeia o motivo sem repetir o valor. O contexto não é criado, e o escopo ativo continua o anterior.

A projeção no MDC vale só dentro de uma requisição atendida pelo filtro do starter: o escopo aninhado herda do escopo da requisição o adaptador que grava o MDC. Fora de uma requisição (um `@Scheduled`, um `CommandLineRunner`, uma thread de inicialização), um escopo aberto pela API do core carrega o ID, que `ExecutionContext.current()` devolve e que as chamadas do `RestClient` levam, mas os logs saem **sem** `correlationId`.

Feche o escopo na mesma thread que o abriu.

## Convivência com o que a aplicação já tem

- **Header gravado pela aplicação:** se o seu código substituir o mesmo header na resposta (`response.setHeader(...)` ou `ResponseEntity.ok().header(...)`), o seu valor prevalece e o cliente recebe um único header. Com `response.addHeader(...)`, o valor é acrescentado e o cliente recebe dois: o do starter e o seu.
- **Spring Security:** o filtro de correlação roda antes da segurança. As recusas 401 e 403 também trazem o header.
- **Micrometer Tracing:** o filtro roda dentro do span HTTP, na ordem `Ordered.HIGHEST_PRECEDENCE + 2`, logo depois da observação HTTP. `traceId` e `spanId` continuam nos logs. Se você personalizar a ordem dos filtros, preserve essa relação.
- **Spring Security com tracing:** com a observação do Spring Security ativa, a segurança abre spans próprios entre o filtro e o controller. Os logs do controller trazem o mesmo `traceId`, mas o `spanId` do span da segurança. O starter não altera spans.

## Limitações

- **Só processamento síncrono.** O ID não acompanha troca de thread: `@Async`, MVC assíncrono (`DeferredResult`, `Callable`, `SseEmitter`) e executores próprios ficam sem o ID, nos logs e nas chamadas de saída (feature 5).
- **Só Spring MVC servlet.** WebFlux, Kafka e outros transportes não são atendidos.
- **Só o `RestClient` do builder auto-configurado propaga.** Veja os clientes não cobertos em "Propagação de saída".
- **Chave homônima no `baggage` W3C recebido.** Se a entrada trouxer o header W3C `baggage` com uma chave igual ao nome do header de correlação (por exemplo `baggage: X-Correlation-Id=forjado`), o propagador do tracer a reenvia dentro de `baggage` nas chamadas de saída. O header de correlação dedicado sai certo, com o ID dos logs; o starter não remove nem reescreve baggage (ADR-0009).
- **Stack trace do contêiner sem o ID.** Numa exceção não tratada, a linha em que o Tomcat registra o stack trace ("Servlet.service() ... threw exception") sai sem `correlationId`, porque é emitida entre o fim do escopo da requisição e o encaminhamento para a página de erro. Os logs da aplicação, os da página de erro e o header do 500 trazem o ID. Para ligar o stack trace ao ID, registre a exceção enquanto a requisição está em andamento, por exemplo num `@ControllerAdvice`.
- O formato aceito de ID recebido é fixo e há um único header de correlação, o mesmo na entrada e na saída. `X-Request-Id` não é aceito como alias, porque Request ID e Correlation ID são coisas diferentes (`GLOSSARY.md`).

## Build e testes

```bash
./gradlew check          # Linux / macOS
.\gradlew.bat check      # Windows (PowerShell)
```

## Documentação

- `docs/architecture.md`: componentes, fronteiras e decisões.
- `docs/adr/`: registros de decisão.
- `GLOSSARY.md`: termos do domínio (Correlation ID, Request ID, Trace ID, contexto de execução, escopo).
- `CODING_STANDARDS.md`: padrões de código e de testes.
