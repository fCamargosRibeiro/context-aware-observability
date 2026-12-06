# 05: Configuração: nomes customizados, validação, desligamento e metadata

**Spec:** SPEC-001 · **CAs:** CA-12, CA-13, CA-20, CA-23 · **RF/RNF:** RF-02, RF-07, RF-11, RF-12, RNF-07

**What to build:**
- O desenvolvedor troca o nome do header e da chave do MDC por propriedades `context-aware.correlation.*`.
- Em aplicação web servlet com o starter habilitado, `context-aware.correlation.header` deve ser um token HTTP válido (RFC 9110 §5.6.2). A chave `context-aware.correlation.mdc-key` não pode estar em branco, ter espaços em branco nas extremidades, conter caracteres de controle em qualquer posição ou ser exatamente `traceId` ou `spanId`. Uma violação impede a inicialização e a mensagem identifica a propriedade pelo nome completo.
- Propriedades omitidas usam os padrões. Fora de uma aplicação web servlet, o starter não registra beans nem valida essas propriedades.
- Com `context-aware.enabled=false`, nenhum bean do starter é registrado, as validações ficam desativadas e a aplicação se comporta como sem o starter.
- O JAR do starter traz metadata de configuração das cinco propriedades para a IDE.

**Blocked by:** 02 (Confiança em IDs recebidos e diagnóstico de rejeição). O CA-12 usa a confiança ligada.

**Status:** ready-for-agent

- [x] CA-12: com confiança ligada, `header=X-Trace-Ref` e `mdc-key=correlation_id`, os logs usam `correlation_id`, a resposta traz em `X-Trace-Ref` o valor recebido e um `X-Correlation-Id` recebido é ignorado
- [x] CA-13: a mesma aplicação sem o starter e com `enabled=false` responde de forma equivalente quanto à correlação: sem header nem chave no endpoint sem instrumentação, e valores coincidentes quando a própria aplicação define `X-Correlation-Id` e `correlationId`
- [x] CA-20: em um contexto servlet com o starter habilitado, cada valor inválido de `header` ou `mdc-key` da [tabela de casos de erro](../spec.md#casos-de-erro) impede a inicialização, e a mensagem identifica a propriedade pelo nome completo. Com as propriedades omitidas, o contexto inicia com o header `X-Correlation-Id` e a chave `correlationId`. Com `context-aware.enabled=false`, o contexto inicia sem beans do starter, tanto com as propriedades omitidas quanto com cada valor inválido. Um contexto não web também inicia sem beans do starter com cada valor inválido.
- [x] CA-23: `META-INF/spring-configuration-metadata.json` do JAR traz nome, tipo, descrição e padrão das cinco propriedades, conforme a tabela da spec
- [x] `.\gradlew.bat check` executado com sucesso, sem regressão

## Evidências

**Implementado em 2026-12-05 com a skill `tdd`, nos seams da spec: inicialização (CA-20), seam 1 (CA-12 e CA-13) e artefato do starter (CA-23). Revisado e aceito em 2026-12-06 (commits `433bf00` e `7209b80`).**

| CA | Teste | Ciclo |
|---|---|---|
| CA-20 | `StarterStartupComponentTest.givenStarterDisabled_…` (`WebApplicationContextRunner` com as duas auto-configurações) | RED (5 beans do starter registrados) → GREEN |
| CA-20 | `StarterStartupComponentTest.givenInvalidConfiguration_…` (6 variantes: `header` vazio e só espaços, `mdc-key` vazia, só espaços, `traceId` e `spanId`) | RED (contexto subia nas 6) → GREEN. A causa raiz nomeia a propriedade completa |
| CA-20 | `…givenStarterDisabledAndInvalidConfiguration_…` (as mesmas 6 variantes) e `…givenPropertiesOmitted_…` | Sem RED (a condição e os padrões vieram dos ciclos anteriores). Mutações temporárias: sem a condição de `enabled` na auto-configuração web, os 6 casos desabilitados falharam; com o padrão de `mdc-key` trocado, o caso das propriedades omitidas falhou. Restaurado |
| CA-12 | `CustomCorrelationNamesComponentTest.givenCustomHeaderAndMdcKey_…` (MockMvc, `X-Trace-Ref` e `X-Correlation-Id` na mesma requisição) | RED (resposta sem `X-Trace-Ref`) → GREEN |
| CA-13 | `StarterDisabledComponentTest.givenSameCallToAppWithoutStarterAndWithStarterDisabled_…` (servidor embarcado, endpoints `/probe` e `/probe/own-correlation`) | Sem RED (`enabled` já implementado no CA-20). Mutação temporária (condição de `enabled` removida das duas auto-configurações): `/probe` falhou, com um UUID no header. `/probe/own-correlation` não detecta essa mutação por definição: pelo RF-08, o header e a chave gravados pela aplicação prevalecem também com o starter ligado. Restaurado |
| CA-23 | `ConfigurationMetadataTest.givenStarterJar_…` (lê o JAR gerado com `ConfigurationMetadataRepositoryJsonBuilder`) | RED (JAR sem `spring-configuration-metadata.json`) → GREEN |

**Decisões de implementação:**

- `context-aware.enabled` é lido por `@ConditionalOnBooleanProperty(matchIfMissing = true)` nas duas auto-configurações (`mdc` e `integration.webmvc`). Desligado, as propriedades nem chegam a ser vinculadas, por isso as validações não rodam.
- A validação fica no construtor compacto de `ContextAwareProperties.Correlation` e lança `IllegalArgumentException` com o nome completo da propriedade. A comparação com `traceId` e `spanId` distingue caixa, como na spec.
- `ContextAwareProperties` ganhou `enabled`, `correlation.header` e `correlation.mdc-key`. `enabled` existe no record para que a metadata o descreva; quem o aplica é a condição.
- `CorrelationFilter` recebe o nome do header, e `MdcProjection` a chave. As constantes fixas saíram.
- A metadata é gerada pelo `spring-boot-configuration-processor` (BOM do Boot), a partir dos `@param` dos records. O teste usa `spring-boot-configuration-metadata` (BOM do Boot, só na suíte unitária), e o Gradle passa o caminho do JAR ao teste.
- **Referência "sem o starter" no CA-13:** a mesma aplicação de teste com as duas auto-configurações do starter em `spring.autoconfigure.exclude`. É o efeito de não ter a dependência, sem precisar de um segundo classpath.
- Fixture de teste: `/probe/own-correlation`, que grava `X-Correlation-Id` e `correlationId` próprios.

Comando: `.\gradlew.bat check --rerun-tasks`. Resultado: `BUILD SUCCESSFUL in 10s`, 100 testes, 0 falhas, 0 erros, 0 ignorados.

**Correções da revisão de 2026-12-06 (`/code-review` contra `651e6b0`):**

- Em 2026-12-06, o mantenedor reaprovou o RF-12, o CA-20 e a tabela de casos de erro da SPEC-001 com as validações ampliadas. Os sete casos acrescentados a `StarterStartupComponentTest.invalidConfigurations` cobrem os valores de header `' X-Correlation-Id'`, `'X Correlation Id'`, `'X-Correlation-Id:'` e um nome com CR/LF, além das chaves do MDC `'traceId '`, `' correlationId'` e `'correlation\nId'`. Os testes passam os valores diretamente ao ambiente para preservar os espaços. RED (contexto subia nos 7) → GREEN.
- **`enabled` com a conversão do binder:** `@ConditionalOnBooleanProperty` só aceita o texto `true`, e `on`, `yes` e `1` desligavam o starter. Agora cada auto-configuração usa uma `Condition` aninhada (`StarterEnabled`) com `Binder`, repetida nas duas porque as fronteiras de componente não permitem compartilhar uma classe interna. Testes `givenEnabledSpelledAsBinderTrue_…` e `givenDisabledSpelledAsBinderFalse_…`. RED (`on`, `yes`, `1`) → GREEN.
- **Construtores dos records do `api`:** sem sobrecargas. Os componentes novos são o contrato da spec aprovada, e não há versão publicada para manter compatível.
- `ConfigurationMetadataTest` falha com mensagem clara quando falta a propriedade `starter.jar` (execução fora do Gradle).
- O caminho do JAR vai ao teste por um `CommandLineArgumentProvider` com `@InputFile @PathSensitive(NONE)`, e o caminho absoluto sai da chave de cache.
- `docs/architecture.md` §5 descreve `enabled` e as validações.

Comando: `.\gradlew.bat check --rerun-tasks`. Resultado: `BUILD SUCCESSFUL in 14s`, 122 testes, 0 falhas, 0 erros.

**Correção pós-revisão de 2026-12-06 (autorizada pelo mantenedor):** `MdcAutoConfiguration` não tinha `@ConditionalOnWebApplication(SERVLET)`, ao contrário do que a spec define ("a auto-configuração só vale para aplicações web servlet"). Numa aplicação não web, o starter registrava a projeção e validava as propriedades, e uma chave inválida derrubava a aplicação. Teste `StarterStartupComponentTest.givenNonWebApplicationWithInvalidConfiguration_…` (`ApplicationContextRunner`, as 13 configurações inválidas): RED (13 falhas) → GREEN. `docs/architecture.md` §5 atualizado. Verificado com o `check` do ticket 06.

## Comments
