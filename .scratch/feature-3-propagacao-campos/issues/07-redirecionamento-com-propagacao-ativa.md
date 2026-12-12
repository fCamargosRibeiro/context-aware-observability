# 07: Redirecionamento com a propagação de campos ativa

**Spec:** SPEC-004 · **CA:** CA-11 · **RF:** RF-07 · **ADR:** ADR-0012 · **Decisões:** S4.13, R3, R7

**What to build:** Com a propagação de campos ativa (a propagação ligada, pelo menos um campo com `outbound-header` e a allowlist com pelo menos uma origem), o starter configura o `RestClient.Builder` auto-configurado para não seguir redirecionamentos, pelo ponto de extensão confirmado no spike do ticket 01. Vale para todas as chamadas desse builder, para qualquer destino: um 3xx volta para a aplicação. Sem a propagação de campos ativa, o redirecionamento segue o comportamento da fábrica, como antes desta spec. Com uma fábrica definida pela aplicação no builder, o redirecionamento é responsabilidade dela, como o spike registrar.

Seam 1 com o servidor embarcado: um destino da allowlist responde 3xx para uma origem fora dela, e o teste roda para cada fábrica listada pelo spike.

**Blocked by:** 01, 03

**Status:** ready-for-agent

- [ ] CA-11: com a propagação de campos ativa, para cada fábrica confirmada pelo spike, a chamada devolve o 3xx à aplicação e a origem fora da allowlist não recebe nenhuma requisição; sem `outbound-header`, ou com a allowlist vazia, o redirecionamento segue o comportamento da fábrica
- [ ] `.\gradlew.bat check` executado com sucesso, com o comando e o resultado registrados abaixo

## Comments
