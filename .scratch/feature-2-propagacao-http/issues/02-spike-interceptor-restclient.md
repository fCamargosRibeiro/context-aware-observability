# 02 — Repetir o spike de propagação com um único interceptor do RestClient

Status: resolved

**Execução autorizada e concluída. Evidências aguardam revisão do mantenedor.** Verificar se a alternativa definida no [ADR-0002](../../../docs/adr/0002-reuse-micrometer-for-propagation.md) atende ao [ADR-0009 proposto](../../../docs/adr/0009-propagate-active-scope-correlation-id-via-restclient.md). Usar os [resultados do ticket 01](01-spike-baggage-otel.md) como referência e preservar suas evidências.

## Montagem e observação

Reutilizar o emissor e o destinatário HTTP local com Spring Boot 4.1.3 e bridge OTel 1.7.3. Usar o builder auto-configurado e instalar uma única vez o interceptor que lê o contexto do core (identificar a fixture caso o core ainda esteja indisponível). Remover do experimento a escrita de correlação via `createBaggageInScope` e o registro automático do campo remoto. Capturar no destinatário todas as ocorrências do header configurado, `baggage` W3C e `traceparent`. Conferir que o trace de entrada continua nas saídas instrumentadas e que um campo de baggage independente com valor sintético chega intacto. Cobrir também o mesmo interceptor sem tracing, sem exigir os headers próprios do tracer nessa variante.

## Cinco cenários e resultados esperados

1. **Header configurável e colisão no startup.** Com `context-aware.correlation.header=X-Fluxo` e somente um campo alheio em `remote-fields`, iniciar normalmente e receber um único `X-Fluxo` com o ID ativo. Em inicializações separadas, listar `X-Fluxo` e depois `x-fluxo` junto do campo alheio: ambas devem falhar antes da primeira requisição, nomeando as duas propriedades. Repetir com o nome padrão omitido e `x-correlation-id` listado. Com a propagação desligada, a mesma colisão permite iniciar e o starter não instala o interceptor.
2. **Entrada descartada e saída após o fechamento.** Com confiança desligada, receber `X-Correlation-Id: forjado`. Dentro do escopo, o destinatário recebe o UUID dos logs. Após fechá-lo, confirmar pelo `traceId` e `spanId` que o mesmo span de entrada ainda está ativo antes da segunda chamada: o header dedicado deve estar ausente. Em ambas, procurar o valor descartado também no baggage W3C. Repetir enviando a chave de correlação também no `baggage` W3C de entrada, junto de um campo independente. Registrar o que o propagador extraiu antes da resolução e o que chegou nas duas saídas. Se a chave descartada for reenviada, registrar a divergência mesmo quando o header dedicado estiver correto.
3. **Aninhamento e exceção.** Fazer três chamadas, antes de abrir B, dentro de B e após retornar a A. Repetir lançando exceção em B e capturando-a em A antes da terceira chamada. Os eventos de log e os headers recebidos devem mostrar `A → B → A` nas duas variantes.
4. **Header explícito (F2.7).** No escopo A, definir B na primeira chamada e omitir o header na segunda. O destinatário recebe um único B e depois um único A. O contexto e os logs locais permanecem com A.
5. **Job sem span prévio.** Fazer uma chamada sem contexto, outra dentro de um escopo manual com ID `job-1` e registrar a ausência de span prévio antes de cada chamada. Esperar header ausente e depois um único `job-1`. Verificar também a propagação do contexto manual com tracing desligado.

## Evidências para decisão

Registrar versões efetivas, configuração, comando reproduzível, status e diagnóstico das inicializações e, por chamada, contexto, evento de log, span quando aplicável e valores recebidos em cada header. Distinguir header ausente de chave presente dentro de `baggage`. Comparar explicitamente os cenários 2 e 4 com o ticket 01. Registrar limitações da fixture e encaminhar os resultados ao mantenedor para revisão do ADR-0009.

### Resultado do spike

**Recomendação ao mantenedor: manter o ADR-0009 proposto.** O interceptor resolveu as duas falhas do ticket 01 no header dedicado. Resta uma divergência no cenário 2: o propagador W3C extrai e reenvia a chave homônima recebida dentro de `baggage`. Isso ocorre mesmo com apenas `X-Other` em `remote-fields`. A validação de colisão no startup não abrange dados recebidos em runtime.

| Cenário | Observação no destinatário | Avaliação |
|---|---|---|
| 1. Configuração | Com `X-Fluxo`, chegou uma ocorrência com `custom-1`. As três colisões previstas geraram erro antes das chamadas com os nomes completos das duas propriedades. Com a propagação desligada, o contexto iniciou sem o customizer e o header dedicado ficou ausente apesar do escopo ativo. | Atendeu |
| 2. Descarte | Na entrada apenas pelo header dedicado, o valor extraído no baggage foi nulo. O destinatário recebeu o UUID dos logs dentro do escopo e nenhum header dedicado fora dele. Na variante W3C, o valor extraído antes da resolução foi `forjado`. O header dedicado seguiu correto nas duas chamadas, mas o destinatário recebeu `X-Correlation-Id=forjado` no baggage em **ambas**. Em cada variante, o span de entrada foi o mesmo antes e após o fechamento. | Divergiu na variante W3C |
| 3. Aninhamento | No retorno normal e após capturar a exceção, os eventos e o header dedicado apresentaram `A → B → A`. | Atendeu |
| 4. F2.7 | A chamada explícita entregou somente B. A seguinte entregou somente A. Contexto e MDC ficaram com A nas duas chamadas. No ticket 01 o destinatário havia recebido A nas duas. | Atendeu |
| 5. Job | Com tracing ativo e sem span prévio, a primeira chamada chegou sem header dedicado e a segunda com `job-1`. Com tracing efetivamente desligado, a mesma sequência foi observada sem `traceparent`. | Atendeu |

Nos fluxos HTTP instrumentados, o `traceparent` de saída preservou o trace de entrada `11111111111111111111111111111111`. O campo independente `X-Other=other-1` chegou intacto. A variante W3C preservou também `independent=control`. O problema observado se restringe ao reenvio da chave de correlação recebida no baggage; o interceptor não escreveu essa chave.

### Reprodução e limites

Windows, JDK 25.0.2, Gradle 9.9.2 e o mesmo classpath do primeiro spike (Boot 4.1.3, bridge OTel 1.7.3, SDK OTel 1.62.0). O [experimento](../spike/src/main/java/interceptorspike/InterceptorSpike.java) usa o builder auto-configurado, um interceptor registrado por customizer, a instrumentação HTTP real e um destinatário em porta efêmera no loopback. O contexto do core, o UUID de borda sob confiança desligada, a projeção no MDC e a validação de colisão são implementações da fixture. A coleta avalia o mecanismo proposto, antes da integração no starter.

Propriedades comuns: `context-aware.correlation.trust-inbound=false` e `management.tracing.sampling.probability=1`. As linhas CONFIG mostram o header efetivo, os campos remotos e as variantes de ativação. Nenhum campo remoto de correlação foi registrado automaticamente. O primeiro ensaio com `management.tracing.enabled=false` ainda produziu `traceparent`. Para a variante `job-off` desta coleta final, foi excluída a autoconfiguração `OpenTelemetryTracingAutoConfiguration` e confirmada no destinatário a ausência de `traceparent`. O bridge permaneceu no classpath.

Comando executado a partir da raiz, usando as dependências em cache:

```powershell
$env:JAVA_HOME = Join-Path $env:USERPROFILE '.jdks/openjdk-25.0.2'
$spikeGradle = Get-Item "$env:USERPROFILE/.gradle/wrapper/dists/gradle-9.9.2-bin/*/*/bin/gradle.bat"
& $spikeGradle.FullName -p .scratch/feature-2-propagacao-http/spike interceptorSpike --offline --console=plain
```

Resultado: `BUILD SUCCESSFUL in 4s`, código 0, 18 chamadas. O código de saída indica que a coleta terminou; a divergência W3C está registrada na tabela.

<details>
<summary>Configurações, diagnósticos e observações por chamada da execução final</summary>

```text
CONFIG header=X-Fluxo remote=[X-Other] enabled=true tracing=true
INSTALL instances=1
STARTUP ok correlationCustomizer=true
STATE custom-send trace=11111111111111111111111111111111 span=c58cdf2e71060944 baggage=null tracer=OtelTracer
EVENT custom context=custom-1 corr=custom-1
WIRE /custom X-Fluxo=[custom-1] X-Correlation-Id=null baggage=[X-Other=other-1;propagation%3Dunlimited] X-Other=[other-1] traceparent=[00-11111111111111111111111111111111-e6bfe17cfca1b379-01]
CONFIG header=X-Fluxo remote=[X-Other, X-Fluxo] enabled=true tracing=true
STARTUP rejected context-aware.correlation.header conflicts with management.tracing.baggage.remote-fields for X-Fluxo
CONFIG header=X-Fluxo remote=[X-Other, x-fluxo] enabled=true tracing=true
STARTUP rejected context-aware.correlation.header conflicts with management.tracing.baggage.remote-fields for X-Fluxo
CONFIG header=X-Correlation-Id remote=[X-Other, x-correlation-id] enabled=true tracing=true
STARTUP rejected context-aware.correlation.header conflicts with management.tracing.baggage.remote-fields for X-Correlation-Id
CONFIG header=X-Correlation-Id remote=[X-Other, x-correlation-id] enabled=false tracing=true
STARTUP ok correlationCustomizer=false
STATE disabled-send trace=11111111111111111111111111111111 span=1d870173e88745bd baggage=null tracer=OtelTracer
EVENT disabled context=custom-1 corr=custom-1
WIRE /disabled X-Fluxo=null X-Correlation-Id=null baggage=[X-Other=other-1;propagation%3Dunlimited] X-Other=[other-1] traceparent=[00-11111111111111111111111111111111-40d0325ddb51a58a-01]
CONFIG header=X-Correlation-Id remote=[X-Other] enabled=true tracing=true
INSTALL instances=1
STARTUP ok correlationCustomizer=true
STATE restore-before trace=11111111111111111111111111111111 span=35fc8b1b8ff5d1de baggage=null tracer=OtelTracer
STATE restore-inside-send trace=11111111111111111111111111111111 span=35fc8b1b8ff5d1de baggage=null tracer=OtelTracer
EVENT restore-inside context=f90b68c0-17f2-435c-b4c0-ef76cbec500c corr=f90b68c0-17f2-435c-b4c0-ef76cbec500c
WIRE /restore-inside X-Fluxo=null X-Correlation-Id=[f90b68c0-17f2-435c-b4c0-ef76cbec500c] baggage=[X-Other=other-1;propagation%3Dunlimited] X-Other=[other-1] traceparent=[00-11111111111111111111111111111111-ab8f1938520bbb66-01]
STATE restore-before-second trace=11111111111111111111111111111111 span=35fc8b1b8ff5d1de baggage=null tracer=OtelTracer
STATE restore-after-send trace=11111111111111111111111111111111 span=35fc8b1b8ff5d1de baggage=null tracer=OtelTracer
EVENT restore-after context=null corr=
WIRE /restore-after X-Fluxo=null X-Correlation-Id=null baggage=[X-Other=other-1;propagation%3Dunlimited] X-Other=[other-1] traceparent=[00-11111111111111111111111111111111-9333ec850a2bc89d-01]
STATE w3c-before trace=11111111111111111111111111111111 span=5385b3d11ed3c8ac baggage=forjado tracer=OtelTracer
OTEL w3c-before baggage=ReadOnlyArrayMap{X-Correlation-Id=ImmutableEntry{value=forjado, metadata=ImmutableEntryMetadata{value=}},X-Other=ImmutableEntry{value=other-1, metadata=ImmutableEntryMetadata{value=propagation=unlimited}},independent=ImmutableEntry{value=control, metadata=ImmutableEntryMetadata{value=}}}
STATE w3c-inside-send trace=11111111111111111111111111111111 span=5385b3d11ed3c8ac baggage=forjado tracer=OtelTracer
EVENT w3c-inside context=e0f277bc-f497-4740-b257-ac0272a7c1bb corr=e0f277bc-f497-4740-b257-ac0272a7c1bb
WIRE /w3c-inside X-Fluxo=null X-Correlation-Id=[e0f277bc-f497-4740-b257-ac0272a7c1bb] baggage=[X-Correlation-Id=forjado,X-Other=other-1;propagation%3Dunlimited,independent=control] X-Other=[other-1] traceparent=[00-11111111111111111111111111111111-1903a03a21fb6b59-01]
STATE w3c-before-second trace=11111111111111111111111111111111 span=5385b3d11ed3c8ac baggage=forjado tracer=OtelTracer
STATE w3c-after-send trace=11111111111111111111111111111111 span=5385b3d11ed3c8ac baggage=forjado tracer=OtelTracer
EVENT w3c-after context=null corr=
WIRE /w3c-after X-Fluxo=null X-Correlation-Id=null baggage=[X-Correlation-Id=forjado,X-Other=other-1;propagation%3Dunlimited,independent=control] X-Other=[other-1] traceparent=[00-11111111111111111111111111111111-139376d413343162-01]
STATE nested-1-send trace=11111111111111111111111111111111 span=80623bb0eee776d7 baggage=null tracer=OtelTracer
EVENT nested-1 context=A corr=A
WIRE /nested-1 X-Fluxo=null X-Correlation-Id=[A] baggage=[X-Other=other-1;propagation%3Dunlimited] X-Other=[other-1] traceparent=[00-11111111111111111111111111111111-43ff7f5cea163d02-01]
STATE nested-2-send trace=11111111111111111111111111111111 span=80623bb0eee776d7 baggage=null tracer=OtelTracer
EVENT nested-2 context=B corr=B
WIRE /nested-2 X-Fluxo=null X-Correlation-Id=[B] baggage=[X-Other=other-1;propagation%3Dunlimited] X-Other=[other-1] traceparent=[00-11111111111111111111111111111111-b20827eb34f498f9-01]
STATE nested-3-send trace=11111111111111111111111111111111 span=80623bb0eee776d7 baggage=null tracer=OtelTracer
EVENT nested-3 context=A corr=A
WIRE /nested-3 X-Fluxo=null X-Correlation-Id=[A] baggage=[X-Other=other-1;propagation%3Dunlimited] X-Other=[other-1] traceparent=[00-11111111111111111111111111111111-b1818d504b49491b-01]
STATE exception-1-send trace=11111111111111111111111111111111 span=ad7e6a384ce71c2e baggage=null tracer=OtelTracer
EVENT exception-1 context=A corr=A
WIRE /exception-1 X-Fluxo=null X-Correlation-Id=[A] baggage=[X-Other=other-1;propagation%3Dunlimited] X-Other=[other-1] traceparent=[00-11111111111111111111111111111111-b3f20dd22d3a3d4b-01]
STATE exception-2-send trace=11111111111111111111111111111111 span=ad7e6a384ce71c2e baggage=null tracer=OtelTracer
EVENT exception-2 context=B corr=B
WIRE /exception-2 X-Fluxo=null X-Correlation-Id=[B] baggage=[X-Other=other-1;propagation%3Dunlimited] X-Other=[other-1] traceparent=[00-11111111111111111111111111111111-f8d33615d8c4674e-01]
CAUGHT planned exception from B
STATE exception-3-send trace=11111111111111111111111111111111 span=ad7e6a384ce71c2e baggage=null tracer=OtelTracer
EVENT exception-3 context=A corr=A
WIRE /exception-3 X-Fluxo=null X-Correlation-Id=[A] baggage=[X-Other=other-1;propagation%3Dunlimited] X-Other=[other-1] traceparent=[00-11111111111111111111111111111111-24a60eaaf89582e7-01]
STATE explicit-1-send trace=11111111111111111111111111111111 span=ee374fd758ec792b baggage=null tracer=OtelTracer
EVENT explicit-1 context=A corr=A
WIRE /explicit-1 X-Fluxo=null X-Correlation-Id=[B] baggage=[X-Other=other-1;propagation%3Dunlimited] X-Other=[other-1] traceparent=[00-11111111111111111111111111111111-307c902c61bbada4-01]
STATE explicit-2-send trace=11111111111111111111111111111111 span=ee374fd758ec792b baggage=null tracer=OtelTracer
EVENT explicit-2 context=A corr=A
WIRE /explicit-2 X-Fluxo=null X-Correlation-Id=[A] baggage=[X-Other=other-1;propagation%3Dunlimited] X-Other=[other-1] traceparent=[00-11111111111111111111111111111111-bc829f9529e67e0d-01]
STATE job-before trace=null span=null baggage=null tracer=OtelTracer
STATE job-empty-send trace=null span=null baggage=null tracer=OtelTracer
EVENT job-empty context=null corr=
WIRE /job-empty X-Fluxo=null X-Correlation-Id=null baggage=null X-Other=null traceparent=[00-17f361f9e397e0b39f3e8e1caca2ffbb-bb18bf24aadc429b-03]
STATE job-before-scope trace=null span=null baggage=null tracer=OtelTracer
STATE job-manual-send trace=null span=null baggage=null tracer=OtelTracer
EVENT job-manual context=job-1 corr=job-1
WIRE /job-manual X-Fluxo=null X-Correlation-Id=[job-1] baggage=null X-Other=null traceparent=[00-63b4df60c65f5301fcbb375a259b6ec6-99606881e85b7c22-03]
CONFIG header=X-Correlation-Id remote=[X-Other] enabled=true tracing=false
INSTALL instances=1
STARTUP ok correlationCustomizer=true
STATE job-off-before trace= span= baggage=null tracer=
STATE job-off-empty-send trace= span= baggage=null tracer=
EVENT job-off-empty context=null corr=
WIRE /job-off-empty X-Fluxo=null X-Correlation-Id=null baggage=null X-Other=null traceparent=null
STATE job-off-before-scope trace= span= baggage=null tracer=
STATE job-off-manual-send trace= span= baggage=null tracer=
EVENT job-off-manual context=job-1 corr=job-1
WIRE /job-off-manual X-Fluxo=null X-Correlation-Id=[job-1] baggage=null X-Other=null traceparent=null
BUILD SUCCESSFUL in 4s
```

</details>

## Comments

- **2026-12-03 (mantenedor):** resultado aceito. O reenvio da chave homônima no baggage W3C recebido fica como limitação documentada, e a verificação de colisão passa a cobrir também `correlation.fields` (ADR-0009, F2.14). Spike resolvido.
