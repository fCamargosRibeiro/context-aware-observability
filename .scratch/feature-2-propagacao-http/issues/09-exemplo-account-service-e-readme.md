# 09: Exemplo account-service, chamada do payment-service e README

**Spec:** SPEC-002 · **CAs:** CA-16 · **RF/RNF:** RF-09, RNF-02 · **ADR:** ADR-0006, ADR-0007, ADR-0008, ADR-0009

**What to build:** Dois serviços de exemplo mostram o mesmo Correlation ID e o mesmo `traceId` atravessando uma chamada HTTP.
- `samples/account-service` (novo): porta 8081, `trust-inbound=true`, um endpoint fictício de conta que registra um log. Declara `spring-boot-starter-webmvc`, `micrometer-tracing-bridge-otel` e `spring-boot-micrometer-tracing-opentelemetry`.
- `samples/payment-service`: o endpoint de consulta Pix chama o `account-service` pelo `RestClient` do builder auto-configurado. A URL base vem de uma propriedade do exemplo, com padrão `http://localhost:8081`. Passa a declarar também `spring-boot-starter-restclient` e os dois módulos de tracing.
- Nos dois: amostragem 1.0, sem exporter, e formato de log com `correlationId` e `traceId`. Pix e contas só aparecem em `samples/` (ADR-0006).

Teste de componente no `payment-service` sobe as duas aplicações em portas efêmeras, faz a chamada do README e lê a saída formatada dos dois serviços, como `PaymentServiceComponentTest`.

**Documentação:**
- README: a chamada do exemplo e as linhas dos dois serviços; propagação de saída e a exigência do `spring-boot-starter-restclient`; clientes cobertos e não cobertos (F2.8); uso de `set`, e não `add`, para o header de correlação em interceptor próprio; falha por colisão; `context-aware.propagation.enabled`; a consequência de `trust-inbound=true` para terceiros (ADR-0008); a limitação da chave homônima no `baggage` W3C (ADR-0009); e o alerta da F2.12 (com a propagação desligada, um campo listado pela aplicação em `remote-fields` volta a propagar o valor recebido sem validação).
- `docs/architecture.md` §5: o fluxo de saída.

**Blocked by:** 03, 04, 05, 06, 07 e 08. O README documenta o comportamento de todos.

**Status:** ready-for-agent

- [x] CA-16: com o formato de log dos exemplos, na chamada documentada no README, a linha do endpoint do `payment-service` e a do `account-service` mostram o mesmo `correlationId`, igual ao header da resposta, e o mesmo `traceId`
- [x] README com todos os itens da lista acima
- [x] `docs/architecture.md` §5 com o fluxo de saída
- [x] `.\gradlew.bat check` executado com sucesso, sem regressão

## Comments

### Implementação (agente, 2026-12-07)

- **`samples/account-service` (novo):**
  - `AccountController` atende `GET /accounts/{accountId}`, registra "Account queried" e devolve uma conta fictícia `ACTIVE`.
  - A configuração fica em `account-service.properties`, e o `main` define `spring.config.name=account-service`. Num `application.properties`, ela colidiria com a do `payment-service` quando os dois sobem na mesma JVM, como no teste.
  - Porta 8081, `trust-inbound=true`, amostragem 1.0 e formato de log com `correlationId` e `traceId`.
- **`samples/payment-service`:**
  - O endpoint Pix consulta a conta recebedora fictícia `0001-123456` no `account-service`, pelo `RestClient` do builder injetado. A URL vem de `account-service.base-url`, com padrão `http://localhost:8081`, e a resposta passa a incluir `receiverAccount`.
  - Declara `spring-boot-starter-restclient` e os dois módulos de tracing, sem exporter.
  - O formato de log ganhou `traceId`.
- **Teste (`PaymentServiceComponentTest`):**
  - O `account-service` sobe em `@BeforeAll`, na porta 0, com a configuração dele; o `payment-service` recebe a URL por `@DynamicPropertySource`.
  - CA-16: a linha "Pix payment queried" e a linha "Account queried" têm o mesmo `correlationId`, igual ao header da resposta, e o mesmo `traceId`, não vazio. Vermelho antes da chamada: não havia linha do `account-service`.
  - O CA-24 da SPEC-001 continua na mesma classe.
  - **Limite do teste:** os dois serviços dividem o Logback na JVM, então o formato de log que vale é o do último contexto a subir. Os dois exemplos usam o mesmo formato, e o teste não verifica o padrão de cada um separadamente.
- **Mutações** (configuração restaurada depois de cada uma):
  - `trust-inbound=false` no `account-service` derruba o CA-16.
  - `propagation.enabled=false` no `payment-service` derruba o CA-16.
- **Execução real:** os dois serviços subiram com `gradlew :samples:<serviço>:run`, cada um num processo, e o README usa a saída real dessas execuções: a chamada do exemplo, a borda descartando `pedido-123`, o `account-service` preservando `pedido-123` e trocando `pedido 123`, e a mensagem real da falha por colisão.
  - No Windows, o script `bin/payment-service.bat` do `installDist` falha com "A linha de entrada é muito longa", porque o classpath ultrapassa o limite do `cmd`. O README usa `gradlew run`, que funcionou para os dois serviços ao mesmo tempo.
- **README:** cobre todos os itens da lista acima. A seção do exemplo foi reescrita para os dois serviços, com as saídas da feature 1 atualizadas para o novo formato.
- **`docs/architecture.md` §5:** nova subseção "Fluxo de saída (feature 2)".
- **RNF-02:** `grep -rniE "pix|endToEnd|transactionId|account"` em `observability-core/src` e `observability-spring-boot-starter/src` (código Java, fora da aplicação de teste) não encontra nenhuma ocorrência.

**Verificação:** `.\gradlew.bat check --rerun-tasks` → `BUILD SUCCESSFUL in 15s`, 199 testes, 0 falhas, 0 erros, 0 ignorados.

### Correções da revisão (`/code-review` sobre as alterações não commitadas, 2026-12-07)

- **Corrigido:** o `@AfterAll` de `PaymentServiceComponentTest` só fecha o `account-service` se ele subiu. Antes, uma falha na subida vinha acompanhada de um `NullPointerException`.
- **Corrigido:** o README diz que um interceptor registrado no builder injetado roda depois do do starter. Um interceptor registrado por um `RestClientCustomizer` da aplicação pode rodar antes, e aí o starter preserva o header que ele definir.
- **Corrigido:** o README avisa que o `payment-service` depende do `account-service` no ar e que, sem ele, a consulta responde 500.
- **Sem mudança:** valor inválido em `context-aware.propagation.enabled`, já decidido na revisão do ticket 08.
- **Exceção aceita pelo mantenedor:** o campo estático `accountService` é uma fixture de servidor externo compartilhada pela classe, exigida pelo CA-16 (duas aplicações no ar). Nenhum teste altera o `account-service`, e cada um lê só a linha de log da própria chamada.
- **Achado fora deste ticket, confirmado por experimento:** a verificação de colisão (ticket 07, RF-06, ADR-0009) não cobre `context-aware.correlation.mdc-key` em `management.tracing.baggage.correlation.fields`.
  - **Experimento:** um teste temporário na suíte de componente do starter, apagado depois. Configuração padrão (`trust-inbound=false`), com tracing. Entrada com `baggage: correlationId=forjado`.
    - Com `remote-fields=correlationId` e `correlation.fields=correlationId`: a resposta trouxe o UUID do starter, e o evento do endpoint trouxe `correlationId=forjado`.
    - Só com `correlation.fields=correlationId`, sem `remote-fields`: mesmo resultado. O `baggage` W3C recebido basta.
  - **Consequência:** um valor recebido entra nos logs sob a chave do starter sem passar pela política de confiança (ADR-0005). O contexto sobe sem erro.
  - **Encaminhamento (mantenedor, 2026-12-07):** RF-11 e CA-19 na SPEC-002, acréscimo no ADR-0009 e ticket 11. A verificação vale sempre que o starter estiver habilitado, mesmo com a propagação desligada.

Comando: `.\gradlew.bat check --rerun-tasks`. Resultado: `BUILD SUCCESSFUL in 16s`, 199 testes, 0 falhas, 0 erros, 0 ignorados.
