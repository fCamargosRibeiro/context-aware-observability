# 06: Campos do body com `@ContextField`

**Spec:** SPEC-003 · **CAs:** CA-05, CA-07, CA-08 (parte de body), CA-09, CA-17 (advice), CA-19 (parte de body) · **RF/RNF:** RF-04, RF-05, RF-07, RF-08, RF-09, RF-10, RF-14, RF-15, RNF-01, RNF-04 · **ADR:** ADR-0003, ADR-0010, ADR-0011

**What to build:**
- **Core, componente `extraction` (novo):**
  - a anotação `@ContextField` (`@Target(RECORD_COMPONENT)`, retenção em runtime);
  - a leitura dos componentes anotados de um record, sem Spring:
    - texto canônico de `String`, `int`, `long` e seus wrappers, `BigInteger`, `UUID` e `enum` (`name()`);
    - `null` como ausente;
    - records aninhados ignorados;
    - tipo não suportado, nome repetido no record, componente que aponta para um campo de header e nome não declarado informados com motivo, sem valor.

  A inspeção de um tipo de record pode ser guardada.
- **Starter, `integration.webmvc`:** um `RequestBodyAdvice` que, no `afterBodyRead` de um `@RequestBody` cujo tipo é record:
  - lê os campos de body declarados;
  - aplica a política com a chave do HMAC configurada no ticket 04;
  - abre um escopo aninhado com `ExecutionContext.current()` mais esses campos, sem fechá-lo (ADR-0010).

  Cada campo omitido gera um DEBUG, como no ticket 05. Nenhuma situação falha a requisição.

  O advice segue as mesmas condições dos beans do ticket 04: com o starter desligado ou fora de servlet, não é registrado (CA-17).
- **Starter, filtro de correlação:** a chave do HMAC configurada no ticket 04 passa a ser usada também nos campos de header, para que um campo de header `MASK` ou `HMAC` saia protegido desde a primeira linha (RF-07).
- **Seam 1:** a aplicação de teste ganha um endpoint `POST` com um record anotado.
- **`docs/architecture.md` §4:** a linha de `extraction` reflete o `api` real. A suíte de arquitetura continua verde.

O atributo da requisição para o despacho `ERROR` fica no ticket 07.

**Blocked by:** 04, 05

**Status:** ready-for-agent

- [ ] CA-05: a extração do core devolve o texto canônico de cada tipo aceito, trata `null` como ausente, ignora o record aninhado e informa com motivo, sem valor, o tipo não suportado (`BigDecimal`), o nome repetido e os componentes que apontam para um campo de header ou para um nome não declarado
- [ ] CA-07: com campos de body `ALLOW`, `MASK` e `HMAC`, um componente sem anotação e um campo de header `HMAC`, o evento "antes do body" traz o código de referência do campo de header e nenhum campo do body; o evento do endpoint traz o valor `ALLOW`, a máscara e os códigos de referência; o componente sem anotação não aparece; nenhum evento contém o valor original dos campos `MASK` e `HMAC`
- [ ] CA-08 (body): um campo de body com 129 caracteres e um com CR/LF são omitidos, com exatamente um DEBUG cada, com o nome, o motivo e o Correlation ID, sem o valor; um componente `null` não gera evento
- [ ] CA-09: um `@ContextField` apontando para um campo de header, um para um nome não declarado, dois componentes com o mesmo nome e um componente `BigDecimal` anotado não entram no contexto; cada situação gera exatamente um DEBUG com o nome do componente e o motivo, sem valor; a requisição termina normalmente
- [ ] CA-17 (advice): com `context-aware.enabled=false` ou fora de servlet, o advice não é registrado, e o teste do CA-17 do ticket 04 passa a verificá-lo
- [ ] CA-19 (body): com campos de body e uma chamada de saída pelo `RestClient` do builder auto-configurado, o destinatário recebe só o header de correlação, e nenhum header da resposta nem da chamada de saída contém valor de campo
- [ ] Suíte de arquitetura verde e `docs/architecture.md` §4 atualizado
- [ ] `.\gradlew.bat check` executado com sucesso, com o comando e o resultado registrados abaixo

## Comments
