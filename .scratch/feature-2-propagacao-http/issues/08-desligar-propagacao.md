# 08: Propriedade para desligar a propagação

**Spec:** SPEC-002 · **CAs:** CA-12, CA-14 · **RF/RNF:** RF-07, RNF-05 · **ADR:** ADR-0008, ADR-0009

**What to build:** Nova propriedade `context-aware.propagation.enabled`, padrão `true`, no grupo `propagation` do record de propriedades. Com `false`, nenhum interceptor é instalado e a verificação de colisão não roda; a entrada e os logs da feature 1 continuam iguais. Com `context-aware.enabled=false`, nada da propagação é registrado, seja qual for essa propriedade. A propriedade tem metadata de configuração para a IDE.

**Blocked by:** 07 (Colisão e condições de classpath). O CA-12 verifica que as colisões do CA-11 não impedem a inicialização.

**Status:** ready-for-agent

- [ ] CA-12: com `propagation.enabled=false`, o contexto inicia mesmo com cada colisão do CA-11 e não registra o customizador do starter; no seam 1, com um escopo ativo, a chamada sai sem o header de correlação, e a entrada e os logs seguem como na feature 1. Com `context-aware.enabled=false`, nenhum bean da propagação é registrado
- [ ] CA-14: `META-INF/spring-configuration-metadata.json` do JAR do starter traz as seis propriedades (as cinco da SPEC-001 mais `context-aware.propagation.enabled`) com nome, tipo, descrição e valor padrão; `ConfigurationMetadataTest` passa a esperar seis
- [ ] `.\gradlew.bat check` executado com sucesso, sem regressão

## Comments

### Nota da revisão do ticket 07 (2026-12-07)

- A condição `StarterEnabled` agora existe em três cópias: `MdcAutoConfiguration`, `WebMvcCorrelationAutoConfiguration` e `RestClientCorrelationAutoConfiguration`. No CA-12, os testes de `context-aware.enabled=false` devem cobrir também a auto-configuração da propagação, com as mesmas grafias já testadas para as outras duas em `StarterStartupComponentTest` (por exemplo `FALSE`, `0`, `no`, `off`). Assim as três cópias não divergem.
- A verificação de colisão é o bean `contextAwareBaggageCollisionCheck`, separado do customizador, desde a revisão do ticket 07. O CA-12 deve verificar que, com `propagation.enabled=false`, nenhum dos dois é registrado.
