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

- [ ] CA-16: com o formato de log dos exemplos, na chamada documentada no README, a linha do endpoint do `payment-service` e a do `account-service` mostram o mesmo `correlationId`, igual ao header da resposta, e o mesmo `traceId`
- [ ] README com todos os itens da lista acima
- [ ] `docs/architecture.md` §5 com o fluxo de saída
- [ ] `.\gradlew.bat check` executado com sucesso, sem regressão

## Comments
