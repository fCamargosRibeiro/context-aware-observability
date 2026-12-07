# 03: Tracer bullet: Correlation ID do escopo nas chamadas do RestClient

**Spec:** SPEC-002 · **CAs:** CA-01, CA-15 · **RF/RNF:** RF-01, RF-02, RF-04, RF-08, RNF-01, RNF-03, RNF-04 · **ADR:** ADR-0002, ADR-0009

**What to build:** Com o starter na configuração padrão, uma chamada feita pelo `RestClient` criado a partir do `RestClient.Builder` auto-configurado leva o Correlation ID do escopo ativo no header `X-Correlation-Id`. É o mesmo ID dos logs e do header da resposta. Um ID recebido e descartado pela política de confiança nunca sai no header de correlação.

Esta fatia cria o caminho de ponta a ponta:
- o componente `integration.restclient` no starter: um customizador do `RestClient.Builder` que acrescenta o interceptor uma única vez por builder, e o interceptor que lê `ExecutionContext.current()` pelo `api` do core e grava o header quando há Correlation ID (RF-02, segunda linha da tabela do ADR-0009). A precedência do header explícito da aplicação (primeira linha da tabela) vem no ticket 04, guiada pelo CA-02. O interceptor não emite logs (RF-08);
- a auto-configuração, condicionada ao starter habilitado e à aplicação web servlet, como na feature 1, e à presença do `RestClientCustomizer` no classpath. Sem essa condição, uma aplicação sem `spring-boot-restclient` (como o `samples/payment-service` atual) falharia na inicialização, porque a dependência é `compileOnly`; o `PaymentServiceComponentTest` existente cobre essa regressão. Os testes das variantes de classpath (CA-13) ficam no ticket 07, e a propriedade `propagation.enabled` entra no ticket 08;
- `org.springframework.boot:spring-boot-restclient` como `compileOnly` no starter, sem dependência de runtime nova;
- na suíte de componente: `spring-boot-starter-restclient`, um destinatário HTTP local (`com.sun.net.httpserver.HttpServer` em `127.0.0.1`, porta efêmera, independente do starter) que registra todos os valores do header de correlação, do `traceparent` e do `baggage` de cada chamada, e um endpoint da aplicação de teste que faz chamadas pelo builder auto-configurado;
- `docs/architecture.md` §4: a linha de `propagation` passa para a feature 3, conforme a decisão de 2026-12-06 registrada na spec.

**Blocked by:** None (can start immediately)

**Status:** ready-for-agent

- [x] CA-01: com `trust-inbound=false` e a entrada `X-Correlation-Id: forjado`, o destinatário recebe exatamente um `X-Correlation-Id`, igual ao `correlationId` dos eventos do endpoint e ao header da resposta; `forjado` não aparece no header de correlação recebido
- [x] CA-15: a suíte de arquitetura continua verde: core sem Spring, SLF4J ou transporte, sem ciclos, e `integration.restclient` só usa outros componentes pelo `api`
- [x] `docs/architecture.md` §4 atualizado (`propagation` na feature 3)
- [x] `.\gradlew.bat check` executado com sucesso, com o comando e o resultado registrados abaixo

## Comments

### Implementação (agente, 2026-12-06)

- **Componente `integration.restclient`:** `RestClientCorrelationAutoConfiguration` (starter habilitado, aplicação web servlet, `RestClientCustomizer` no classpath) registra um `RestClientCustomizer` que acrescenta `CorrelationPropagationInterceptor` ao builder. O interceptor lê `ExecutionContext.current()` a cada chamada, grava o header configurado quando há Correlation ID e não emite logs.
- **Precedência do header explícito:** pela regra do TDD, nenhum teste deste ticket exige preservar um header já definido pela aplicação. Por isso o interceptor ainda usa `set` sem verificar a presença; o CA-02 do ticket 04 é o teste que leva a essa verificação.
- **Condição de classpath:** provada por mutação. Sem o `@ConditionalOnClass`, o `PaymentServiceComponentTest` falha na inicialização com `NoClassDefFoundError` (o exemplo não tem `spring-boot-restclient`). Condição restaurada.
- **Testes (seam 1):** `RestClientPropagationComponentTest` (CA-01). Fixtures: `OutboundReceiverConfiguration` (destinatário `HttpServer` do JDK em `127.0.0.1`, porta efêmera; cada teste lê só as chamadas com o seu identificador) e `OutboundCallController` (chamada pelo `RestClient` do builder auto-configurado). Vermelho antes da implementação: o destinatário recebeu `[]` em vez do ID dos logs.
- **CA-15:** `ComponentBoundariesTest` e `CoreIndependenceTest` passam sem regra nova; `integration.restclient` só usa `context.api` e `autoconfigure.api`.
- **Dependências:** `spring-boot-restclient` como `compileOnly` no starter; `spring-boot-starter-restclient` na suíte de componente.
- **`docs/architecture.md` §4:** `propagation` passa para a feature 3.

**Verificação:** `.\gradlew.bat check --rerun-tasks` → `BUILD SUCCESSFUL in 16s`, 142 testes, 0 falhas, 0 erros, 0 ignorados.

### Correções da revisão de 2026-12-07 (`/code-review` sobre as alterações não commitadas)

| Achado | Mudança | Verificação |
|---|---|---|
| Interceptor usa `set` sem verificar o header explícito, contra o texto do ticket | Decisão do mantenedor: a precedência fica no ticket 04, guiada pelo CA-02. O "What to build" deste ticket deixou de dizer "quando ele está ausente" | Sem mudança de código |
| `OutboundCallController` em todos os contextos da suíte | `@TestComponent` tira o controller da varredura; `OutboundReceiverConfiguration` o importa. O controller recebe `RecordingReceiver` direto, sem `ObjectProvider` | Teste temporário num contexto sem a configuração do destinatário: nenhum bean `OutboundCallController`. Passou e foi removido |
| Mapa de chamadas compartilhado entre testes (`CODING_STANDARDS.md` §3) | `RecordingReceiver.clear()`, chamado no `@AfterEach` de `RestClientPropagationComponentTest` | `check` verde |
| Javadoc de `StarterEnabled` em `MdcAutoConfiguration` citava uma só cópia | Cita `integration.webmvc` e `integration.restclient` e avisa que a regra vale para as três cópias | — |
| Runners de `StarterStartupComponentTest` sem a auto-configuração do RestClient | Fica para os CAs 12 e 13 (tickets 08 e 07) | — |

Comando: `.\gradlew.bat check --rerun-tasks`. Resultado: `BUILD SUCCESSFUL in 15s`, 142 testes, 0 falhas, 0 erros, 0 ignorados.
