# 03: Tracer bullet: Correlation ID do escopo nas chamadas do RestClient

**Spec:** SPEC-002 · **CAs:** CA-01, CA-15 · **RF/RNF:** RF-01, RF-02, RF-04, RF-08, RNF-01, RNF-03, RNF-04 · **ADR:** ADR-0002, ADR-0009

**What to build:** Com o starter na configuração padrão, uma chamada feita pelo `RestClient` criado a partir do `RestClient.Builder` auto-configurado leva o Correlation ID do escopo ativo no header `X-Correlation-Id`. É o mesmo ID dos logs e do header da resposta. Um ID recebido e descartado pela política de confiança nunca sai no header de correlação.

Esta fatia cria o caminho de ponta a ponta:
- o componente `integration.restclient` no starter: um customizador do `RestClient.Builder` que acrescenta o interceptor uma única vez por builder, e o interceptor que lê `ExecutionContext.current()` pelo `api` do core e grava o header quando ele está ausente e há Correlation ID (RF-02, segunda linha da tabela do ADR-0009). O interceptor não emite logs (RF-08);
- a auto-configuração, condicionada ao starter habilitado e à aplicação web servlet, como na feature 1, e à presença do `RestClientCustomizer` no classpath. Sem essa condição, uma aplicação sem `spring-boot-restclient` (como o `samples/payment-service` atual) falharia na inicialização, porque a dependência é `compileOnly`; o `PaymentServiceComponentTest` existente cobre essa regressão. Os testes das variantes de classpath (CA-13) ficam no ticket 07, e a propriedade `propagation.enabled` entra no ticket 08;
- `org.springframework.boot:spring-boot-restclient` como `compileOnly` no starter, sem dependência de runtime nova;
- na suíte de componente: `spring-boot-starter-restclient`, um destinatário HTTP local (`com.sun.net.httpserver.HttpServer` em `127.0.0.1`, porta efêmera, independente do starter) que registra todos os valores do header de correlação, do `traceparent` e do `baggage` de cada chamada, e um endpoint da aplicação de teste que faz chamadas pelo builder auto-configurado;
- `docs/architecture.md` §4: a linha de `propagation` passa para a feature 3, conforme a decisão de 2026-12-06 registrada na spec.

**Blocked by:** None (can start immediately)

**Status:** ready-for-agent

- [ ] CA-01: com `trust-inbound=false` e a entrada `X-Correlation-Id: forjado`, o destinatário recebe exatamente um `X-Correlation-Id`, igual ao `correlationId` dos eventos do endpoint e ao header da resposta; `forjado` não aparece no header de correlação recebido
- [ ] CA-15: a suíte de arquitetura continua verde: core sem Spring, SLF4J ou transporte, sem ciclos, e `integration.restclient` só usa outros componentes pelo `api`
- [ ] `docs/architecture.md` §4 atualizado (`propagation` na feature 3)
- [ ] `.\gradlew.bat check` executado com sucesso, com o comando e o resultado registrados abaixo

## Comments
