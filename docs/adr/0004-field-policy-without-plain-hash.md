---
status: accepted
---

# `FieldPolicy` sem hash simples

As políticas de campo são `ALLOW`, `MASK`, `HMAC` e `DROP`. Não existe `HASH`. O padrão é negar: campo não autorizado não é extraído.

**Por quê:** hash simples de dado de baixa entropia (CPF, conta) é revertido por força bruta. Oferecer essa opção na API seria uma armadilha. O `HMAC` usa uma chave fornecida pela aplicação, que nunca fica em arquivo versionado.

**Forma concreta das políticas** (acréscimo de 2026-12-10, **aceito em 2026-12-11**, a partir do grilling da feature 3; decisões F3.6 a F3.9 e F3.17 em `.scratch/feature-3-extracao-contexto/grilling.md`):

- **`ALLOW`:** o valor como chegou, depois da validação de formato.
- **`MASK`:** `***` seguido dos 4 últimos caracteres (ex.: `***8901`), ou só `***` quando o valor tem menos de 8 caracteres. O tamanho original não é preservado, porque também revela o tipo do dado. Uma máscara configurável por campo fica para quando houver caso concreto.
- **`HMAC`:** HMAC-SHA256 sobre os bytes UTF-8 **só do valor**, sem o nome do campo. O resultado é o hexadecimal minúsculo dos 16 primeiros bytes (32 caracteres). O mesmo valor gera o mesmo código em qualquer campo e em qualquer serviço com a mesma chave, o que permite correlacionar o identificador sem revelá-lo. Serviços que não devem ter códigos comparáveis usam chaves diferentes.
- **Chave do HMAC:** `context-aware.security.hmac.key`, em Base64 padrão, com pelo menos 32 bytes decodificados (ex.: `openssl rand -base64 32`). Base64 aceita a chave aleatória que as ferramentas de segredo geram; uma frase em texto puro com 32 bytes teria pouca entropia.
- **`DROP`:** campo declarado e desligado. A entrada continua no registro, mas o campo não é extraído. Serve para desligar um campo por perfil ou variável de ambiente sem apagar a configuração. Campo não declarado continua não sendo extraído, como já dizia este ADR.
