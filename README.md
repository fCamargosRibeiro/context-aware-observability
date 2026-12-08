# context-aware-observability
A Spring Boot Starter for context-aware observability, providing automatic correlation ID management, business context extraction, MDC lifecycle management, and secure context propagation across distributed systems.

> **Prova de conceito.** Esta versão (`0.1.0-SNAPSHOT`) entrega a feature 1: o Correlation ID de ponta a ponta numa aplicação Spring MVC, com escopo de contexto seguro. Propagação para outros serviços, extração de contexto de negócio e execução assíncrona são features seguintes (`docs/architecture.md` §8).

## O que o starter faz

Adicionando só a dependência, sem escrever código:

- cada requisição Spring MVC recebe um Correlation ID, gerado como UUID v4 ou, se você confiar na origem, preservado do header recebido;
- o ID vai para o MDC durante o processamento síncrono da requisição, e todas as linhas de log da requisição o trazem;
- o cliente recebe o mesmo ID no header de resposta, inclusive em erros (4xx, 5xx e as recusas 401/403 do Spring Security);
- ao fim da requisição, o contexto e o valor anterior da chave no MDC são restaurados, inclusive após exceção. O ID não vaza para a próxima requisição atendida pela mesma thread;
- o starter só altera a própria chave do MDC. Nunca chama `MDC.clear()`, então `traceId` e `spanId` do Micrometer Tracing continuam nos logs.

## Requisitos

- Java 25 e Spring Boot 4.1.x.
- Aplicação web servlet (Spring MVC). Em outros tipos de aplicação, o starter não registra nada.

## Instalação

O starter ainda não está publicado num repositório Maven (publicação fora do escopo da POC). Neste repositório, um módulo o usa como dependência de projeto, como faz o exemplo:

```kotlin
dependencies {
    implementation(project(":observability-spring-boot-starter"))
}
```

Coordenadas do artefato: `io.github.fcamargosribeiro:observability-spring-boot-starter:0.1.0-SNAPSHOT`.

Para exibir o ID nos logs, inclua a chave do MDC no formato de log. Exemplo, em `application.properties`:

```properties
logging.pattern.console=%d{HH:mm:ss.SSS} %-5level [correlationId=%X{correlationId:-}] %logger{36} - %msg%n
```

## Exemplo: `payment-service`

`samples/payment-service` é um serviço com dados fictícios de Pix. O controller só registra uma linha de log, sem nenhum código de correlação.

Suba o serviço (porta 8080):

```bash
./gradlew :samples:payment-service:run          # Linux / macOS
.\gradlew.bat :samples:payment-service:run      # Windows (PowerShell)
```

Faça a chamada:

```bash
curl -i http://localhost:8080/pix/payments/E00000000202612061200FAKE0000001
```

A resposta traz o Correlation ID gerado:

```text
HTTP/1.1 200
X-Correlation-Id: c15aae1f-5753-4db8-a00e-50e9eabc905a
Content-Type: application/json

{"endToEndId":"E00000000202612061200FAKE0000001","amount":150.00,"status":"SETTLED"}
```

E a linha de log do endpoint traz o mesmo ID:

```text
13:25:13.690 INFO  [correlationId=c15aae1f-5753-4db8-a00e-50e9eabc905a] i.g.f.s.payment.PixPaymentController - Pix payment queried
```

### Serviço de borda (padrão): o ID recebido é ignorado

Com a configuração padrão, o serviço se comporta como borda: qualquer `X-Correlation-Id` recebido é descartado e um UUID novo é gerado. Todo fluxo que entra na sua rede começa com um ID gerado por você (ADR-0005).

```bash
curl -i -H "X-Correlation-Id: pedido-123" http://localhost:8080/pix/payments/E00000000202612061200FAKE0000001
```

```text
X-Correlation-Id: 85fb0ae8-5ea4-4595-b868-87e6b7ff18cb
```

### Serviço interno: preservar um ID válido

Num serviço que só recebe tráfego de origem confiável, ligue `trust-inbound`:

```bash
./gradlew :samples:payment-service:run --args="--context-aware.correlation.trust-inbound=true"          # Linux / macOS
.\gradlew.bat :samples:payment-service:run --args="--context-aware.correlation.trust-inbound=true"      # Windows (PowerShell)
```

Um ID válido é preservado, na resposta e no log:

```bash
curl -i -H "X-Correlation-Id: pedido-123" http://localhost:8080/pix/payments/E00000000202612061200FAKE0000001
```

```text
X-Correlation-Id: pedido-123
```

```text
13:25:27.704 INFO  [correlationId=pedido-123] i.g.f.s.payment.PixPaymentController - Pix payment queried
```

Um ID inválido é trocado por um UUID novo. O motivo da rejeição sai em DEBUG no logger `io.github.fcamargosribeiro.observability`, já com o novo ID e sem o valor recebido:

```bash
curl -i -H "X-Correlation-Id: pedido 123" http://localhost:8080/pix/payments/E00000000202612061200FAKE0000001
```

```text
X-Correlation-Id: f3d26644-f3f0-490c-bfe1-a9844c10e632
```

Com `trust-inbound=true`, o valor recebido só é aceito se for **um único** valor que case integralmente com `[A-Za-z0-9._-]{1,128}`. São rejeitados:

- caracteres de controle e quebras de linha;
- mais de 128 caracteres;
- qualquer caractere fora do formato, inclusive espaços internos;
- header repetido, inclusive repetição numa só linha separada por vírgula.

Um header ausente ou vazio gera um ID novo sem diagnóstico.

## Propriedades

| Propriedade | Padrão | Descrição |
|---|---|---|
| `context-aware.enabled` | `true` | Liga ou desliga o starter inteiro. Desligado, nenhum bean dele é registrado e as validações não rodam. Aceita as grafias do Spring (`true/on/yes/1`, `false/off/no/0`) |
| `context-aware.correlation.header` | `X-Correlation-Id` | Header lido na entrada e devolvido na resposta |
| `context-aware.correlation.mdc-key` | `correlationId` | Chave do MDC em que o ID é projetado |
| `context-aware.correlation.return-in-response` | `true` | Devolve o ID no header de resposta |
| `context-aware.correlation.trust-inbound` | `false` | Preserva um ID válido recebido. Desligado, sempre gera um novo |

As propriedades têm metadata de configuração, então a IDE oferece autocomplete e documentação.

**Validação na inicialização.** Com o starter habilitado, a aplicação não sobe, e a mensagem nomeia a propriedade, quando:

- `header` está em branco ou não é um nome de header HTTP válido (token da RFC 9110);
- `mdc-key` está em branco, tem espaço nas pontas ou caractere de controle, ou é `traceId` ou `spanId`, reservadas ao tracing.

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
    // logs aqui saem com correlationId=lote-42
}
// logs aqui voltam ao ID da requisição
```

O ID passado a `withCorrelationId` segue a mesma regra de formato de um ID recebido: até 128 caracteres de `[A-Za-z0-9._-]`, sem vazio e sem caractere de controle. Com `null`, o método lança `NullPointerException`; com um valor fora da regra (por exemplo `pedido 123`), `IllegalArgumentException`, com uma mensagem que nomeia o motivo sem repetir o valor. O contexto não é criado, e o escopo ativo continua o anterior.

A projeção no MDC vale só dentro de uma requisição atendida pelo filtro do starter: o escopo aninhado herda do escopo da requisição o adaptador que grava o MDC. Fora de uma requisição (um `@Scheduled`, um `CommandLineRunner`, uma thread de inicialização), um escopo aberto pela API do core carrega o ID, que `ExecutionContext.current()` devolve, mas os logs saem **sem** `correlationId`.

Feche o escopo na mesma thread que o abriu.

## Convivência com o que a aplicação já tem

- **Header gravado pela aplicação:** se o seu código substituir o mesmo header na resposta (`response.setHeader(...)` ou `ResponseEntity.ok().header(...)`), o seu valor prevalece e o cliente recebe um único header. Com `response.addHeader(...)`, o valor é acrescentado e o cliente recebe dois: o do starter e o seu.
- **Spring Security:** o filtro de correlação roda antes da segurança. As recusas 401 e 403 também trazem o header.
- **Micrometer Tracing:** o filtro roda dentro do span HTTP, na ordem `Ordered.HIGHEST_PRECEDENCE + 2`, logo depois da observação HTTP. `traceId` e `spanId` continuam nos logs. Se você personalizar a ordem dos filtros, preserve essa relação.
- **Spring Security com tracing:** com a observação do Spring Security ativa, a segurança abre spans próprios entre o filtro e o controller. Os logs do controller trazem o mesmo `traceId`, mas o `spanId` do span da segurança. O starter não altera spans.

## Limitações

- **Só processamento síncrono.** O ID não acompanha troca de thread: `@Async`, MVC assíncrono (`DeferredResult`, `Callable`, `SseEmitter`) e executores próprios ficam sem o ID (feature 5).
- **Só Spring MVC servlet.** WebFlux, Kafka e outros transportes não são atendidos.
- **Sem propagação de saída.** Chamadas a outros serviços ainda não levam o ID (feature 2).
- **Stack trace do contêiner sem o ID.** Numa exceção não tratada, a linha em que o Tomcat registra o stack trace ("Servlet.service() ... threw exception") sai sem `correlationId`, porque é emitida entre o fim do escopo da requisição e o encaminhamento para a página de erro. Os logs da aplicação, os da página de erro e o header do 500 trazem o ID. Para ligar o stack trace ao ID, registre a exceção enquanto a requisição está em andamento, por exemplo num `@ControllerAdvice`.
- O formato aceito de ID recebido é fixo e há um único header de correlação. `X-Request-Id` não é aceito como alias, porque Request ID e Correlation ID são coisas diferentes (`GLOSSARY.md`).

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
