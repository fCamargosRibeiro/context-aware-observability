# 03: Tracer bullet: um campo de header `ALLOW` chega ao destino da allowlist

**Spec:** SPEC-004 · **CAs:** CA-04 (parte de header), CA-05, CA-16 · **RF/RNF:** RF-01, RF-02, RF-04, RF-06 (gravação), RF-12, RF-13, RNF-03, RNF-04, RNF-05 · **ADR:** ADR-0002, ADR-0009, ADR-0012

**What to build:** Um campo de header `ALLOW` com `context-aware.fields.<nome>.outbound-header` chega, com o valor recebido, a um destino listado em `context-aware.propagation.field-destinations`; um destino fora da lista recebe só o Correlation ID. A fatia cria o caminho de ponta a ponta:
- **`autoconfigure`:** o record de propriedades ganha `outbound-header` em cada campo e `propagation.field-destinations` (lista, vazia por padrão), com metadata para a IDE. As validações de configuração ficam para o ticket 06.
- **`integration.restclient`:** o interceptor único continua aplicando a regra do Correlation ID (ADR-0009) e passa a consultar o `api` de `propagation` do ticket 02 com o contexto ativo e a URI da chamada, gravando cada par devolvido quando a chamada não tem o header. A precedência do header da aplicação e o caso fora da allowlist com header da aplicação ficam para o ticket 04. Nenhum log nesse caminho.
- **Seam 1:** ao lado de `RestClientPropagationComponentTest`, com o destinatário do `OutboundReceiverConfiguration` na allowlist e uma segunda origem fora dela.

Sem nenhum `outbound-header`, as suítes das SPECs 001, 002 e 003 continuam passando sem alteração, inclusive o CA-19 da SPEC-003.

**Blocked by:** 02

**Status:** ready-for-agent

- [ ] CA-04 (header): o destinatário na allowlist recebe o header de saída do campo de header `ALLOW` com exatamente um valor, o recebido, e também o header de correlação; um campo sem `outbound-header` não chega em nenhum header; nenhum evento da biblioteca durante a chamada
- [ ] CA-05: uma origem fora da allowlist recebe o header de correlação e nenhum header de saída; com a allowlist vazia, nem o destinatário da allowlist recebe headers de saída
- [ ] CA-16: `META-INF/spring-configuration-metadata.json` traz `context-aware.fields` (com `outbound-header` documentado) e `context-aware.propagation.field-destinations`, com tipo e descrição, além das propriedades das SPECs 002 e 003
- [ ] Suítes das SPECs 001, 002 e 003 sem alteração e verdes
- [ ] `.\gradlew.bat check` executado com sucesso, com o comando e o resultado registrados abaixo

## Comments
