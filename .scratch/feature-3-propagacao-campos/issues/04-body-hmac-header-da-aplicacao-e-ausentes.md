# 04: Campo de body `HMAC`, header da aplicação e campos ausentes

**Spec:** SPEC-004 · **CAs:** CA-04 (completo), CA-06, CA-07 · **RF/RNF:** RF-02, RF-03, RF-06, RNF-04 · **ADR:** ADR-0009, ADR-0011, ADR-0012

**What to build:** Os casos de valor e de precedência sobre o caminho do ticket 03:
- **Campo de body `HMAC`:** com `outbound-header`, o código de referência chega ao destinatário quando o endpoint chama depois de ler o body, junto com o campo de header `ALLOW`, cada um com exatamente um valor.
- **Header da aplicação (RF-06):** se a aplicação já definiu o header de saída na chamada, com outra caixa no nome, o valor dela prevalece e sai uma vez só, para uma origem da allowlist; para uma origem fora dela, o header da aplicação chega intacto. O starter nunca remove um header.
- **Campos ausentes:** um campo com `outbound-header` ausente no contexto não gera header: header não enviado, valor inválido e `DROP` por variável de ambiente sobre um campo com `outbound-header` no arquivo. A aplicação inicia normalmente, e a chamada termina com a resposta do destinatário.

Seam 1. O CA-07 acrescenta uma fonte de variáveis de ambiente, como o CA-18 da SPEC-003. Os códigos HMAC esperados são literais de referência.

**Blocked by:** 03

**Status:** ready-for-agent

- [ ] CA-04: com um campo de header `ALLOW` e um de body `HMAC` com `outbound-header`, um campo `ALLOW` sem `outbound-header` e o destinatário na allowlist, o destinatário recebe cada header de saída com exatamente um valor, o recebido e o código de referência, e o header de correlação; o campo sem `outbound-header` não chega; nenhum evento da biblioteca durante a chamada
- [ ] CA-06: o header de saída definido pela aplicação, com outra caixa, prevalece uma vez na origem da allowlist e chega intacto na origem fora dela
- [ ] CA-07: campos ausentes (não enviado, inválido, `DROP` por variável de ambiente) não geram header, a aplicação inicia e a chamada termina com a resposta do destinatário
- [ ] `.\gradlew.bat check` executado com sucesso, com o comando e o resultado registrados abaixo

## Comments
