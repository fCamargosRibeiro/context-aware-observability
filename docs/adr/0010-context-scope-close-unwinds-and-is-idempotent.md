---
status: accepted
---

# Fechar um `ContextScope` desempilha os escopos internos e é idempotente

O ADR-0001 define que fechar um `ContextScope` restaura o contexto anterior. Este ADR define o fechamento fora do uso correto, que passa a fazer parte do contrato do `api` do core (SPEC-001, CA-26):

| Situação | Efeito do `close()` |
|---|---|
| Escopo já fechado | Nenhum. O contexto atual não muda. |
| Escopo com escopos internos ainda abertos | Encerra também os internos e restaura o contexto anterior ao escopo fechado. O `close()` posterior de um interno encerrado assim não tem efeito. |
| Thread diferente da que abriu o escopo | Lança `IllegalStateException` e não altera o contexto de nenhuma das threads. |

**Por quê:** fechar o escopo de fora sempre deixa a thread no estado anterior a ele, mesmo quando a aplicação esquece um escopo interno aberto. O escopo da requisição, aberto pelo filtro do Web MVC, garante assim que o Correlation ID de uma requisição não sobra na thread do pool para a próxima. Antes, o fechamento restaurava o contexto anterior guardado na abertura sem verificar nada: um segundo `close()` ou um fechamento fora de ordem reativava um contexto antigo (achado 1 da revisão de 2026-12-03).

Em outra thread não há contexto seguro a restaurar. O core não depende de SLF4J (CA-21), então não pode registrar o uso errado em log e o sinaliza com exceção.

**Considered Options:**

- **Lançar `IllegalStateException` no fechamento fora de ordem, sem mexer no contexto:** rejeitada. Se a aplicação esquece um escopo interno aberto, o fechamento do escopo da requisição falha e o escopo interno fica ativo na thread do pool, um vazamento pior que o comportamento anterior.
- **Ignorar o fechamento fora de ordem:** rejeitada. Esconde o erro e também deixa o escopo interno ativo.
- **Restaurar sempre o contexto guardado na abertura (comportamento anterior):** rejeitada. Um fechamento repetido ou fora de ordem reativa um contexto antigo.

**Consequência:** cada escopo precisa saber se ainda está aberto e qual escopo está ativo na sua thread. O armazenamento continua por thread e pronto para virar `ThreadLocalAccessor` (ADR-0001, RNF-04).
