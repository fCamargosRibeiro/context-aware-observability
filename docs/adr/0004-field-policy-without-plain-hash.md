---
status: accepted
---

# `FieldPolicy` sem hash simples

As políticas de campo são `ALLOW`, `MASK`, `HMAC` e `DROP`. Não existe `HASH`. O padrão é negar: campo não autorizado não é extraído.

**Por quê:** hash simples de dado de baixa entropia (CPF, conta) é revertido por força bruta. Oferecer essa opção na API seria uma armadilha. O `HMAC` usa uma chave fornecida pela aplicação, que nunca fica em arquivo versionado.
