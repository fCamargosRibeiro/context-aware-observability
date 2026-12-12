# 03: Tracer bullet: um campo de header `ALLOW` chega ao destino da allowlist

**Spec:** SPEC-004 · **CAs:** CA-04 (parte de header), CA-05, CA-16 · **RF/RNF:** RF-01, RF-02, RF-04, RF-06 (gravação), RF-12, RF-13, RNF-03, RNF-04, RNF-05 · **ADR:** ADR-0002, ADR-0009, ADR-0012

**What to build:** Um campo de header `ALLOW` com `context-aware.fields.<nome>.outbound-header` chega, com o valor recebido, a um destino listado em `context-aware.propagation.field-destinations`; um destino fora da lista recebe só o Correlation ID. A fatia cria o caminho de ponta a ponta:
- **`autoconfigure`:** o record de propriedades ganha `outbound-header` em cada campo e `propagation.field-destinations` (lista, vazia por padrão), com metadata para a IDE. As validações de configuração ficam para o ticket 06.
- **`integration.restclient`:** o interceptor único continua aplicando a regra do Correlation ID (ADR-0009) e passa a consultar o `api` de `propagation` do ticket 02 com o contexto ativo e a URI da chamada, gravando cada par devolvido quando a chamada não tem o header. A precedência do header da aplicação e o caso fora da allowlist com header da aplicação ficam para o ticket 04. Nenhum log nesse caminho.
- **Seam 1:** ao lado de `RestClientPropagationComponentTest`, com o destinatário do `OutboundReceiverConfiguration` na allowlist e uma segunda origem fora dela.

Sem nenhum `outbound-header`, as suítes das SPECs 001, 002 e 003 continuam passando sem alteração, inclusive o CA-19 da SPEC-003.

**Blocked by:** 02

**Status:** ready-for-agent

- [x] CA-04 (header): o destinatário na allowlist recebe o header de saída do campo de header `ALLOW` com exatamente um valor, o recebido, e também o header de correlação; um campo sem `outbound-header` não chega em nenhum header; nenhum evento da biblioteca durante a chamada
- [x] CA-05: uma origem fora da allowlist recebe o header de correlação e nenhum header de saída; com a allowlist vazia, nem o destinatário da allowlist recebe headers de saída
- [x] CA-16: `META-INF/spring-configuration-metadata.json` traz `context-aware.fields` (com `outbound-header` documentado) e `context-aware.propagation.field-destinations`, com tipo e descrição, além das propriedades das SPECs 002 e 003
- [x] Suítes das SPECs 001, 002 e 003 sem alteração e verdes
- [x] `.\gradlew.bat check` executado com sucesso, com o comando e o resultado registrados abaixo

## Comments

### 2026-12-12: implementação

Seam 1, combinado com o mantenedor: `FieldPropagationComponentTest`, ao lado de `RestClientPropagationComponentTest`, com `order-id` (header `X-Order-Id`, `ALLOW`, `outbound-header=X-Order-Id`) e `channel-id` (header `X-Channel-Id`, `ALLOW`, sem `outbound-header`).

**Fixtures:**
- `ReceiverInFieldDestinationsConfiguration`: um `DynamicPropertyRegistrar` põe a origem do destinatário, de porta efêmera, em `field-destinations[0]` quando `probe.receiver-in-field-destinations=true`. A classe aninhada `ReceiverInTheAllowlist` liga a propriedade; `EmptyAllowlist` usa o padrão.
- A segunda origem é o mesmo destinatário chamado por `http://localhost:<porta>` em vez de `http://127.0.0.1:<porta>`. Pelo RF-05, IP e nome de host são origens diferentes, e a mesma gravação de headers serve às duas. Endpoint novo: `/probe/outbound/other-origin`; `RecordingReceiver` ganhou `origin()` e `uriViaLocalhostFor(...)`. Os testes existentes não mudaram.

**Produção:**
- `ContextAwareProperties`: `Field` ganhou `outboundHeader`, e `Propagation` ganhou `fieldDestinations` (lista vazia por padrão), com Javadoc que vira a descrição da metadata. A descrição de `context-aware.fields` cita `outbound-header`, porque a metadata de um mapa não traz as propriedades dos valores.
- `RestClientCorrelationAutoConfiguration` monta o `FieldPropagation` do core a partir das propriedades. Uma origem inválida, por enquanto, impede a inicialização com `IllegalStateException` nomeando a propriedade e o motivo, sem a entrada; a mensagem definitiva e os testes são do ticket 06.
- `CorrelationPropagationInterceptor` continua o interceptor único (ADR-0009): depois do Correlation ID, grava cada par devolvido por `headersFor(contexto ativo, URI da chamada)` quando a chamada não tem o header. Sem log.

Vermelho:
- `givenAllowHeaderFieldWithOutboundHeader_whenEndpointCallsTheReceiver_thenItGetsTheReceivedValueOnce` (CA-04): o destinatário recebeu `X-Order-Id` vazio (`Expecting actual: [] to contain exactly ["ORD-42"]`), porque o binder ignorava `outbound-header`.

Testes que passaram de primeira, provados por mutação; o código foi restaurado depois de cada uma, e os testes voltaram a passar:

| Mutação | Testes que falharam |
|---|---|
| M1: `PropagationDestination.matches` devolve sempre `true` | `ReceiverInTheAllowlist > ...whenEndpointCallsAnotherOrigin_thenOnlyTheCorrelationHeaderArrives` (CA-05) |
| M2: `FieldPropagation` ignora a allowlist (`if (true)`) | o anterior e `EmptyAllowlist > ...thenOnlyTheCorrelationHeaderArrives` (CA-05) |
| M3: campo sem `outbound-header` sai com o header de entrada | `ReceiverInTheAllowlist > ...thenItGetsTheReceivedValueOnce` (CA-04, o valor `mobile` chegou) |
| M4: log `debug` no interceptor ao gravar um campo | `ReceiverInTheAllowlist > ...thenItGetsTheReceivedValueOnce` (CA-04, nenhum evento da biblioteca) |
| M5: descrição de `context-aware.fields` sem `outbound-header` | `ConfigurationMetadataTest` (CA-16) |
| M6: sem Javadoc de `fieldDestinations` | `ConfigurationMetadataTest` (CA-16, descrição em branco) |

As suítes das SPECs 001, 002 e 003 continuam sem alteração. A única mudança em teste existente é a esperada pela spec: `ConfigurationMetadataTest` passa a esperar `context-aware.propagation.field-destinations` e a menção a `outbound-header`.

```
.\gradlew.bat check --rerun-tasks
BUILD SUCCESSFUL in 27s
459 testes (456 anteriores + 3 de FieldPropagationComponentTest), 0 falhas, 0 erros, 0 ignorados
```

### 2026-12-12: revisão (`/code-review`)

Conferidos os achados contra a SPEC-004 e os tickets 06 e 07. Nenhum contradiz a spec.

**Janela conhecida até os tickets 06 e 07.** Com esta fatia sozinha, a propagação de campos ainda não tem as garantias de segurança da spec. Por isso a SPEC-004 não pode ser dada como entregue, nem publicada, antes de 06 e 07:
- **RF-07 (ticket 07):** o builder auto-configurado ainda segue 3xx. Se um destino da allowlist redirecionar para uma origem fora dela, os headers de saída vão junto (spike do ticket 01).
- **RF-03, RF-09 (ticket 06):** `outbound-header` ainda não é validado. São aceitos um `outbound-header` num campo `MASK`, que envia o valor mascarado, um nome em branco ou fora do token, que quebra as chamadas à allowlist, e um nome proibido (`Authorization`, `Content-Length`, o header de correlação, que é descartado sem aviso). O header repetido falha sem nomear a propriedade.
- **RF-09 (ticket 06):** `field-destinations` só é validado na criação do customizer. A validação não acontece com `propagation.enabled=false` e fica adiada com inicialização preguiçosa.
- **RF-10 (ticket 06):** a colisão com o baggage ainda não cobre os `outbound-header`.

**Correção na fixture do ticket 03:** com `-Djava.net.preferIPv6Addresses=true`, o destinatário sobe em `::1` e `origin()` e `uriFor(...)` montavam o host sem colchetes. `RecordingReceiver` passou a usar o IP numérico, com colchetes no IPv6 (`hostLiteral()`), e nunca `localhost`, para que `uriViaLocalhostFor(...)` continue sendo outra origem.

Vermelho, antes da correção:
```
$env:JAVA_TOOL_OPTIONS='-Djava.net.preferIPv6Addresses=true'
.\gradlew.bat testComponent --tests '*FieldPropagationComponentTest' --tests '*RestClientPropagationComponentTest' --rerun-tasks --no-daemon
FAILED: FieldPropagationComponentTest (3 testes: IllegalStateException em RestClientCorrelationAutoConfiguration.java:67, entrada inválida na allowlist; IllegalArgumentException na URI)
FAILED: RestClientPropagationComponentTest (3 testes: IllegalArgumentException na URI de uriFor)
```

Verde, depois da correção:
```
$env:JAVA_TOOL_OPTIONS='-Djava.net.preferIPv6Addresses=true'
.\gradlew.bat testComponent --rerun-tasks --no-daemon
BUILD SUCCESSFUL in 23s

.\gradlew.bat check --rerun-tasks
BUILD SUCCESSFUL in 21s
459 testes, 0 falhas, 0 erros, 0 ignorados
```
