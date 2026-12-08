# 08: Propriedade para desligar a propagação

**Spec:** SPEC-002 · **CAs:** CA-12, CA-14 · **RF/RNF:** RF-07, RNF-05 · **ADR:** ADR-0008, ADR-0009

**What to build:** Nova propriedade `context-aware.propagation.enabled`, padrão `true`, no grupo `propagation` do record de propriedades. Com `false`, nenhum interceptor é instalado e a verificação de colisão não roda; a entrada e os logs da feature 1 continuam iguais. Com `context-aware.enabled=false`, nada da propagação é registrado, seja qual for essa propriedade. A propriedade tem metadata de configuração para a IDE.

**Blocked by:** 07 (Colisão e condições de classpath). O CA-12 verifica que as colisões do CA-11 não impedem a inicialização.

**Status:** ready-for-agent

- [x] CA-12: com `propagation.enabled=false`, o contexto inicia mesmo com cada colisão do CA-11 e não registra o customizador do starter; no seam 1, com um escopo ativo, a chamada sai sem o header de correlação, e a entrada e os logs seguem como na feature 1. Com `context-aware.enabled=false`, nenhum bean da propagação é registrado
- [x] CA-14: `META-INF/spring-configuration-metadata.json` do JAR do starter traz as seis propriedades (as cinco da SPEC-001 mais `context-aware.propagation.enabled`) com nome, tipo, descrição e valor padrão; `ConfigurationMetadataTest` passa a esperar seis
- [x] `.\gradlew.bat check` executado com sucesso, sem regressão

## Comments

### Nota da revisão do ticket 07 (2026-12-07)

- A condição `StarterEnabled` agora existe em três cópias: `MdcAutoConfiguration`, `WebMvcCorrelationAutoConfiguration` e `RestClientCorrelationAutoConfiguration`. No CA-12, os testes de `context-aware.enabled=false` devem cobrir também a auto-configuração da propagação, com as mesmas grafias já testadas para as outras duas em `StarterStartupComponentTest` (por exemplo `FALSE`, `0`, `no`, `off`). Assim as três cópias não divergem.
- A verificação de colisão é o bean `contextAwareBaggageCollisionCheck`, separado do customizador, desde a revisão do ticket 07. O CA-12 deve verificar que, com `propagation.enabled=false`, nenhum dos dois é registrado.

### Implementação (agente, 2026-12-07)

- **Propriedade:** `ContextAwareProperties` ganha o grupo `propagation`, com o record `Propagation(@DefaultValue("true") boolean enabled)` e a descrição no Javadoc, que o processador leva à metadata.
- **Condição:** `RestClientCorrelationAutoConfiguration` passa a ter `@Conditional({StarterEnabled, PropagationEnabled})`. `PropagationEnabled` lê `context-aware.propagation.enabled` pelo `Binder`, como `StarterEnabled`. Desligada, nem o customizador nem `contextAwareBaggageCollisionCheck` são registrados.
- **Testes:**
  - CA-12, inicialização (`RestClientPropagationStartupComponentTest`):
    - Com `propagation.enabled=false`, cada uma das sete colisões do CA-11 inicia sem os dois beans da propagação e com o filtro da feature 1. Vermelho antes da condição: os sete contextos falhavam pela colisão.
    - Com `context-aware.enabled` igual a `false`, `FALSE`, `0`, `no` e `off`, mesmo com `propagation.enabled=true` e uma colisão, nenhum dos dois beans é registrado (nota da revisão do ticket 07).
  - CA-12, seam 1 (`RestClientPropagationComponentTest.GivenPropagationDisabled`): a chamada feita dentro do escopo da requisição sai sem `X-Correlation-Id`; o ID dos logs continua igual ao header da resposta.
  - CA-14 (`ConfigurationMetadataTest`): passa a exigir as seis propriedades; `context-aware.propagation.enabled` é `java.lang.Boolean`, com padrão `true` e descrição. Vermelho antes do grupo no record.
- **Mutações** (código restaurado depois de cada uma):
  - Sem `PropagationEnabled`: falham as sete colisões com a propagação desligada e o teste do seam 1.
  - Sem `StarterEnabled` na auto-configuração da propagação: falham as cinco grafias.
  - `StarterEnabled` lendo só a palavra `false`: falham `FALSE`, `0`, `no` e `off`. As três cópias da condição ficam presas ao mesmo comportamento.
- **Sem teste próprio:** as grafias alternativas de `context-aware.propagation.enabled` (`off`, `0`…). A condição usa o mesmo `Binder`, mas nenhum CA as exige.

**Verificação:** `.\gradlew.bat check --rerun-tasks` → `BUILD SUCCESSFUL in 14s`, 187 testes, 0 falhas, 0 erros, 0 ignorados.

### Correções da revisão (`/code-review` sobre as alterações não commitadas, 2026-12-07)

- **Corrigido:** o Javadoc de `PROPAGATION_CUSTOMIZER` ainda dizia "o único bean da propagação". Agora menciona os dois beans, o customizador e `contextAwareBaggageCollisionCheck`.
- **Corrigido:** `docs/architecture.md` §5 (parágrafo de configuração) passa a citar `context-aware.propagation.enabled`, com o padrão e o efeito de desligá-la (`CODING_STANDARDS.md` §5).
- **Corrigido:** o teste do CA-12 no seam 1 agora envia `X-Correlation-Id: recebido` com a confiança padrão e exige que o ID dos logs e da resposta seja outro. Isso prova que a entrada segue a política da feature 1 com a propagação desligada. Antes, o teste não trazia ID de entrada.
- **Sem mudança:** um valor inválido em `context-aware.propagation.enabled` (por exemplo `ture`) faz a subida falhar durante a avaliação das condições, com o erro do `Binder` nomeando a propriedade. É o mesmo padrão de `context-aware.enabled`, e a spec não pede teste para valor inválido.

Comando: `.\gradlew.bat check --rerun-tasks`. Resultado: `BUILD SUCCESSFUL in 13s`, 187 testes, 0 falhas, 0 erros, 0 ignorados.
