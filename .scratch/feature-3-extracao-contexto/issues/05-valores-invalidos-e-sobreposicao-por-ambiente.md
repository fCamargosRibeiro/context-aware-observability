# 05: Valores inválidos de header e sobreposição por variável de ambiente

**Spec:** SPEC-003 · **CAs:** CA-08 (parte de header), CA-18 · **RF/RNF:** RF-01, RF-02, RF-03, RF-09, RNF-04 · **ADR:** ADR-0005

**What to build:**
- **Valor inválido num campo de header:** o campo é omitido, e o starter emite exatamente um DEBUG por campo, dentro do escopo (com o Correlation ID), com o nome do campo e o motivo, nunca o valor (RF-09). A requisição segue normalmente.
  - Header repetido, em duas linhas ou com valores separados por vírgula, é inválido, como no ADR-0005.
  - Um header vazio e um campo `DROP` não geram evento.
- **CA-18:** `CONTEXT_AWARE_FIELDS_END_TO_END_ID_POLICY=DROP` sobrepõe a política do campo `end-to-end-id` declarado no arquivo, sem criar outro campo. O comportamento foi verificado no Boot 4.1.3 em 2026-12-10; o teste o fixa no seam 1 com uma `SystemEnvironmentPropertySource` acrescentada ao ambiente.

A parte do CA-08 com campos de body (129 caracteres e CR/LF) fica no ticket 06.

**Blocked by:** 03

**Status:** ready-for-agent

- [ ] CA-08 (header): um header `ALLOW` com espaço interno, o mesmo header em duas linhas e o mesmo header com dois valores separados por vírgula omitem o campo; o starter emite exatamente um DEBUG por campo omitido, com o nome do campo, o motivo e o Correlation ID; nenhum evento contém o valor recebido; a resposta é a do endpoint; header vazio e campo `DROP` não geram evento
- [ ] CA-18: com `end-to-end-id` `ALLOW` no arquivo e `CONTEXT_AWARE_FIELDS_END_TO_END_ID_POLICY=DROP` no ambiente, o campo não aparece em nenhum evento e nenhum outro campo é criado
- [ ] `.\gradlew.bat check` executado com sucesso, com o comando e o resultado registrados abaixo

## Comments
