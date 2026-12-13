# 04: Campo de body `HMAC`, header da aplicação e campos ausentes

**Spec:** SPEC-004 · **CAs:** CA-04 (completo), CA-06, CA-07 · **RF/RNF:** RF-02, RF-03, RF-06, RNF-04 · **ADR:** ADR-0009, ADR-0011, ADR-0012

**What to build:** Os casos de valor e de precedência sobre o caminho do ticket 03:
- **Campo de body `HMAC`:** com `outbound-header`, o código de referência chega ao destinatário quando o endpoint chama depois de ler o body, junto com o campo de header `ALLOW`, cada um com exatamente um valor.
- **Header da aplicação (RF-06):** se a aplicação já definiu o header de saída na chamada, com outra caixa no nome, o valor dela prevalece e sai uma vez só, para uma origem da allowlist; para uma origem fora dela, o header da aplicação chega intacto. O starter nunca remove um header.
- **Campos ausentes:** um campo com `outbound-header` ausente no contexto não gera header: header não enviado, valor inválido e `DROP` por variável de ambiente sobre um campo com `outbound-header` no arquivo. A aplicação inicia normalmente, e a chamada termina com a resposta do destinatário.

Seam 1. O CA-07 acrescenta uma fonte de variáveis de ambiente, como o CA-18 da SPEC-003. Os códigos HMAC esperados são literais de referência.

**Blocked by:** 03

**Status:** ready-for-agent

- [x] CA-04: com um campo de header `ALLOW` e um de body `HMAC` com `outbound-header`, um campo `ALLOW` sem `outbound-header` e o destinatário na allowlist, o destinatário recebe cada header de saída com exatamente um valor, o recebido e o código de referência, e o header de correlação; o campo sem `outbound-header` não chega; nenhum evento da biblioteca durante a chamada
- [x] CA-06: o header de saída definido pela aplicação, com outra caixa, prevalece uma vez na origem da allowlist e chega intacto na origem fora dela
- [x] CA-07: campos ausentes (não enviado, inválido, `DROP` por variável de ambiente) não geram header, a aplicação inicia e a chamada termina com a resposta do destinatário
- [x] `.\gradlew.bat check` executado com sucesso, com o comando e o resultado registrados abaixo

## Comments

### 2026-12-13: implementação

Seam 1. **Nenhuma mudança de produção:** o caminho do ticket 03 já cobria os três comportamentos. O ticket acrescenta só testes e dois pontos de fixture.

**Testes:**
- `FieldPropagationComponentTest` ganhou o campo de body `end-to-end-id` (`HMAC`, `outbound-header=X-End-To-End-Ref`) e a chave fictícia de teste (Base64 de `0123456789abcdef0123456789abcdef`). O código de referência de `E2E-REF-1` é `cc65ef6d519189c5b23ccc102e932e02`, de `printf '%s' 'E2E-REF-1' | openssl dgst -sha256 -hmac 0123456789abcdef0123456789abcdef` (16 primeiros bytes).
  - CA-04: `POST /probe/outbound/body` com `X-Order-Id`, `X-Channel-Id` e o body: chegam `X-Order-Id=[ORD-42]`, `X-End-To-End-Ref=[código]` e o Correlation ID do log; nem `mobile` nem `E2E-REF-1` em nenhum header; nenhum evento da biblioteca.
  - CA-06: `x-order-id: APP-7` definido pela aplicação, com outra caixa. Na origem da allowlist, a chamada com o header recebe só `APP-7`, e a seguinte, sem ele, recebe `ORD-42`. Na outra origem (`localhost`), `APP-7` chega intacto. Endpoint novo: `/probe/outbound/other-origin/explicit-header`.
  - CA-07: parametrizado, com o header não enviado e o valor inválido (129 caracteres em `ALLOW`): nenhum `X-Order-Id`, um Correlation ID, resposta `200`.
- `FieldPropagationEnvironmentOverrideComponentTest` (CA-07, `DROP`): `order-id` com `outbound-header` numa fonte com a precedência de arquivo, e `CONTEXT_AWARE_FIELDS_ORDER_ID_POLICY=DROP` numa `SystemEnvironmentPropertySource` acima dela, como o CA-18 da SPEC-003. O contexto sobe, a chamada termina com `200`, e nenhum header de saída chega.

Todos passaram de primeira, porque o comportamento já existia. Prova por mutação; o código foi restaurado depois de cada uma, e os testes voltaram a passar:

| Mutação | Testes que falharam |
|---|---|
| M1: interceptor grava o campo mesmo com o header da aplicação (`set` sem checar) | CA-06, origem da allowlist |
| M2: interceptor usa `add` sem checar | CA-06, origem da allowlist |
| M3: interceptor remove `x-order-id` da chamada | CA-06, nas duas origens |
| M4: só campos com header de entrada saem (o de body fica de fora) | CA-04 |
| M5: `FieldPropagation` grava campo ausente com valor vazio | CA-07, `header não enviado`, `valor inválido` e o `DROP` por ambiente |
| M6: `DROP` produz o valor bruto, no `CorrelationFilter` e no `FieldProtector` | CA-07, `DROP` por ambiente |

Observação sobre a M6: na primeira tentativa, só o `FieldProtector` foi mutado, e o teste continuou verde, porque o `CorrelationFilter` já pula os campos de header `DROP` antes do protetor (RF-04 da SPEC-003). O teste não é fraco: as duas camadas barram o `DROP`, e com as duas mutadas ele falha.

```
.\gradlew.bat check --rerun-tasks
BUILD SUCCESSFUL in 24s
465 testes (459 anteriores + 6 novos), 0 falhas, 0 erros, 0 ignorados
```
