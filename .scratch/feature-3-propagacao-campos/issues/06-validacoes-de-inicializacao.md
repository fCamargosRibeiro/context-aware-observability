# 06: Validações de inicialização

**Spec:** SPEC-004 · **CAs:** CA-12, CA-13, CA-14, CA-15 · **RF/RNF:** RF-03, RF-09, RF-10, RF-11, RF-12 · **ADR:** ADR-0009, ADR-0012 · **Decisões:** S4.3, S4.12, R2

**What to build:** Com o starter habilitado numa aplicação web servlet, uma configuração perigosa de propagação impede a inicialização, nomeando a propriedade:
- **`outbound-header`, no bind, também com a propagação desligada e com inicialização preguiçosa:**
  - em branco ou fora do token da RFC 9110;
  - proibido, sem distinguir caixa: `Authorization`, `Proxy-Authorization`, `Cookie`, o header de correlação efetivo, `traceparent`, `tracestate`, `baggage` e os headers de controle do R2 (`Host`, `Connection`, `Content-Length`, `Content-Type`, `Transfer-Encoding`, `TE`, `Trailer`, `Upgrade`, `Expect`, `Keep-Alive`, `Proxy-Connection`);
  - repetido entre dois campos, sem distinguir caixa;
  - num campo `MASK`.
- **`field-destinations`:** cada entrada é validada pelo `api` de `propagation` do ticket 02, também com a propagação desligada, e a mensagem nomeia a propriedade e o motivo.
- **Colisão com o baggage, só com a propagação ligada:** um `outbound-header` em `management.tracing.baggage.remote-fields` ou `management.tracing.baggage.correlation.fields`, sem distinguir caixa, lido pelo `Binder` sem classes do Micrometer, ao lado da verificação do header de correlação (ADR-0009). A falha nomeia as duas propriedades.
- **Aceitos, sem aviso:** `DROP` com `outbound-header`; `outbound-header` com a allowlist vazia; allowlist sem nenhum `outbound-header`.
- **Starter desligado ou fora de servlet:** nenhum desses erros impede a inicialização, e nenhum bean desta spec é registrado.

Seam de inicialização, com `WebApplicationContextRunner`, `ApplicationContextRunner` e `FilteredClassLoader`, como `ContextFieldsStartupComponentTest` e `RestClientPropagationStartupComponentTest`.

**Blocked by:** 03

**Status:** ready-for-agent

- [ ] CA-12: cada `outbound-header` inválido, proibido, repetido ou num campo `MASK` falha nomeando a propriedade, também com a propagação desligada e com inicialização preguiçosa; `DROP` com `outbound-header` e `outbound-header` com a allowlist vazia iniciam
- [ ] CA-13: cada entrada inválida de `field-destinations` falha nomeando a propriedade, também com a propagação desligada; a allowlist sem `outbound-header` inicia
- [ ] CA-14: a colisão com `remote-fields` ou `correlation.fields` falha nomeando as duas propriedades, inclusive sem o Micrometer Tracing; com a propagação desligada, inicia
- [ ] CA-15: com o starter desligado (nas grafias do binder) ou fora de servlet, nenhum erro dos CAs 12 a 14 impede a inicialização, e nenhum bean desta spec é registrado
- [ ] `.\gradlew.bat check` executado com sucesso, com o comando e o resultado registrados abaixo

## Comments
