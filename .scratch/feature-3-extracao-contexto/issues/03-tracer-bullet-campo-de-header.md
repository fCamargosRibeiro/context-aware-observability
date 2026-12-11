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

- [x] CA-06: com um campo de header `ALLOW` e `trust-inbound=false`, o evento "antes do body" e o evento do endpoint trazem o campo com o valor recebido, e a leitura pela API do core devolve o mesmo valor
- [x] CA-19 (header): com campos de header e uma chamada de saída pelo `RestClient` do builder auto-configurado, o destinatário recebe só o header de correlação, e nenhum header da resposta nem da chamada de saída contém valor de campo
- [x] Suítes das SPECs 001 e 002 sem alteração e verdes
- [x] `.\gradlew.bat check` executado com sucesso, com o comando e o resultado registrados abaixo

## Comments

### 2026-12-11: implementação

Seam 1, combinado com o mantenedor: `HeaderFieldComponentTest`, com a fixture `ContextFieldsProbeConfiguration` importada só pelos testes da feature 3 (o evento "antes do body" sai de um `HandlerInterceptor.preHandle`, depois de todos os filtros e antes da leitura do `@RequestBody`) e o endpoint `GET /probe/fields`, que devolve `ExecutionContext.current().fields()`.

- **`autoconfigure`:** `ContextAwareProperties` ganha `fields` (`Map<String, Field>`, vazio por padrão), com `Field(String header, FieldPolicy policy)`. Sem validação: ticket 04.
- **`integration.webmvc`:** o filtro recebe os campos com `header` e os acrescenta, já protegidos pelo `FieldProtector`, ao contexto que abre com o Correlation ID, sem depender de `trust-inbound`. Valor recusado é só omitido por ora (o DEBUG e o header repetido são do ticket 05). Usa `FieldProtector.withoutHmacKey()`; a chave chega nos tickets 04 e 06. O despacho `ERROR` continua reabrindo só com o Correlation ID (ticket 07).
- **`mdc`:** `MdcProjection` recebe os nomes declarados e aplica o RF-10 inteiro, como o ticket pede: grava os presentes, remove os ausentes e, ao fechar, restaura o valor anterior de cada chave. Os testes da remoção e da restauração são do ticket 07 (CA-10 e CA-13).
- **Provas por mutação:** com o filtro sem acrescentar o campo, os três testes do CA-06 falham; com o MDC sem projetar os campos, os dois de log falham. O CA-19 passou de primeira e falha com o interceptor de saída enviando o campo num header e com o filtro devolvendo o campo na resposta. O código foi restaurado depois de cada mutação.
- **`ConfigurationMetadataTest`** (autorizado pelo mantenedor): `context-aware.fields` entra nas chaves esperadas do `containsOnlyKeys`, porque o ticket cria a propriedade. Tipo e descrição ficam para o CA-20, no ticket 04. Fora isso, as suítes das SPECs 001 e 002 não mudaram e passam.

```
.\gradlew.bat check --rerun-tasks
BUILD SUCCESSFUL in 19s
284 testes (280 anteriores + 4 de HeaderFieldComponentTest), 0 falhas, 0 erros, 0 ignorados
```

### Revisão (`/code-review` sobre as alterações não commitadas, 2026-12-11)

Os seis achados procedem. Por decisão do mantenedor, o código deste ticket não muda: são estados que os tickets 04 e 05 fecham, e proteções provisórias aqui seriam código fora do ticket. Até lá, ficam abertos:

1. **Campo de header `HMAC`:** o filtro usa `FieldProtector.withoutHmacKey()`, e toda requisição com o header falha com 500. O ticket 04 exige a chave (CA-16), e o ticket 06 liga a chave ao filtro; o CA-07 do ticket 06 já inclui um campo de header `HMAC`, com o código de referência desde o evento "antes do body".
2. **Campo sem `policy`:** `NullPointerException` no filtro em toda requisição com o header. Recusado na inicialização pelo CA-14 (ticket 04).
3. **Nome fora do kebab-case:** `IllegalArgumentException` do `withField` em toda requisição com o header. Recusado na inicialização pelo CA-14 (ticket 04).
4. **Campo com o nome da `mdc-key`:** o `MdcProjection` guarda duas vezes o valor anterior da mesma chave, e o Correlation ID some do MDC ou vaza para a próxima unidade de trabalho da thread. É o estado mais grave da lista; a colisão é recusada na inicialização pelo CA-15 (ticket 04).
5. **Header proibido** (o de correlação, `Cookie`, `Proxy-Authorization`, os de tracing): lido sem restrição; com o header de correlação, o valor recebido vai para o log mesmo com `trust-inbound=false`. Recusado na inicialização pelo CA-14 (ticket 04).
6. **Header repetido:** aceito com o primeiro valor, porque o filtro usa `getHeader`. É a parte de header do CA-08 (ticket 05).

### Segunda revisão (`/code-review`, 2026-12-11)

Oito achados. Os de número 1 a 4 e 6 repetem os seis acima, já registrados com a decisão do mantenedor, e continuam sem mudança. Os três novos também ficam registrados sem mudança de código:

7. **Despacho `ERROR` sem os campos de header:** o filtro reabre o escopo só com o Correlation ID, e a projeção remove as chaves declaradas ausentes; os logs da página de erro saem sem os campos. Não é regressão (antes deste ticket não havia campos). É o RF-11, implementado no ticket 07 (CA-12).
8. **Entrada vazia no YAML** (`context-aware.fields.foo:`): se o binder entregar um `Field` nulo, a inicialização falha com `NullPointerException` em `WebMvcCorrelationAutoConfiguration.headerFields`, sem nomear a propriedade. Não verificado. A aplicação já não sobe; só a mensagem é ruim. Fica com o CA-14 do ticket 04 ("policy ausente"), registrado num comentário lá.
9. **`ConfigurationMetadataTest` alterado com o critério "suítes sem alteração" marcado:** a alteração foi autorizada pelo mantenedor e está registrada no comentário de implementação acima. Sem mudança.
