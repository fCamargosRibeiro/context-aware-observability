# 07: Falha por colisão com o baggage e condições de classpath

**Spec:** SPEC-002 · **CAs:** CA-11, CA-13 · **RF/RNF:** RF-01, RF-06 · **ADR:** ADR-0009

**What to build:** A auto-configuração da propagação já nasce no ticket 03 condicionada ao starter habilitado, à aplicação web servlet e ao `RestClientCustomizer` do Boot (`spring-boot-restclient`) no classpath. Este ticket verifica essas condições (CA-13).

Nas mesmas condições, a inicialização falha se o nome efetivo do header (inclusive o padrão omitido) constar em `management.tracing.baggage.remote-fields` ou em `management.tracing.baggage.correlation.fields`, sem distinguir caixa. A mensagem nomeia `context-aware.correlation.header` e a propriedade de tracing em conflito. A verificação lê as duas listas pelo `Binder` do ambiente, sem depender das classes do Micrometer, e falha antes da primeira requisição.

Testes de inicialização com `WebApplicationContextRunner` e `ApplicationContextRunner`, como em `StarterStartupComponentTest`; as variantes de classpath usam `FilteredClassLoader`.

**Blocked by:** 03 (Tracer bullet)

**Status:** ready-for-agent

- [x] CA-11: com o nome efetivo do header (inclusive o padrão omitido) em `remote-fields` ou em `correlation.fields`, com a mesma grafia ou só com caixa diferente, a inicialização falha e a mensagem nomeia `context-aware.correlation.header` e a propriedade em conflito; com um campo alheio nessas listas, o contexto inicia
- [x] CA-13: sem o Micrometer Tracing, o contexto servlet sem colisão inicia com o customizador registrado, e com o header em `remote-fields` falha com a mesma mensagem do CA-11; sem o `spring-boot-restclient`, ou numa aplicação que não é web servlet, nenhum bean da propagação é registrado e a colisão não impede a inicialização
- [x] `.\gradlew.bat check` executado com sucesso, sem regressão

## Comments

### Implementação (agente, 2026-12-07)

- **Verificação de colisão:** feita em `RestClientCorrelationAutoConfiguration`, no método que cria o customizador, sob as mesmas condições em que o interceptor é instalado. Lê `management.tracing.baggage.remote-fields` e `management.tracing.baggage.correlation.fields` com `Binder` e `Bindable.listOf(String.class)`, sem classes do Micrometer, e compara com `equalsIgnoreCase`. Na colisão, lança `IllegalStateException` com uma mensagem que nomeia `context-aware.correlation.header`, o header efetivo e a propriedade em conflito. A falha acontece na criação do bean, antes da primeira requisição.
- **Fora desta fatia, por falta de teste que exija:**
  - a mensagem não sugere `context-aware.propagation.enabled=false`, porque a propriedade só nasce no ticket 08;
  - os valores das listas não passam por `strip()`.
- **Testes (`RestClientPropagationStartupComponentTest`, 14 casos):**
  - CA-11: sete colisões, com o padrão omitido e com `X-Fluxo`, nas duas listas, com a mesma caixa e com caixa diferente, mais o caso de campos alheios. Vermelho antes da implementação: os sete contextos iniciavam.
  - CA-13: sem `io.micrometer.tracing`, o contexto inicia com o customizador e falha com a mesma mensagem na colisão. Sem `RestClientCustomizer`, ou fora de servlet, o contexto inicia sem o customizador, com e sem colisão.
- **Mutações** (código restaurado depois de cada uma):
  - Qualquer campo colide: falha o caso de campos alheios.
  - `equals` no lugar de `equalsIgnoreCase`: falham os quatro casos de outra caixa.
  - Exigir `io.micrometer.tracing.Tracer` no `@ConditionalOnClass`: falham os dois casos sem Micrometer.
  - Sem `@ConditionalOnClass(RestClientCustomizer.class)`: falham os dois casos sem `spring-boot-restclient`.
  - Sem `@ConditionalOnWebApplication`: falham os dois casos fora de servlet.

**Verificação:** `.\gradlew.bat check --rerun-tasks` → `BUILD SUCCESSFUL in 16s`, 172 testes, 0 falhas, 0 erros, 0 ignorados.

### Correções da revisão (`/code-review` sobre as alterações não commitadas, 2026-12-07)

- **Corrigido (importante):** com inicialização preguiçosa, a verificação de colisão, que rodava na criação do customizador, só disparava no primeiro `RestClient.Builder`, ou seja, na primeira requisição. Ela passou para um bean próprio, `contextAwareBaggageCollisionCheck`, um `SmartInitializingSingleton` que roda ao fim da subida mesmo com `spring.main.lazy-initialization=true`. Novo teste com o `LazyInitializationBeanFactoryPostProcessor`, o mesmo que essa propriedade registra: RED (o contexto iniciava) → GREEN.
- **Corrigido:** a comparação usa `strip()`. Um valor indexado com espaços em volta (`remote-fields[0]= X-Correlation-Id `), que o `.properties` preserva, escapava da verificação. Novo teste: RED → GREEN.
- **Ajuste de teste:** agora a exceção sai direto da subida, sem um `BeanCreationException` em volta. Por isso, as asserções de mensagem usam `NestedExceptionUtils.getMostSpecificCause` no lugar de `rootCause()`.
- **Sem mudança aqui:** o interceptor não valida o ID do escopo. Isso fica com o ticket 10 (RF-10), que deve entrar antes do encerramento da feature 2.
- **Sem mudança:** o customizador não tem `@Order`. Nas duas ordens possíveis em relação aos customizadores da aplicação, o resultado cai num comportamento já especificado: o header já definido é preservado, ou o CA-17 vale (`set` substitui, `add` duplica).
- **Levado ao ticket 08:** testar as grafias de `context-aware.enabled` também na auto-configuração da propagação, porque `StarterEnabled` agora tem três cópias.

Comando: `.\gradlew.bat check --rerun-tasks`. Resultado: `BUILD SUCCESSFUL in 17s`, 174 testes, 0 falhas, 0 erros, 0 ignorados.
