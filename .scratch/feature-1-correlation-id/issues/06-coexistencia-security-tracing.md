# 06: Coexistência com Spring Security, Micrometer Tracing e o header da aplicação

**Spec:** SPEC-001 · **CAs:** CA-09, CA-11, CA-16 · **RF/RNF:** RF-02, RF-06, RF-07, RF-08 · **ADR:** ADR-0001, ADR-0002, ADR-0007

**What to build:** A biblioteca convive com o que a aplicação já tem.
- Quando o Spring Security rejeita uma chamada (401 ou 403), o cliente recebe o header de correlação.
- Quando a aplicação grava o próprio `X-Correlation-Id` na resposta, o valor dela prevalece, e o cliente recebe um único header.
- Com o Micrometer Tracing ativo, o filtro de correlação roda dentro do span HTTP, na ordem `HIGHEST_PRECEDENCE + 2`. O `traceId` e o `spanId` observados antes do filtro continuam nos eventos dentro e depois dele.

Os módulos de tracer do Boot 4 são declarados explicitamente na suíte de componente (bridge OTel), com versões do BOM.

**Blocked by:** 02 (Confiança em IDs recebidos e diagnóstico de rejeição). Os CAs 11 e 16 usam a confiança ligada.

**Status:** ready-for-agent

- [ ] CA-09: com a cadeia real do Spring Security, uma chamada sem autenticação recebe 401 e uma sem permissão recebe 403, ambas com o header de correlação
- [ ] CA-11: com confiança ligada e entrada `id-entrada`, o controller lê `id-entrada` no header da resposta ao entrar, substitui por `app-value`, e o cliente recebe um único `X-Correlation-Id: app-value`
- [ ] CA-16: com tracing ativo, confiança ligada e `X-Correlation-Id: fluxo-A`, o evento do endpoint traz `correlationId=fluxo-A` e o `traceId` e o `spanId` lidos do span antes do filtro. Um segundo evento, depois do filtro e ainda sob o mesmo span, traz os mesmos dois identificadores
- [ ] `.\gradlew.bat check` executado com sucesso, sem regressão

## Evidências

_(preencher na implementação)_

## Comments
