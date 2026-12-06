# 03: Escopos aninhados pelo `api` do core

**Spec:** SPEC-001 · **CAs:** CA-17, CA-18, CA-26 · **RF/RNF:** RF-07, RF-09, RF-10 · **ADR:** ADR-0001, ADR-0010

**What to build:** Um desenvolvedor abre, pelo `api` do core, um escopo de contexto aninhado dentro do escopo da requisição. Ao fechá-lo, inclusive quando o código dentro dele lança exceção (try-with-resources), o contexto externo é restaurado. Ao fechar o escopo externo, volta o contexto anterior a ele. Um fechamento fora do uso correto não restaura um contexto antigo: fechar de novo não tem efeito, fechar um escopo com internos ainda abertos encerra também os internos, e fechar em outra thread lança `IllegalStateException` (achado 1 da revisão de 2026-12-03). Na borda HTTP, os eventos de log acompanham o escopo ativo: o adaptador `mdc` projeta o ID do escopo aninhado enquanto ele está aberto e restaura o anterior ao fechar. O core continua sem SLF4J.

**Blocked by:** 02 (Confiança em IDs recebidos e diagnóstico de rejeição). A parte HTTP do CA-17 envia `X-Correlation-Id: A` com a confiança ligada.

**Status:** ready-for-agent

- [ ] CA-17 (seam 2): com um escopo externo `A`, abrir e fechar um aninhado `B` gera as leituras `A → B → A`. Fechar o externo restaura o contexto anterior a `A`
- [ ] CA-17 (seam 1): com confiança ligada e `X-Correlation-Id: A`, o endpoint emite um evento antes, dentro e depois do escopo aninhado `B`, e o `ListAppender` captura `correlationId` na sequência `A → B → A`
- [ ] CA-18: exceção dentro de um escopo (try-with-resources) restaura o contexto anterior
- [ ] CA-26 (seam 2): com `A`, `B` aninhado e `C` aninhado em `B`: fechar `B` duas vezes não altera o contexto na segunda vez; fechar `B` com `C` aberto volta a `A`, e o fechamento posterior de `C` não altera nada; fechar um escopo em outra thread lança `IllegalStateException` sem alterar o contexto de nenhuma das threads
- [ ] O ArchUnit (CA-21) continua verde: o core sem SLF4J
- [ ] `.\gradlew.bat check` executado com sucesso, sem regressão

## Evidências

_(preencher na implementação)_

## Comments
