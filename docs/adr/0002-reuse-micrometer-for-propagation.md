---
status: accepted
---

# Propagação apoiada no Micrometer, não um mecanismo próprio

O valor da biblioteca está em extrair, aplicar a política, normalizar e decidir **o que** propagar. **Como** propagar fica com o que o ecossistema já oferece:

- **Micrometer Tracing presente:** os campos autorizados viram baggage (`management.tracing.baggage.remote-fields` e `correlation.fields`).
- **Micrometer Tracing ausente:** um interceptor próprio do `RestClient`.
- **Threads (feature futura):** o contexto é registrado como `ThreadLocalAccessor` do Micrometer Context Propagation.

**Por quê:** o Spring Boot já inclui correlation IDs nos logs e propaga baggage. Um sistema paralelo de headers competiria com o que todo projeto Spring já tem.

**Considered Options:** mecanismo próprio de headers para todos os clientes, que foi rejeitado por duplicar o Micrometer e divergir dele.
