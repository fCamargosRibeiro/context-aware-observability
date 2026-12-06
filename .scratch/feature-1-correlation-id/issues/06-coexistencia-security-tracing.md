# 06: Coexistência com Spring Security, Micrometer Tracing e o header da aplicação

**Spec:** SPEC-001 · **CAs:** CA-09, CA-11, CA-16 · **RF/RNF:** RF-02, RF-06, RF-07, RF-08 · **ADR:** ADR-0001, ADR-0002, ADR-0007

**What to build:** A biblioteca convive com o que a aplicação já tem.
- Quando o Spring Security rejeita uma chamada (401 ou 403), o cliente recebe o header de correlação.
- Quando a aplicação grava o próprio `X-Correlation-Id` na resposta, o valor dela prevalece, e o cliente recebe um único header.
- Com o Micrometer Tracing ativo, o filtro de correlação roda dentro do span HTTP, na ordem `HIGHEST_PRECEDENCE + 2`. O `traceId` e o `spanId` observados antes do filtro continuam nos eventos dentro e depois dele.

Os módulos de tracer do Boot 4 são declarados explicitamente na suíte de componente (bridge OTel), com versões do BOM.

**Blocked by:** 02 (Confiança em IDs recebidos e diagnóstico de rejeição). Os CAs 11 e 16 usam a confiança ligada.

**Status:** ready-for-agent

- [x] CA-09: com a cadeia real do Spring Security, uma chamada sem autenticação recebe 401 e uma sem permissão recebe 403, ambas com o header de correlação
- [x] CA-11: com confiança ligada e entrada `id-entrada`, o controller lê `id-entrada` no header da resposta ao entrar, substitui por `app-value`, e o cliente recebe um único `X-Correlation-Id: app-value`
- [x] CA-16: com tracing ativo, confiança ligada e `X-Correlation-Id: fluxo-A`, o evento do endpoint traz `correlationId=fluxo-A` e o mesmo `traceId` lido do span antes do filtro. Um segundo evento, depois do filtro e ainda sob o mesmo span, traz o mesmo `traceId` e o mesmo `spanId` lidos antes (redação da spec de 2026-12-06)
- [x] `.\gradlew.bat check` executado com sucesso, sem regressão

## Evidências

**Implementado em 2026-12-06 com a skill `tdd`, no seam 1 (MockMvc com a aplicação de teste). Aguarda revisão independente e aceite do mantenedor.**

| CA | Teste | Ciclo |
|---|---|---|
| CA-09 | `SecurityRejectionComponentTest.givenUnauthenticatedCall_…` (401) e `…givenAuthenticatedCallWithoutPermission_…` (403, HTTP Basic com usuário sem a role ADMIN) | Sem RED: o header já é gravado antes da cadeia e o filtro roda antes da segurança. A mutação "header gravado depois da cadeia" **não** é detectável no MockMvc, porque a resposta simulada aceita headers depois do `sendError`; o servidor embarcado já cobre esse caminho no CA-22. Mutação temporária na ordem (filtro em `0`, depois da segurança): os 2 falharam; restaurado |
| CA-11 | `ApplicationResponseHeaderComponentTest.givenControllerThatReplacesTheCorrelationHeader_…` (endpoint `/probe/replace-header`) | Sem RED. Mutações temporárias: `setHeader` depois da cadeia (o valor da aplicação é sobrescrito) e `addHeader` depois da cadeia (dois headers): as 2 falharam; restaurado |
| CA-16 | `TracingCoexistenceComponentTest.givenActiveTracingAndTrustedHeader_…` | Primeira execução falhou no `spanId` do endpoint, sem relação com o starter (ver abaixo). Depois, verde. Mutações temporárias na projeção: `MDC.clear()` no fechamento (o evento após o filtro perde `traceId`) e na ativação (o evento do endpoint perde `traceId`): as 2 falharam; restaurado |

**Achado do CA-16 (para o mantenedor e o README):** com Spring Security e observação ativos, a segurança abre spans filhos da cadeia de segurança. O endpoint vê o mesmo `traceId` com outro `spanId`, o do span da segurança. O starter não altera o span. As premissas do CA-16 só incluem tracing, por isso o teste desliga a observação da segurança (`management.observations.enable.spring.security=false`), com o motivo no Javadoc do teste. Com a observação da segurança desligada, o `spanId` do endpoint é o do span HTTP.

**Decisões de implementação:**

- Nenhuma mudança de produção foi necessária: o ticket confirma o comportamento dos tickets 01 a 05 (header antes da cadeia, ordem `HIGHEST_PRECEDENCE + 2`, projeção que só altera a própria chave).
- Dependências da suíte de componente, com versões do BOM: `spring-boot-starter-security`, `io.micrometer:micrometer-tracing-bridge-otel` e `spring-boot-micrometer-tracing-opentelemetry`.
- Fixture de segurança (`ComponentTestSecurityConfiguration`): como numa aplicação real, só `/secured/**` é protegido (`/secured/admin` exige ADMIN), e o resto fica livre para os demais testes. Usuário em memória com credencial fictícia de teste.
- Fixture de tracing (`ObservationProbeConfiguration`), como a spec descreve: uma subclasse do `ServerHttpObservationFilter` real, na ordem do Boot (`HIGHEST_PRECEDENCE + 1`). Por ser desse tipo, a auto-configuração de observação do Boot não registra outro. Antes de delegar ao filtro de correlação, lê `traceId` e `spanId` do span ativo pelo `Tracer`; no retorno, ainda dentro do span, emite o evento de verificação.
- Fixture `/probe/replace-header` para o CA-11.

Comando: `.\gradlew.bat check --rerun-tasks`. Resultado: `BUILD SUCCESSFUL in 10s`, 139 testes, 0 falhas, 0 erros, 0 ignorados (inclui os 13 da correção pós-revisão do ticket 05).

**Correções da revisão de 2026-12-06 (`/code-review` sobre as alterações não commitadas):**

- **CA-16 reescrito pelo mantenedor (spec, linha 114, aplicado com autorização em 2026-12-06):** no evento do endpoint, só o mesmo `traceId`; depois do filtro, o mesmo `traceId` e o mesmo `spanId`. Verificação antes da mudança, com a observação do Security ligada: `traceId` igual nos 3 momentos; `spanId` do endpoint diferente (`7be3…` contra `ca06…` lido antes do filtro); depois do filtro, igual ao lido antes. O teste deixou de desligar a observação da segurança e ganhou a variante `GivenSecurityObservationDisabled`, porque na configuração padrão o span da segurança regrava `traceId` e `spanId` no MDC e mascara um `MDC.clear()` na ativação. Mutações: `MDC.clear()` na ativação falha só na variante sem observação da segurança; `MDC.clear()` no fechamento falha nas duas; restaurado.
- **CA-09 no servidor embarcado**, com `trust-inbound=true` e o valor exato do header (`rejeitado-401`, `rejeitado-403`). A mutação "header gravado depois da cadeia" sozinha passa, porque o `sendError` da segurança encaminha para a página de erro e o dispatch `ERROR` repõe o header ausente (correção do ticket 04). Com as duas garantias removidas, os 2 testes falham; restaurado.
- `ObservationProbeConfiguration`: registro com `REQUEST` e `ASYNC`, como o `WebMvcObservationAutoConfiguration` do Boot (conferido nas fontes 4.1.2), e IDs observados zerados a cada requisição (sem span ativo, ficam nulos e o teste falha).
- `ComponentTestSecurityConfiguration` continua valendo para toda a suíte, agora com o motivo no Javadoc: com o Security no classpath, um contexto sem essa cadeia receberia a cadeia padrão do Boot, que exige autenticação em todo endpoint. A senha é gerada a cada execução (`UUID`), sem literal no código (AGENTS.md, regra 5).
- MDC fora de aplicação web servlet: decidido pelo mantenedor no RF-12 e no CA-20 da spec (o starter não registra beans fora de servlet).

Comando: `.\gradlew.bat check --rerun-tasks`. Resultado: `BUILD SUCCESSFUL in 11s`, 140 testes, 0 falhas, 0 erros, 0 ignorados.

## Comments
