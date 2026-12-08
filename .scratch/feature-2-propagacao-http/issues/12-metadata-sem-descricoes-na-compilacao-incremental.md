# 12: Metadata sem descrições na compilação incremental

**Spec:** SPEC-002 · **CAs:** CA-14 · **RF/RNF:** RNF-05 (e RNF-07 da SPEC-001)

**What to build:** O `META-INF/spring-configuration-metadata.json` do starter sempre traz as descrições das propriedades, numa compilação completa ou incremental.

Origem: achado 7 da revisão final da feature 2 (`review-final.md`). O problema é anterior à feature 2, e o mantenedor pediu para investigar e corrigir num ticket próprio (2026-12-07).

**Blocked by:** nenhum.

**Status:** ready-for-agent

- [x] Reprodução registrada: depois de alterar uma classe do starter que não seja `ContextAwareProperties`, uma compilação incremental gera o JSON sem descrições
- [x] Causa identificada
- [x] Correção no build: depois da mesma alteração, o JSON mantém as descrições, e `ConfigurationMetadataTest` passa sem `--rerun-tasks`
- [x] `.\gradlew.bat check` executado com sucesso, sem regressão

## Comments

### Implementação (agente, 2026-12-07)

- **Reprodução, antes da correção:** a metadata compilada tinha 6 descrições. Acrescentei um comentário a `CorrelationPropagationInterceptor` e rodei `.\gradlew.bat :observability-spring-boot-starter:compileJava`. O Gradle fez "Incremental compilation of 4 classes", e o `META-INF/spring-configuration-metadata.json` ficou com 0 descrições. Nomes e valores padrão (6) continuaram. Na revisão final, a mesma sequência fez o `ConfigurationMetadataTest` falhar com `[description of context-aware.enabled] Expecting not blank but was: null`.
- **Causa:** o `spring-boot-configuration-processor` 4.1.3 se declara `aggregating` em `META-INF/gradle/incremental.annotation.processors`. Numa compilação incremental, o Gradle reprocessa todos os tipos anotados, mas entrega os inalterados, como `ContextAwareProperties`, já compilados. Classe compilada não tem Javadoc, e é do Javadoc que saem as descrições.
- **Correção:** `options.isIncremental = false` no `compileJava` do starter, com um comentário que explica o motivo. O starter é pequeno, e a compilação completa custa pouco. O core e os exemplos não usam o processador e não mudam.
- **Alternativa descartada:** repetir as descrições em `additional-spring-configuration-metadata.json`. Seriam duas fontes para o mesmo texto.
- **Depois da correção:** a mesma sequência (comentário acrescentado, depois `.\gradlew.bat :observability-spring-boot-starter:test`) recompilou o starter por inteiro. A metadata manteve as 6 descrições, e a suíte passou. Repeti duas vezes. A classe foi restaurada.

**Verificação:** `.\gradlew.bat check` → `BUILD SUCCESSFUL in 1s`; `.\gradlew.bat check --rerun-tasks` → `BUILD SUCCESSFUL in 19s`, 217 testes, 0 falhas, 0 erros, 0 ignorados.
