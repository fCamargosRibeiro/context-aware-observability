# 04: Validação de configuração e chave do HMAC

**Spec:** SPEC-003 · **CAs:** CA-14, CA-15, CA-16, CA-17, CA-20 · **RF/RNF:** RF-02, RF-12, RF-13, RF-15, RNF-04, RNF-05 · **ADR:** ADR-0004 (acréscimo), ADR-0009

**What to build:** A inicialização falha, nomeando a propriedade, quando a configuração dos campos ou a chave do HMAC é inválida (RF-12):
- **Forma dos campos, validada no bind:**
  - nome fora do kebab-case;
  - `policy` ausente ou desconhecida, com as políticas aceitas na mensagem, inclusive para `HASH`. Confirmar se o relatório de bind do Boot já atende ou se é preciso uma validação própria;
  - `header` em branco ou fora do token da RFC 9110;
  - `header` proibido, sem distinguir caixa: `Authorization`, `Proxy-Authorization`, `Cookie`, o header de correlação efetivo, `traceparent`, `tracestate` e `baggage`.
- **Colisões no MDC (F3.12),** com o nome de qualquer campo declarado, inclusive `DROP`, comparado sem distinguir caixa com:
  - a `mdc-key` efetiva;
  - `traceId` e `spanId`;
  - as entradas de `management.tracing.baggage.correlation.fields`, lidas pelo `Binder`.

  A verificação fica na auto-configuração do MDC, ao lado da do RF-11 da SPEC-002, num bean que não é preguiçoso.
- **Chave do HMAC (RF-13):**
  - `context-aware.security.hmac.key`, em Base64 padrão, com pelo menos 32 bytes decodificados;
  - exigida com algum campo `HMAC` e validada sempre que presente;
  - nunca aparece na mensagem nem na causa.

  O uso da chave pelo filtro (campos de header) e pelo advice (campos de body) chega no ticket 06, com o primeiro teste que extrai um campo `HMAC` (CA-07).
- **Starter desligado ou fora de servlet:** nada é validado.
- **Metadata:** `context-aware.fields` e `context-aware.security.hmac.key`, com descrição. `ConfigurationMetadataTest` é atualizado.

Testes de inicialização com `WebApplicationContextRunner`, `ApplicationContextRunner` e `FilteredClassLoader`, como `MdcKeyCollisionStartupComponentTest`.

**Blocked by:** 03

**Status:** ready-for-agent

- [ ] CA-14: falham, nomeando a propriedade, os nomes `endToEndId`, `1-campo` e `end_to_end`; `policy` ausente; `policy` `HASH`, com as políticas aceitas na mensagem; `header` em branco e com espaço; `header` `authorization`, `Proxy-Authorization`, `COOKIE`, o header de correlação padrão e um configurado (`X-Fluxo`), `traceparent`, `tracestate` e `baggage`. Também falham com inicialização preguiçosa. Dois campos lendo o mesmo header iniciam
- [ ] CA-15: um campo cujo nome coincide, sem distinguir caixa, com a `mdc-key` padrão (`correlationid`), com uma `mdc-key` configurada, com `traceid`, com `spanid` ou com uma entrada de `correlation.fields`, inclusive com política `DROP`, falha nomeando as duas propriedades; sem o Micrometer Tracing no classpath, a colisão com `correlation.fields` falha igual
- [ ] CA-16: com um campo `HMAC`, chave ausente, Base64 inválido ou 31 bytes decodificados falham nomeando `context-aware.security.hmac.key` e o motivo, sem o valor da chave na mensagem nem na causa; sem campo `HMAC`, uma chave inválida presente falha e a ausência inicia; uma chave de 32 bytes inicia
- [ ] CA-17: com `context-aware.enabled=false` (nas grafias do binder) ou fora de servlet, cada erro dos CAs 14 a 16 não impede a inicialização, e nenhum bean desta spec é registrado
- [ ] CA-20: `context-aware.fields` e `context-aware.security.hmac.key` aparecem na metadata do JAR com tipo e descrição, além das seis propriedades da SPEC-002
- [ ] `.\gradlew.bat check` executado com sucesso, com o comando e o resultado registrados abaixo

## Comments

### 2026-12-11: nota da revisão do ticket 03

Uma entrada de campo vazia no YAML (`context-aware.fields.foo:`, sem `header` nem `policy`) pode chegar ao bind como um `Field` nulo e, hoje, derrubar a inicialização com `NullPointerException` em `WebMvcCorrelationAutoConfiguration.headerFields`, sem nomear a propriedade. É um caso de "policy ausente" do CA-14: o teste do CA-14 deve cobri-lo, e a falha deve nomear a propriedade (`context-aware.fields.foo.policy`).
