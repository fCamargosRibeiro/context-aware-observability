---
status: accepted
---

# O contexto de execução é a fonte de verdade; o MDC é um adaptador

A biblioteca mantém o próprio contexto de execução (técnico e de negócio). O SLF4J MDC é só uma projeção desse contexto para logging. O ciclo de vida usa um `ContextScope` (`AutoCloseable`) que guarda o contexto anterior e o **restaura** ao fechar, inclusive com exceção e em escopos aninhados. A biblioteca nunca chama `MDC.clear()` e só altera as próprias chaves.

**Por quê:** `MDC.clear()` apaga o que outros instrumentadores, como Micrometer e OpenTelemetry, colocaram no MDC. E depender do MDC como estado prenderia a biblioteca ao logging e a threads.

**Consequência:** o armazenamento do contexto é desenhado desde o início para poder ser registrado como `ThreadLocalAccessor` do Micrometer Context Propagation (ADR-0002).
