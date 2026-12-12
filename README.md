# context-aware-observability
A Spring Boot Starter for context-aware observability, providing automatic correlation ID management, business context extraction, MDC lifecycle management, and secure context propagation across distributed systems.

> **Prova de conceito.** Esta versão (`0.1.0-SNAPSHOT`) entrega as features 1 e 2 e a primeira parte da feature 3: o Correlation ID de ponta a ponta numa aplicação Spring MVC, com escopo de contexto seguro, a propagação desse ID nas chamadas HTTP de saída pelo `RestClient` e a extração segura de identificadores de negócio para os logs. A propagação desses identificadores para outros serviços e a execução assíncrona são features seguintes (`docs/architecture.md` §8).

## O que o starter faz

Adicionando só a dependência, sem escrever código:

- cada requisição Spring MVC recebe um Correlation ID, gerado como UUID v4 ou, se você confiar na origem, preservado do header recebido;
- o ID vai para o MDC durante o processamento síncrono da requisição, e todas as linhas de log da requisição o trazem;
- o cliente recebe o mesmo ID no header de resposta, inclusive em erros (4xx, 5xx e as recusas 401/403 do Spring Security);
- ao fim da requisição, o contexto e o valor anterior da chave no MDC são restaurados, inclusive após exceção. O ID não vaza para a próxima requisição atendida pela mesma thread;
- o starter só altera a própria chave do MDC. Nunca chama `MDC.clear()`, então `traceId` e `spanId` do Micrometer Tracing continuam nos logs;
- as chamadas feitas pelo `RestClient` criado a partir do `RestClient.Builder` auto-configurado levam o mesmo ID no header de correlação, e o serviço chamado mostra nos logs o mesmo `correlationId` do chamador.

Declarando campos de contexto na configuração, ainda sem código de MDC:

- identificadores de negócio lidos de headers e do body da requisição vão para o MDC, cada um com uma política: em claro, mascarado, como código HMAC ou descartado;
- o valor original de um campo mascarado ou com HMAC não vai para o log, nem fica guardado no contexto de execução;
- um valor inválido é omitido, e uma configuração perigosa impede a inicialização.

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

- `samples/payment-service` (porta 8080) é o serviço de **borda**: consulta um pagamento Pix e, para isso, consulta a conta recebedora no `account-service` pelo `RestClient` do builder auto-configurado. Também recebe pedidos de pagamento Pix, usados em "Campos de contexto";
- `samples/account-service` (porta 8081) é um serviço **interno**: só recebe tráfego do `payment-service`, então confia no Correlation ID recebido (`trust-inbound=true`).

Os dois usam Micrometer Tracing com o bridge OpenTelemetry, sem exporter: o `traceId` aparece nos logs, e nada é enviado para fora. A URL do `account-service` vem da propriedade `account-service.base-url` do `payment-service`, com padrão `http://localhost:8081`.

Suba cada serviço num terminal, primeiro o `account-service`. O `payment-service` depende dele: sem o `account-service` no ar, a consulta responde 500.

```bash
./gradlew :samples:account-service:run          # Linux / macOS
.\gradlew.bat :samples:account-service:run      # Windows (PowerShell)
```

O `payment-service` declara um campo com `HMAC` e só sobe com a chave do HMAC na variável de ambiente `CONTEXT_AWARE_SECURITY_HMAC_KEY`. Gere uma chave e passe-a só ao processo, sem gravá-la em arquivo:

```bash
# Linux / macOS
CONTEXT_AWARE_SECURITY_HMAC_KEY="$(openssl rand -base64 32)" ./gradlew :samples:payment-service:run
```

```powershell
# Windows (PowerShell)
$env:CONTEXT_AWARE_SECURITY_HMAC_KEY = openssl rand -base64 32
.\gradlew.bat :samples:payment-service:run
```

No PowerShell, a variável fica na sessão do terminal; feche-o ou rode `Remove-Item Env:CONTEXT_AWARE_SECURITY_HMAC_KEY` ao terminar.

Faça a chamada:

```bash
curl -i http://localhost:8080/pix/payments/E00000000202612061200FAKE0000001
```

A resposta traz o Correlation ID gerado pela borda:

```text
HTTP/1.1 200
X-Correlation-Id: b4888fe6-d0ae-48d2-a95b-bf6e2b6a3556
Content-Type: application/json

{"endToEndId":"E00000000202612061200FAKE0000001","amount":150.00,"status":"SETTLED","receiverAccount":{"accountId":"0001-123456","status":"ACTIVE"}}
```

A linha do `payment-service` e a do `account-service` trazem o mesmo `correlationId` e o mesmo `traceId`:

```text
09:34:29.486 INFO  [correlationId=b4888fe6-d0ae-48d2-a95b-bf6e2b6a3556 traceId=088e3384deb3403d988c568788334bff channel-id= end-to-end-id= pix-key= payer-document=] i.g.f.s.payment.PixPaymentController - Pix payment queried
```

```text
09:34:29.529 INFO  [correlationId=b4888fe6-d0ae-48d2-a95b-bf6e2b6a3556 traceId=088e3384deb3403d988c568788334bff] i.g.f.s.account.AccountController - Account queried
```

Filtrando por esse `correlationId`, você encontra todas as linhas do fluxo nos dois serviços.

As chaves dos campos de contexto saem vazias na linha do `payment-service`, porque a consulta não traz nenhum campo declarado (veja "Campos de contexto").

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

## Campos de contexto

Um campo de contexto é um identificador de negócio que o starter coloca no MDC, sob o nome do campo, durante a requisição. Cada campo é declarado num único lugar, em `context-aware.fields.<nome>`, com uma política e, se vier de um header, o nome do header. Campo não declarado não é extraído.

### Declarar um campo

O `payment-service` declara quatro campos:

```properties
context-aware.fields.channel-id.header=X-Channel-Id
context-aware.fields.channel-id.policy=ALLOW
context-aware.fields.end-to-end-id.policy=ALLOW
context-aware.fields.payer-document.policy=HMAC
context-aware.fields.pix-key.policy=MASK
```

Um campo tem uma fonte só:

- **com `header`**, o valor vem desse header. Dois campos podem ler o mesmo header;
- **sem `header`**, o valor vem de um componente do record do `@RequestBody` anotado com `@ContextField("<nome>")`:

```java
record PixPaymentRequest(
        @ContextField("end-to-end-id") String endToEndId,
        @ContextField("payer-document") String payerDocument,
        @ContextField("pix-key") String pixKey,
        BigDecimal amount) {}
```

O componente sem anotação (`amount`) não vai para o log. Um `@ContextField` com um nome que não está na configuração também não: a decisão de registrar um dado fica na configuração, não no código.

O nome do campo é o mesmo na configuração, em `@ContextField` e como chave do MDC, sem prefixo nem conversão. Ele segue o kebab-case minúsculo: começa por letra e só tem letras minúsculas, dígitos e `-`. Para exibir os campos, inclua as chaves no formato de log, como faz o exemplo:

```properties
logging.pattern.console=%d{HH:mm:ss.SSS} %-5level [correlationId=%X{correlationId:-} traceId=%X{traceId:-} channel-id=%X{channel-id:-} end-to-end-id=%X{end-to-end-id:-} pix-key=%X{pix-key:-} payer-document=%X{payer-document:-}] %logger{36} - %msg%n
```

Os componentes aceitos são `String`, `int`, `long` e seus wrappers, `BigInteger`, `UUID` e `enum` (pelo `name()`). Um componente `null` conta como ausente.

### Políticas

| Política | O que vai para o log | Valor aceito |
|---|---|---|
| `ALLOW` | o valor como chegou | de 1 a 128 caracteres de `[A-Za-z0-9._-]` |
| `MASK` | `***` seguido dos 4 últimos caracteres, ou só `***` com menos de 8 caracteres | o mesmo de `ALLOW` |
| `HMAC` | os 16 primeiros bytes do HMAC-SHA256 do valor, em 32 caracteres hexadecimais minúsculos | de 1 a 256 caracteres, sem caractere de controle, inclusive espaços, `@` e `+` |
| `DROP` | nada: o campo não é extraído | nenhum |

A política é aplicada na extração. O contexto de execução e o MDC só guardam o resultado: o valor original de um campo `MASK` ou `HMAC` não fica em lugar nenhum depois da extração.

### Exemplo: `POST /pix/payments`

Com o `payment-service` no ar, com a chave do HMAC (veja "Exemplo" acima):

```bash
curl -i -X POST http://localhost:8080/pix/payments \
  -H "Content-Type: application/json" \
  -H "X-Channel-Id: mobile" \
  -d '{"endToEndId":"E00000000202612061200FAKE0000002","payerDocument":"12345678901","pixKey":"0b3c2f9e-6d1a-4c8e-9f2b-7a5d4e3c2b1a","amount":150.00}'
```

```text
HTTP/1.1 202
X-Correlation-Id: 587b297f-6c85-4254-ad14-a64696cd0a2f
Content-Type: application/json

{"endToEndId":"E00000000202612061200FAKE0000002","status":"ACCEPTED"}
```

A linha do endpoint traz o canal e o identificador do pagamento em claro, a chave Pix mascarada e o código HMAC do documento:

```text
09:26:05.736 INFO  [correlationId=587b297f-6c85-4254-ad14-a64696cd0a2f traceId=db7474622adf4b44c52af5b0ccc4f691 channel-id=mobile end-to-end-id=E00000000202612061200FAKE0000002 pix-key=***2b1a payer-document=eb18fcace04043bfd3ed5531d9c9c686] i.g.f.s.payment.PixPaymentController - Pix payment requested
```

Nenhuma linha da saída do serviço contém o documento (`12345678901`) nem a chave Pix em claro. O código do documento depende da chave: com a sua, ele será outro. Os campos não vão para a resposta, para o tracing nem para as chamadas de saída, que continuam levando só o Correlation ID.

### Correlação pelo código HMAC

O mesmo valor gera o mesmo código com a mesma chave, em qualquer campo e em qualquer serviço que use essa chave. Um segundo pagamento do mesmo pagador, na mesma execução, traz o mesmo `payer-document`; um pagador diferente, outro código:

```text
09:26:14.866 INFO  [correlationId=376ef634-99a2-406f-ac2a-8b6cf8792679 traceId=70d2a5d456cfcb0f85bdcc014c886ada channel-id=web end-to-end-id=E00000000202612061200FAKE0000003 pix-key= payer-document=eb18fcace04043bfd3ed5531d9c9c686] i.g.f.s.payment.PixPaymentController - Pix payment requested
09:26:16.164 INFO  [correlationId=fc9aca86-76b5-4e81-b685-9afe982fc431 traceId=36bf3de6d88bcc245a5e39b9a7e47bdc channel-id=web end-to-end-id=E00000000202612061200FAKE0000004 pix-key=***2110 payer-document=3e0b4502b502cf8801c718efbc88ec59] i.g.f.s.payment.PixPaymentController - Pix payment requested
```

No primeiro desses pedidos, a chave Pix era um e-mail (`pagador@exemplo.com`). O `@` está fora do formato aceito por `MASK`, então o campo foi omitido, e `pix-key` saiu vazio (veja "Limitações").

Para buscar as linhas de um documento, calcule o código dele com a mesma chave. Serviços com chaves diferentes geram códigos diferentes para o mesmo valor, e assim você controla quem consegue correlacionar.

### Chave do HMAC

A chave fica em `context-aware.security.hmac.key`, em Base64 padrão, com pelo menos 32 bytes decodificados. Gere uma com:

```bash
openssl rand -base64 32
```

Passe a chave pelo ambiente (por exemplo, a variável `CONTEXT_AWARE_SECURITY_HMAC_KEY` ou um gerenciador de segredos), nunca no `application.properties` versionado. O starter não escreve a chave em log, mensagem de erro nem `toString`.

Com um campo `HMAC` e sem a chave, a aplicação não sobe:

```text
java.lang.IllegalStateException: context-aware.security.hmac.key is required because a field uses the HMAC policy. Generate one with 'openssl rand -base64 32' and provide it through the environment.
```

Uma chave presente é validada mesmo sem campo `HMAC`: Base64 inválido ou menos de 32 bytes impedem a inicialização.

### Desligar um campo por variável de ambiente

Para desligar um campo num ambiente sem mexer no arquivo dos outros, sobreponha a política com `DROP`. Para `end-to-end-id`:

```bash
CONTEXT_AWARE_FIELDS_END_TO_END_ID_POLICY=DROP
```

Com a variável, o mesmo `POST` sai sem o `end-to-end-id`, em todas as linhas:

```text
09:26:42.332 INFO  [correlationId=b0d363a4-4ccd-4ce3-9300-3eec1f1e9d44 traceId=ac75527550023429545574e80ed3fab8 channel-id=mobile end-to-end-id= pix-key=***2b1a payer-document=af9a1f74c05d571bd2041226f93e09cb] i.g.f.s.payment.PixPaymentController - Pix payment requested
```

O `payer-document` mudou porque esta execução usou outra chave.

**A variável só sobrepõe um campo declarado no arquivo de configuração.** Uma variável para um campo que não está no arquivo é ignorada, sem aviso: com `CONTEXT_AWARE_FIELDS_ORDER_ID_POLICY=HASH` ou `CONTEXT_AWARE_FIELDS_TENANT_POLICY=HASH`, políticas inválidas, o `payment-service` sobe normalmente, porque nenhum campo `order-id` ou `tenant` é criado. Declare o campo no arquivo e use a variável só para trocar a política.

### Campos de header: valores declarados pelo cliente

Os campos de header são lidos quando o escopo da requisição abre, junto com o Correlation ID, e aparecem desde a primeira linha de log da requisição, inclusive nas linhas dos filtros e da segurança. Eles são extraídos mesmo com `trust-inbound=false`: o valor é o que o cliente declarou, validado e protegido pela política, mas não verificado. Não use um campo de header como prova de identidade ou de origem.

### Campos do body: só depois da leitura

Os campos do body são lidos logo depois que o Spring desserializa o `@RequestBody`. As linhas de log anteriores, como as dos filtros, da segurança e de um interceptor, não os trazem. A partir daí, eles ficam nas linhas do controller, de um `@ExceptionHandler` e da página de erro de uma exceção não tratada, e saem do MDC ao fim da requisição. Valem só para um `@RequestBody` cujo tipo declarado é um record, lido por um conversor de mensagem, como o JSON.

### Valores inválidos

Um valor fora da regra da política, um header repetido (em duas linhas ou com valores separados por vírgula), um componente de tipo não aceito, um `@ContextField` que aponta para um campo de header ou para um nome não declarado e dois componentes com o mesmo nome no record são omitidos. Para cada um, o starter emite um evento DEBUG no logger `io.github.fcamargosribeiro.observability`, com o nome do campo e o motivo, nunca o valor. A requisição segue normalmente. Valor ausente, vazio ou só com espaços e `DROP` não geram diagnóstico.

### Falhas de inicialização

Com o starter habilitado numa aplicação web servlet, a aplicação não sobe, e a mensagem nomeia a propriedade, quando:

- o nome do campo não segue o kebab-case minúsculo (por exemplo `endToEndId`, `1-campo` ou `end_to_end`);
- `policy` está ausente ou é desconhecida;
- `header` está em branco ou não é um nome de header HTTP válido;
- `header` é `Authorization`, `Proxy-Authorization`, `Cookie`, o header de correlação, `traceparent`, `tracestate` ou `baggage`, sem distinguir caixa;
- o nome de um campo, mesmo com `DROP`, coincide, sem distinguir caixa, com a `mdc-key`, com `traceId`, com `spanId` ou com uma entrada de `management.tracing.baggage.correlation.fields`;
- a chave do HMAC falta com um campo `HMAC`, ou está presente e não é Base64 válido ou tem menos de 32 bytes.

Uma política desconhecida falha com as políticas aceitas na mensagem. Com `CONTEXT_AWARE_FIELDS_END_TO_END_ID_POLICY=HASH` no `payment-service`:

```text
Failed to bind properties under 'context-aware.fields.end-to-end-id.policy' to io.github.fcamargosribeiro.observability.security.api.FieldPolicy:

    Property: context-aware.fields.end-to-end-id.policy
    Value: "HASH"
    Origin: System Environment Property "CONTEXT_AWARE_FIELDS_END_TO_END_ID_POLICY"
    Reason: failed to convert java.lang.String to io.github.fcamargosribeiro.observability.security.api.FieldPolicy (caused by java.lang.IllegalArgumentException: unknown field policy; the accepted policies are ALLOW, MASK, HMAC, DROP)
```

Sem nenhum campo declarado, o starter se comporta como antes desta feature.

> **Não anote segredos.** Senhas, tokens, chaves de API, números de cartão e dados de autenticação não devem ser campos de contexto, com nenhuma política. `MASK` deixa 4 caracteres legíveis, e um código `HMAC` de um valor curto ou previsível pode ser recalculado por quem tiver a chave. Um campo de contexto serve para encontrar as linhas de um fluxo, não para guardar dados.

## Propriedades

| Propriedade | Padrão | Descrição |
|---|---|---|
| `context-aware.enabled` | `true` | Liga ou desliga o starter inteiro. Desligado, nenhum bean dele é registrado e as validações não rodam. Aceita as grafias do Spring (`true/on/yes/1`, `false/off/no/0`) |
| `context-aware.correlation.header` | `X-Correlation-Id` | Header lido na entrada, devolvido na resposta e enviado nas chamadas de saída |
| `context-aware.correlation.mdc-key` | `correlationId` | Chave do MDC em que o ID é projetado |
| `context-aware.correlation.return-in-response` | `true` | Devolve o ID no header de resposta |
| `context-aware.correlation.trust-inbound` | `false` | Preserva um ID válido recebido. Desligado, sempre gera um novo |
| `context-aware.propagation.enabled` | `true` | Propaga o ID nas chamadas do `RestClient` do builder auto-configurado. Desligada, a verificação de colisão do header com o baggage também não roda; a da chave do MDC continua |
| `context-aware.fields.<nome>.policy` | sem padrão, obrigatória | Política do campo: `ALLOW`, `MASK`, `HMAC` ou `DROP` (veja "Campos de contexto") |
| `context-aware.fields.<nome>.header` | sem padrão | Header de onde o campo é lido. Sem ele, o campo vem do body, por `@ContextField` |
| `context-aware.security.hmac.key` | sem padrão | Chave do HMAC, em Base64, com pelo menos 32 bytes. Exigida quando algum campo usa `HMAC`. Passe-a pelo ambiente, nunca no arquivo versionado |

As propriedades têm metadata de configuração, então a IDE oferece autocomplete e documentação.

**Validação na inicialização.** Com o starter habilitado, a aplicação não sobe, e a mensagem nomeia a propriedade, quando:

- `header` está em branco ou não é um nome de header HTTP válido (token da RFC 9110);
- `mdc-key` está em branco, tem espaço nas pontas ou caractere de controle, ou é `traceId` ou `spanId`, reservadas ao tracing;
- com a propagação ligada, `header` consta em `management.tracing.baggage.remote-fields` ou `management.tracing.baggage.correlation.fields`;
- `mdc-key` consta em `management.tracing.baggage.correlation.fields`, com a propagação ligada ou desligada;
- um campo de contexto ou a chave do HMAC estão inválidos (veja "Falhas de inicialização" em "Campos de contexto").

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

Os campos de contexto do escopo ativo também podem ser lidos pela API do core. O valor devolvido é o resultado da política, nunca o valor original:

```java
Optional<String> document = ExecutionContext.current().field("payer-document"); // o código HMAC
Map<String, String> fields = ExecutionContext.current().fields();               // mapa imutável
```

Um escopo aninhado aberto a partir de `ExecutionContext.current()` mantém os campos da requisição. Um aberto a partir de `ExecutionContext.empty()` não os tem: enquanto ele está ativo, os campos saem do MDC, e voltam quando ele fecha. A API só aceita acrescentar um campo como `ProtectedValue`, que só é criado aplicando uma política a um valor validado; não há como gravar um valor bruto no contexto.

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
- **Stack trace do contêiner sem o ID.** Numa exceção não tratada, a linha em que o Tomcat registra o stack trace ("Servlet.service() ... threw exception") sai sem `correlationId` e sem os campos de contexto, porque é emitida entre o fim do escopo da requisição e o encaminhamento para a página de erro. Os logs da aplicação, os da página de erro e o header do 500 trazem o ID. Para ligar o stack trace ao ID, registre a exceção enquanto a requisição está em andamento, por exemplo num `@ControllerAdvice`.
- **Campos de contexto só de header e de record no body.** Ficam fora:
  - variável de caminho (`@PathVariable`) e query string (`@RequestParam`);
  - componentes de records aninhados, coleções e mapas: só os componentes do próprio record do `@RequestBody` valem;
  - `@RequestBody` declarado como `Optional` ou `HttpEntity` de um record;
  - `@RequestBody` declarado como interface ou tipo abstrato, mesmo que o valor recebido seja um record;
  - formulário (`application/x-www-form-urlencoded`) e multipart.
- **`ALLOW` e `MASK` só aceitam `[A-Za-z0-9._-]`.** Um valor com espaço, `@`, `+` ou outro caractere fora do formato, como um e-mail, um telefone formatado ou uma chave Pix de e-mail, é omitido. Para esses valores, use `HMAC`, que aceita até 256 caracteres sem caractere de controle.
- **Campos só nos logs desta versão.** Eles não vão para a resposta, o tracing, o baggage nem as chamadas de saída. A propagação deles para outros serviços é a SPEC-004.
- O formato aceito de ID recebido é fixo e há um único header de correlação, o mesmo na entrada e na saída. `X-Request-Id` não é aceito como alias, porque Request ID e Correlation ID são coisas diferentes (`GLOSSARY.md`).

## Build e testes

```bash
./gradlew check          # Linux / macOS
.\gradlew.bat check      # Windows (PowerShell)
```

## Documentação

- `docs/architecture.md`: componentes, fronteiras e decisões.
- `docs/adr/`: registros de decisão.
- `GLOSSARY.md`: termos do domínio (Correlation ID, Request ID, Trace ID, contexto de execução, escopo, campo de contexto, valor protegido).
- `CODING_STANDARDS.md`: padrões de código e de testes.
