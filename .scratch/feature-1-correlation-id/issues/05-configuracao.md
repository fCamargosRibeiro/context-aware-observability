# 05: Configuração: nomes customizados, validação, desligamento e metadata

**Spec:** SPEC-001 · **CAs:** CA-12, CA-13, CA-20, CA-23 · **RF/RNF:** RF-02, RF-07, RF-11, RF-12, RNF-07

**What to build:**
- O desenvolvedor troca o nome do header e da chave do MDC por propriedades `context-aware.correlation.*`.
- Uma configuração inválida falha na inicialização, nomeando a propriedade completa: header ou chave em branco, ou chave igual a `traceId` ou `spanId`.
- Propriedades omitidas usam os padrões.
- Com `context-aware.enabled=false`, nenhum bean do starter é registrado, as validações ficam desativadas e a aplicação se comporta como sem o starter.
- O JAR do starter traz metadata de configuração das cinco propriedades para a IDE.

**Blocked by:** 02 (Confiança em IDs recebidos e diagnóstico de rejeição). O CA-12 usa a confiança ligada.

**Status:** ready-for-agent

- [ ] CA-12: com confiança ligada, `header=X-Trace-Ref` e `mdc-key=correlation_id`, os logs usam `correlation_id`, a resposta traz em `X-Trace-Ref` o valor recebido e um `X-Correlation-Id` recebido é ignorado
- [ ] CA-13: a mesma aplicação sem o starter e com `enabled=false` responde de forma equivalente quanto à correlação: sem header nem chave no endpoint sem instrumentação, e valores coincidentes quando a própria aplicação define `X-Correlation-Id` e `correlationId`
- [ ] CA-20: com o starter habilitado, `header` ou `mdc-key` em branco, ou `mdc-key` igual a `traceId` ou `spanId`, faz a inicialização falhar nomeando a propriedade completa. Com as propriedades omitidas, o contexto inicia com os padrões. Com `enabled=false`, o contexto inicia sem beans do starter, com propriedades omitidas e com cada configuração inválida
- [ ] CA-23: `META-INF/spring-configuration-metadata.json` do JAR traz nome, tipo, descrição e padrão das cinco propriedades, conforme a tabela da spec
- [ ] `.\gradlew.bat check` executado com sucesso, sem regressão

## Evidências

_(preencher na implementação)_

## Comments
