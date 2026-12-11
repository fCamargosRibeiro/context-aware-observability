# 03: Tracer bullet: um campo de header `ALLOW` nos logs

**Spec:** SPEC-003 · **CAs:** CA-06, CA-19 (parte de header) · **RF/RNF:** RF-01, RF-07, RF-10, RF-14, RNF-03, RNF-04 · **ADR:** ADR-0005, ADR-0011

**What to build:** Um campo declarado como `context-aware.fields.<nome>.header` com `policy: ALLOW` aparece em todas as linhas de log da requisição, desde a primeira. A fatia cria o caminho de ponta a ponta:
- **`autoconfigure`:** o record de propriedades ganha `fields`, um mapa de nome para `header` e `policy`. As validações de configuração ficam para o ticket 04.
- **`integration.webmvc`:** o filtro de correlação extrai os campos de header ao abrir o escopo da requisição, junto com o Correlation ID, independentemente de `trust-inbound` (F3.24), aplicando a política pelo `api` de `security`.
- **`mdc`:** a projeção passa a cobrir os campos declarados. Ao ativar um contexto, grava os presentes e remove os ausentes; ao fechar, restaura o valor anterior de cada chave (RF-10). Só altera as chaves dos campos declarados e a do Correlation ID.
- **Seam 1:** na aplicação de teste, um ponto que emite o evento "antes do body", depois do filtro de correlação e antes da leitura do body.
- **CA-19 (parte de header; a de body fica no ticket 06):** os campos não vão para a resposta nem para as chamadas de saída. Reaproveita o destinatário do `OutboundReceiverConfiguration`.

Sem nenhum campo declarado, as suítes das SPECs 001 e 002 continuam passando sem alteração.

**Blocked by:** 02

**Status:** ready-for-agent

- [ ] CA-06: com um campo de header `ALLOW` e `trust-inbound=false`, o evento "antes do body" e o evento do endpoint trazem o campo com o valor recebido, e a leitura pela API do core devolve o mesmo valor
- [ ] CA-19 (header): com campos de header e uma chamada de saída pelo `RestClient` do builder auto-configurado, o destinatário recebe só o header de correlação, e nenhum header da resposta nem da chamada de saída contém valor de campo
- [ ] Suítes das SPECs 001 e 002 sem alteração e verdes
- [ ] `.\gradlew.bat check` executado com sucesso, com o comando e o resultado registrados abaixo

## Comments
