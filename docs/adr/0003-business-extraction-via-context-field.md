---
status: accepted
---

# Extração no MVP: headers por YAML e `@ContextField` no DTO

No MVP, os dados de negócio vêm de `@ContextField` em componentes de record, lidos no `RequestBodyAdvice.afterBodyRead` (o body já desserializado). Headers vêm de mapeamento em YAML. Tudo passa pela allowlist e pela `FieldPolicy` (ADR-0004).

**Considered Options:**

- **Convenção de nomes:** rejeitada. É implícita, e uma biblioteca não sabe o que é importante pelo nome do campo.
- **JsonPath no body:** rejeitado. Desserializa duas vezes e aumenta a superfície de ataque.
- **SpEL (`@ContextMapping`):** adiado para a fase 2, para enriquecimento em métodos internos.
- **SPI `ContextExtractor`:** entra só quando surgir um caso que a annotation não resolva.

**Consequência:** o DTO depende de uma annotation da biblioteca. É o mesmo tipo de acoplamento que se aceita com as annotations do Jackson.
