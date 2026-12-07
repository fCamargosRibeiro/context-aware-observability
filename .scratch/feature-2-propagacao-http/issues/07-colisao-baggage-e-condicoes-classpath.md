# 07: Falha por colisão com o baggage e condições de classpath

**Spec:** SPEC-002 · **CAs:** CA-11, CA-13 · **RF/RNF:** RF-01, RF-06 · **ADR:** ADR-0009

**What to build:** A auto-configuração da propagação já nasce no ticket 03 condicionada ao starter habilitado, à aplicação web servlet e ao `RestClientCustomizer` do Boot (`spring-boot-restclient`) no classpath. Este ticket verifica essas condições (CA-13).

Nas mesmas condições, a inicialização falha se o nome efetivo do header (inclusive o padrão omitido) constar em `management.tracing.baggage.remote-fields` ou em `management.tracing.baggage.correlation.fields`, sem distinguir caixa. A mensagem nomeia `context-aware.correlation.header` e a propriedade de tracing em conflito. A verificação lê as duas listas pelo `Binder` do ambiente, sem depender das classes do Micrometer, e falha antes da primeira requisição.

Testes de inicialização com `WebApplicationContextRunner` e `ApplicationContextRunner`, como em `StarterStartupComponentTest`; as variantes de classpath usam `FilteredClassLoader`.

**Blocked by:** 03 (Tracer bullet)

**Status:** ready-for-agent

- [ ] CA-11: com o nome efetivo do header (inclusive o padrão omitido) em `remote-fields` ou em `correlation.fields`, com a mesma grafia ou só com caixa diferente, a inicialização falha e a mensagem nomeia `context-aware.correlation.header` e a propriedade em conflito; com um campo alheio nessas listas, o contexto inicia
- [ ] CA-13: sem o Micrometer Tracing, o contexto servlet sem colisão inicia com o customizador registrado, e com o header em `remote-fields` falha com a mesma mensagem do CA-11; sem o `spring-boot-restclient`, ou numa aplicação que não é web servlet, nenhum bean da propagação é registrado e a colisão não impede a inicialização
- [ ] `.\gradlew.bat check` executado com sucesso, sem regressão

## Comments
