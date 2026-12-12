---
status: accepted
---

# A política de campo é aplicada na extração, e o contexto só guarda valores protegidos

Um identificador de negócio lido de um header ou do body passa pela política do seu campo (ADR-0004) **no momento da extração**. O contexto de execução guarda só o resultado: o valor como chegou (`ALLOW`), a máscara (`MASK`) ou o código HMAC (`HMAC`). Um campo `DROP` não entra. O MDC, a leitura pela API do core e a futura propagação (SPEC-004) enxergam o mesmo valor seguro.

A garantia vem do tipo. No `api` do core, o contexto só aceita um campo como `ProtectedValue`, e esse tipo só pode ser criado aplicando uma política a um valor bruto, já validado. Não existe escrita de campo com `String`.

No encaminhamento para a página de erro (despacho `ERROR`), o filtro reabre o escopo com os campos já protegidos da requisição original, sem extrair nem validar de novo.

**Por quê:** pelo driver "segurança por padrão" (`docs/architecture.md` §1), um valor sensível só deve existir onde a aplicação já o tem: no próprio header ou body. O contexto vive num `ThreadLocal`, é lido por listeners e será copiado entre threads (feature 5) e propagado (SPEC-004). Se ele guardasse o valor original, cada saída teria de lembrar de aplicar a política, e a primeira saída nova que esquecesse vazaria o dado.

**Considered Options:**

- **Política na projeção** (o contexto guarda o original, cada saída aplica a política): rejeitada. Cada saída futura repetiria a regra, e uma falha em qualquer uma delas expõe o dado.
- **Original e resultado no contexto, cada saída escolhe:** rejeitada. Tem o risco da opção anterior e o custo de manter dois valores.
- **Escrita com `withField(String, String)`, por convenção de que o chamador já aplicou a política:** rejeitada. A convenção vaza na primeira integração nova. Como o starter é outro módulo e só usa o core pelo `api`, a escrita precisa ser pública, e só um tipo impede o valor bruto.
- **Reextrair os campos no despacho `ERROR`:** rejeitada. Repetiria os diagnósticos e perderia os campos do body, que já não estão disponíveis nesse despacho.

**Consequências:**

- Se a SPEC-004 precisar propagar o valor original de um campo, ela o lê da própria fonte, e não do contexto.
- `context` passa a depender de `security.api`, sem ciclo: `security` não conhece `context`.
- O atributo de requisição usado no despacho `ERROR` guarda só valores protegidos.

> **Nota (2026-12-12, com a SPEC-004, aceita em 2026-12-12):** a primeira consequência fica encerrada. A SPEC-004 não propaga o valor original nem relê a fonte: só sai o valor protegido que está no contexto (ADR-0012).
