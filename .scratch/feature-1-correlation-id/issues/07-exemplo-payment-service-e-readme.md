# 07: Exemplo `payment-service` e README

**Spec:** SPEC-001 · **CAs:** CA-24 · **RF/RNF:** RF-13, RF-07, RF-08, RNF-02 · **ADR:** ADR-0006

**What to build:** Um avaliador da POC sobe o `samples/payment-service` e faz a chamada documentada no README a um endpoint com dados fictícios de Pix. A linha de log formatada mostra o mesmo Correlation ID que ele recebe no header da resposta. Chaves de domínio existem só no exemplo, nunca na biblioteca.

O README documenta:
- instalação;
- as cinco propriedades com seus padrões;
- o comportamento de borda (padrão: ignora o ID recebido);
- a preservação de um ID válido em serviço interno (`trust-inbound=true`);
- a limitação ao processamento síncrono.

Atualizar o `docs/architecture.md` §4 se algum pacote divergir da tabela.

**Blocked by:** 02 (Confiança em IDs recebidos e diagnóstico de rejeição), 05 (Configuração: nomes customizados, validação, desligamento e metadata)

**Status:** ready-for-agent

- [x] CA-24: com o formato de log do exemplo, a chamada do README produz uma linha do endpoint com o mesmo Correlation ID do header da resposta
- [x] O README cobre instalação, propriedades, borda × serviço interno e a limitação ao processamento síncrono
- [ ] Nenhuma chave de domínio fora de `samples/` (a revisão confirma)
- [x] `docs/architecture.md` §4 coerente com os pacotes reais
- [x] `.\gradlew.bat check` executado com sucesso, sem regressão

## Evidências

**Implementado em 2026-12-06 com a skill `tdd`, no seam "Exemplo" da spec (a aplicação de exemplo inteira, com a chamada do README e a saída formatada do console). Aguarda revisão independente e aceite do mantenedor.**

| Item | Evidência | Ciclo |
|---|---|---|
| CA-24 | `PaymentServiceComponentTest.givenSampleLogFormat_whenReadmeCallIsMade_…` (servidor embarcado, o caminho da chamada do README, `OutputCaptureExtension` lendo a linha formatada pelo `logging.pattern.console` do exemplo) | RED (404, sem endpoint) → GREEN. Mutação temporária (`correlationId` removido do padrão de log): falhou; restaurado |
| README | Saídas copiadas de execuções reais do exemplo (`.\gradlew.bat :samples:payment-service:run`, com e sem `--context-aware.correlation.trust-inbound=true`, e `curl`): borda descartando `pedido-123`; serviço interno preservando `pedido-123` e trocando `pedido 123` por um UUID; linha do log com o mesmo ID do header | Verificação manual, 2026-12-06 |
| Domínio só em `samples/` | `grep -rniE "pix\|endToEnd\|transactionId" observability-core/src observability-spring-boot-starter/src`: nenhuma ocorrência | — |
| `docs/architecture.md` §4 | Pacotes reais: `context.api`, `correlation.api` (core); `autoconfigure.api`, `mdc`, `integration.webmvc` (starter). Coerentes com a tabela; nenhuma mudança | — |

**Decisões de implementação:**

- Novo módulo Gradle `samples:payment-service` (previsto na spec e no §3), com o plugin `application` do próprio Gradle, sem o plugin do Spring Boot: `run` sobe o exemplo, e nenhuma dependência de build nova.
- Pacote `io.github.fcamargosribeiro.samples.payment`, fora do pacote base da biblioteca, para que o domínio do exemplo não se misture com ela.
- Endpoint `GET /pix/payments/{endToEndId}` com dados fictícios fixos (valor, situação), sem pagador, recebedor nem chave Pix. O `endToEndId` da chamada é fictício (`E00000000202612061200FAKE0000001`).
- Teste na suíte `testComponent` do exemplo, ligada ao `check`, como no starter.
- README em português (regra de idioma), mantendo o título e a frase original. Inclui, além do pedido no ticket, as validações de inicialização, a restrição a aplicações web servlet, a convivência com Security e tracing (achado do CA-16) e a limitação do stack trace do contêiner (ticket 04), como combinado nas revisões dos tickets 04 a 06.
- A instalação descreve a dependência de projeto, que é o caminho verificado. A publicação num repositório Maven está fora do escopo.

Comando: `.\gradlew.bat check --rerun-tasks`. Resultado: `BUILD SUCCESSFUL in 12s`, 141 testes, 0 falhas, 0 erros, 0 ignorados.

**Correções da revisão de 2026-12-06 (`/code-review` sobre as alterações não commitadas):**

- README, escopo aninhado: a projeção no MDC vale só dentro de uma requisição atendida pelo filtro. Fora dela, `ExecutionContext.open()` não tem listener (`ContextStorage.activate(this, null)`), e os logs saem sem `correlationId`, embora `ExecutionContext.current()` devolva o ID. Projeção fora de requisições fica fora deste ticket.
- README, header gravado pela aplicação: verificado no servidor embarcado com um teste temporário, depois apagado. `ResponseEntity.ok().header(...)` e `setHeader` → um único `[app-value]`; `addHeader` → `[<UUID>, app-value]`. O README agora distingue substituir de acrescentar. Sem conflito com o RF-08 e o CA-11, que tratam de substituição.
- README: comando Windows (PowerShell) do cenário `trust-inbound=true`.
- `PaymentServiceComponentTest`: `HttpClient` em try-with-resources.
- O critério "Nenhuma chave de domínio fora de `samples/`" voltou a `[ ]` até a revisão do mantenedor confirmá-lo.

Comando: `.\gradlew.bat check --rerun-tasks`. Resultado: `BUILD SUCCESSFUL in 14s`, 141 testes, 0 falhas, 0 erros, 0 ignorados.

## Comments
