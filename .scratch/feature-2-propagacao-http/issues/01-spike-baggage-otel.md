# 01 — Verificar a propagação do Correlation ID com o bridge OpenTelemetry

Status: resolved

**Execução concluída. Resultados aguardam revisão do mantenedor.** O spike investiga se o caminho de baggage do ADR-0002 atende ao contrato do ADR-0009. A política de envio a terceiros já foi aceita no ADR-0008. [Decisões da feature 2](../grilling.md#cenários-do-spike)

## Como observar

Usar Spring Boot 4.1.x, o bridge OpenTelemetry ativo e um `RestClient` criado pelo `RestClient.Builder` auto-configurado. Enviar as chamadas para um servidor HTTP de teste local. Em cada chamada, coletar no destinatário todos os valores do header de correlação configurado e o conteúdo de eventual header W3C `baggage`. Usar apenas valores de teste. O caminho em avaliação usa a instrumentação do Micrometer, sem o interceptor alternativo.

## Cenários e resultados esperados

1. **Registro do campo (F2.3–F2.5).** Configurar `context-aware.correlation.header=X-Fluxo`. Verificar que o registro automático produz um header HTTP separado `X-Fluxo` com o ID do contexto. Repetir com `X-Fluxo` e outro campo de teste já listados em `remote-fields`. O outro campo mantém seu valor na rede e o destinatário recebe uma única ocorrência de `X-Fluxo`.
2. **Entrada descartada e restauração (F2.6, F2.11).** Com `trust-inbound=false`, receber `X-Correlation-Id: forjado`. Após a extração pelo bridge e antes da reescrita pelo starter, ler o campo de correlação no baggage, confirmar que contém `forjado` e registrar o `traceId` e o `spanId` do span de entrada. Dentro do escopo de correlação, fazer a primeira chamada e comparar o header recebido com o UUID gerado e registrado nos logs. Após fechar esse escopo, imediatamente antes de iniciar a segunda chamada, confirmar que o span ativo tem os mesmos `traceId` e `spanId`. Fazer a segunda chamada sem header explícito. O header deve estar ausente nessa chamada e `forjado` deve estar ausente do header de correlação e do baggage W3C nas duas. Registrar as duas verificações de contexto junto aos headers observados.
3. **Escopos aninhados (F2.11).** Fazer uma chamada no escopo `A`, outra dentro do escopo aninhado `B` e uma terceira após fechar `B`. Repetir a sequência lançando uma exceção em `B` após a segunda chamada. Capturar a exceção em `A`, depois do fechamento de `B`, e fazer a terceira chamada ainda em `A`. Nas duas variantes, verificar a sequência `A → B → A` tanto no header recebido pelo destinatário quanto no evento de log de cada etapa.
4. **Precedência do header explícito (F2.7).** No escopo `A`, definir o header da primeira chamada como `B`. O destinatário deve receber um único valor `B` nesse header. Ao repetir a chamada sem o header explícito, ainda no mesmo escopo, o destinatário deve receber `A`.
5. **Escopo manual sem span prévio (F2.6).** Em um job com tracing habilitado, fazer a primeira chamada sem contexto de execução e sem span prévio. Para a segunda, abrir um escopo pela API pública do core com ID `job-1`, sem criar um span manualmente. O header deve estar ausente na primeira e conter `job-1` na segunda.

## Evidências e decisão

Registrar aqui as versões efetivas do Boot e do bridge, as propriedades usadas e o comando de reprodução. Para cada cenário, registrar os valores observados por chamada, indicar se atenderam à expectativa e descrever qualquer divergência. Uma limitação reproduzida também é resultado do spike. Encaminhar as evidências ao mantenedor para decidir sobre o ADR-0009 e, se necessário, rever o mecanismo do ADR-0002. A precedência da F2.7 continua valendo.

### Execução aprovada e concluída em 2026-12-03

**Decisão recomendada: manter o ADR-0009 como `proposed`.** A configuração ensaiada atendeu aos cenários 1, 3 e 5. Nos cenários 2 e 4, o destinatário observou valores contrários a F2.6/F2.11 e F2.7, respectivamente.

**Ambiente.** Windows, OpenJDK 25.0.2, Gradle 9.9.2, Spring Boot 4.1.3, Micrometer Tracing com `micrometer-tracing-bridge-otel:1.7.3` e OpenTelemetry SDK 1.62.0. O emissor usou o `RestClient.Builder` auto-configurado e `OtelTracer` real. Emissor e destinatário escutaram em portas efêmeras no loopback. Amostragem `management.tracing.sampling.probability=1`, propagadores padrão do Boot, sem interceptor de correlação alternativo. O initializer combinou o nome do header com os campos de `management.tracing.baggage.remote-fields` antes do binding do Boot. Os três contextos de aplicação produziram, respectivamente, `[X-Fluxo]`, `[X-Other, X-Fluxo]` e `[X-Correlation-Id]`.

**Alcance.** Como o core e o starter da POC ainda não estão implementados, a [fixture do spike](../spike/src/main/java/spike/BaggageSpike.java) representa a API de escopo com armazenamento por thread, projeta o ID no MDC e abre/fecha o baggage pela API real do tracer. No cenário 2 ela reproduz a decisão de gerar UUID sob `trust-inbound=false`. No cenário 5 o resultado demonstra a viabilidade com essa fixture. O binding e o ciclo de vida do futuro starter ainda precisarão de seus testes de componente.

| Cenário | Evidência no destinatário e comparação | Resultado |
|---|---|---|
| 1. Registro | Com registro automático, um único `X-Fluxo: auto-1`. Com configuração preexistente, um único `X-Fluxo: existing-1` e `X-Other: other-1`. O baggage W3C também transportou os respectivos campos. | Atendeu |
| 2. Descarte e restauração | Antes da reescrita o baggage era `forjado`. Dentro do escopo, header, baggage e log usaram o UUID `e0953d72-bd16-46f8-ad59-270cdda1b5eb`. Após o fechamento, o contexto da fixture ficou vazio. Antes da segunda chamada, o mesmo span de entrada `be4655863de11297` estava ativo e o baggage voltou a `forjado`. **A segunda chamada transmitiu `forjado` no header e no baggage W3C.** | Divergiu após o fechamento |
| 3. Aninhamento | No fechamento normal e após a exceção em B, as três chamadas entregaram `A → B → A`, na mesma ordem dos eventos de log. | Atendeu nas duas variantes |
| 4. Header explícito | Sob o escopo A, o cliente definiu B na primeira chamada. **Chegou um único A** no header. A segunda chamada, sem valor explícito, também entregou A. | Divergiu na precedência da primeira chamada |
| 5. Escopo manual | Antes de ambas as chamadas, a thread do job estava sem span prévio. A primeira chegou sem header de correlação e sem baggage. Com o escopo manual `job-1`, a segunda entregou `job-1` no header e no baggage. | Atendeu na fixture |

### Reprodução

Na raiz do repositório, com JDK 25 e Gradle 9.9.2, executar `gradle -p .scratch/feature-2-propagacao-http/spike run --console=plain`. Nesta máquina, a distribuição já instalada foi invocada pelo caminho abaixo. Para consultar as versões resolvidas, foi executada também a task `dependencies --configuration runtimeClasspath --console=plain`.

```powershell
$env:JAVA_HOME = Join-Path $env:USERPROFILE '.jdks/openjdk-25.0.2'
$spikeGradle = Get-Item "$env:USERPROFILE/.gradle/wrapper/dists/gradle-9.9.2-bin/*/*/bin/gradle.bat"
& $spikeGradle.FullName -p .scratch/feature-2-propagacao-http/spike run --console=plain
```

Resultado: `BUILD SUCCESSFUL in 10s`, código 0 e 14 chamadas observadas. A task coleta evidências e termina normalmente quando a coleta conclui, inclusive se houver divergências de contrato. UUID e IDs de spans gerados variam por execução.

<details>
<summary>Eventos, verificações de contexto e headers capturados na execução</summary>

```text
EVENT auto context=auto-1 corr=auto-1
WIRE /auto X-Fluxo=[auto-1] X-Correlation-Id=null baggage=[X-Fluxo=auto-1;propagation%3Dunlimited] X-Other=null traceparent=[00-11111111111111111111111111111111-e437cc478a1b21f1-01]
EVENT existing context=existing-1 corr=existing-1
WIRE /existing X-Fluxo=[existing-1] X-Correlation-Id=null baggage=[X-Fluxo=existing-1;propagation%3Dunlimited,X-Other=other-1;propagation%3Dunlimited] X-Other=[other-1] traceparent=[00-11111111111111111111111111111111-115a06032f9c1ced-01]
STATE before-rewrite trace=11111111111111111111111111111111 span=be4655863de11297 baggage=forjado tracer=OtelTracer
EVENT restore-inside context=e0953d72-bd16-46f8-ad59-270cdda1b5eb corr=e0953d72-bd16-46f8-ad59-270cdda1b5eb
WIRE /restore-inside X-Fluxo=null X-Correlation-Id=[e0953d72-bd16-46f8-ad59-270cdda1b5eb] baggage=[X-Correlation-Id=e0953d72-bd16-46f8-ad59-270cdda1b5eb;propagation%3Dunlimited] X-Other=null traceparent=[00-11111111111111111111111111111111-b83f591f33c57de6-01]
STATE before-second trace=11111111111111111111111111111111 span=be4655863de11297 baggage=forjado tracer=OtelTracer
EVENT restore-after context=null corr=
WIRE /restore-after X-Fluxo=null X-Correlation-Id=[forjado] baggage=[X-Correlation-Id=forjado;propagation%3Dunlimited] X-Other=null traceparent=[00-11111111111111111111111111111111-61cd4af57b2f7874-01]
EVENT nested-1 context=A corr=A
WIRE /nested-1 X-Fluxo=null X-Correlation-Id=[A] baggage=[X-Correlation-Id=A;propagation%3Dunlimited] X-Other=null traceparent=[00-11111111111111111111111111111111-b94c1f8f0ef297d5-01]
EVENT nested-2 context=B corr=B
WIRE /nested-2 X-Fluxo=null X-Correlation-Id=[B] baggage=[X-Correlation-Id=B;propagation%3Dunlimited] X-Other=null traceparent=[00-11111111111111111111111111111111-15b3391fefbcdea8-01]
EVENT nested-3 context=A corr=A
WIRE /nested-3 X-Fluxo=null X-Correlation-Id=[A] baggage=[X-Correlation-Id=A;propagation%3Dunlimited] X-Other=null traceparent=[00-11111111111111111111111111111111-70a239287543f294-01]
EVENT exception-1 context=A corr=A
WIRE /exception-1 X-Fluxo=null X-Correlation-Id=[A] baggage=[X-Correlation-Id=A;propagation%3Dunlimited] X-Other=null traceparent=[00-11111111111111111111111111111111-7c50740e3e942f91-01]
EVENT exception-2 context=B corr=B
WIRE /exception-2 X-Fluxo=null X-Correlation-Id=[B] baggage=[X-Correlation-Id=B;propagation%3Dunlimited] X-Other=null traceparent=[00-11111111111111111111111111111111-7e33cbb796031ad0-01]
CAUGHT planned exception from B
EVENT exception-3 context=A corr=A
WIRE /exception-3 X-Fluxo=null X-Correlation-Id=[A] baggage=[X-Correlation-Id=A;propagation%3Dunlimited] X-Other=null traceparent=[00-11111111111111111111111111111111-4d7b24f32173112b-01]
EVENT explicit-1 context=A corr=A
WIRE /explicit-1 X-Fluxo=null X-Correlation-Id=[A] baggage=[X-Correlation-Id=A;propagation%3Dunlimited] X-Other=null traceparent=[00-11111111111111111111111111111111-fca88585ef58034a-01]
EVENT explicit-2 context=A corr=A
WIRE /explicit-2 X-Fluxo=null X-Correlation-Id=[A] baggage=[X-Correlation-Id=A;propagation%3Dunlimited] X-Other=null traceparent=[00-11111111111111111111111111111111-2d044df8df617c22-01]
STATE job-before trace=null span=null baggage=null tracer=OtelTracer
EVENT job-1 context=null corr=
WIRE /job-1 X-Fluxo=null X-Correlation-Id=null baggage=null X-Other=null traceparent=[00-7f69afa33994cea4c9841e60b3e033d6-e27b3674caa5afa8-03]
STATE job-before-scope trace=null span=null baggage=null tracer=OtelTracer
EVENT job-2 context=job-1 corr=job-1
WIRE /job-2 X-Fluxo=null X-Correlation-Id=[job-1] baggage=[X-Correlation-Id=job-1;propagation%3Dunlimited] X-Other=null traceparent=[00-855b833ed971242e24e4a7c6eac90315-2eda16d0be7d0ef3-03]
```

</details>

## Comments

- **2026-12-03 (mantenedor):** resultado aceito. O caminho do baggage foi abandonado; o ADR-0002 adota o interceptor único do `RestClient`. Spike resolvido.
