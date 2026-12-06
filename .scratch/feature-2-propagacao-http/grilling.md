# Feature 2: propagação HTTP de saída: decisões do grilling

> Registro das decisões tomadas no `/grill-with-docs` da feature 2. Serve de base para o `/to-spec`. Não é a spec.

## Revisão após o primeiro spike

O mantenedor escolheu o interceptor único no `RestClient.Builder` auto-configurado, com ou sem tracing, e a falha de inicialização por colisão do header com `remote-fields` (comparação sem distinguir caixa). Esta revisão substitui a seleção entre baggage e interceptor, o registro e a reescrita do campo de correlação nas decisões iniciais abaixo. Continuam válidas a política de destino da F2.2 e a precedência da aplicação na F2.7. O ADR-0002 registra a escolha. O ADR-0009 incorpora o resultado do [ticket 02](issues/02-spike-interceptor-restclient.md) (F2.14) e foi aceito pelo mantenedor em 2026-12-04. F2.8, F2.9 e F2.12 têm trechos substituídos, marcados na tabela.

## Decisões iniciais que orientaram o ticket 01

| # | Decisão | Data |
|---|---|---|
| F2.1 | A feature 2 propaga **só o Correlation ID**. Identificadores de negócio são propagados na feature 3, junto com a `FieldPolicy`, que decide o que pode sair. A extensão do componente `propagation` na feature 3 é aditiva. | 2026-12-03 |
| F2.2 | O mantenedor aceita propagar o Correlation ID a qualquer destino, inclusive terceiros, pelo `RestClient` instrumentado da F2.8. Isso inclui valores recebidos de origens confiáveis cujo texto pode ter significado para o chamador. O §6 de `CODING_STANDARDS.md` registra a exceção para esse identificador. | 2026-12-03 |
| F2.3 | Segue o ADR-0002. Com Micrometer Tracing presente, o Correlation ID vai como campo de baggage com o mesmo nome do header configurado. Sem Micrometer, vai por um interceptor do `RestClient`. Nunca os dois ao mesmo tempo. **Primeiro ticket: spike** que verifica, com o bridge OTel, que sai na rede um header separado com o nome configurado. Se não sair, parar e reabrir o ADR-0002 com o mantenedor. | 2026-12-03 |
| F2.4 | Com Micrometer Tracing presente, o starter **registra automaticamente** o campo remoto de baggage com o nome do header configurado, sem duplicar se o usuário já o listou em `remote-fields`. O campo **não** entra em `correlation.fields`: o MDC continua com o adaptador `mdc` (chave `correlationId`). O spike da F2.3 confirma também que o registro programático é viável no Boot 4.1. | 2026-12-03 |
| F2.5 | O header de saída é o **mesmo** da entrada (`context-aware.correlation.header`, padrão `X-Correlation-Id`), e é também o nome do campo de baggage. Uma propriedade separada para a saída fica para quando houver caso real; pode ser acrescentada depois sem quebrar compatibilidade. | 2026-12-03 |
| F2.6 | Sem contexto de execução ativo (job, inicialização, thread própria), o starter não acrescenta o header nem emite diagnóstico. A aplicação pode abrir um escopo pela API do core para propagar seu ID. O spike verifica esse fluxo sem span prévio. | 2026-12-03 |
| F2.7 | Se a aplicação já define o header na chamada de saída, **vale o valor dela**, com um único header na rede (mesma regra do CA-11 da feature 1). O spike da F2.3 verifica esse comportamento no caminho do baggage. Se o propagador sobrescrever ou duplicar, parar e levar ao mantenedor. | 2026-12-03 |
| F2.8 | Contrato e testes cobrem **só o `RestClient` criado a partir do `RestClient.Builder` auto-configurado**. Limitações declaradas: `RestClient.create()` ou builder montado à mão, `RestTemplate`, `WebClient`, OpenFeign e `HttpClient` do JDK. ~~Com baggage, outros clientes instrumentados pelo Micrometer podem propagar como efeito colateral~~ (substituído: com o interceptor único, só o `RestClient` do builder auto-configurado recebe o header de correlação). | 2026-12-03 |
| F2.9 | Exemplos: `payment-service` (borda, padrão `trust-inbound=false`) chama `account-service` (interno, `trust-inbound=true`) pelo `RestClient`. Os dois com Micrometer Tracing (bridge OTel, sem exporter). O README mostra o mesmo `correlationId` e o mesmo `traceId` nos logs dos dois serviços. ~~O caminho do interceptor (sem Micrometer) é coberto pelos testes.~~ (substituído: o interceptor é o único caminho; os testes cobrem com e sem tracing). | 2026-12-03 |
| F2.10 | O caminho do baggage é escolhido quando há um **bean de baggage do Micrometer ativo** no contexto Spring. Senão, inclusive com o Micrometer no classpath e o tracing desligado ou sem bridge, usa o interceptor. Nunca os dois. Testes: tracing ativo, sem Micrometer, e Micrometer com tracing desligado. | 2026-12-03 |
| F2.11 | No caminho do baggage, o starter grava o ID do contexto de execução a cada abertura de escopo e restaura o baggage anterior ao fechar. Na ausência de header explícito, a chamada propaga o ID do escopo ativo. A F2.7 rege chamadas com header explícito. O spike verifica a precedência e a ausência do valor descartado na rede, inclusive após a restauração. | 2026-12-03 |
| F2.12 | Propriedade `context-aware.propagation.enabled`, padrão `true`. Com `false`: nenhum interceptor e nenhuma verificação de colisão (ADR-0009); o resto da feature 1 continua igual. O README alerta que listar o campo manualmente em `remote-fields` com a propagação desligada volta a propagar o valor recebido sem validação. | 2026-12-03 |
| F2.13 | O mantenedor aprovou o ADR-0008 (`accepted`). O ADR-0009 segue `proposed` e será reavaliado com as evidências do [ticket 01 do spike](issues/01-spike-baggage-otel.md). | 2026-12-03 |
| F2.14 | Depois do [ticket 02](issues/02-spike-interceptor-restclient.md): o reenvio de uma chave `X-Correlation-Id` recebida dentro do header W3C `baggage` é **limitação aceita e documentada**. O starter não manipula baggage. A verificação de colisão na inicialização passa a cobrir também `management.tracing.baggage.correlation.fields`. Registrado no ADR-0009. | 2026-12-03 |

## Cenários do spike

Usar Spring Boot 4.1, bridge OpenTelemetry e o `RestClient.Builder` auto-configurado. Inspecionar no servidor destinatário todos os valores do header de correlação configurado e o conteúdo de eventual header W3C `baggage`. São resultados esperados, ainda por verificar.

| Cenário | Resultado esperado no destinatário |
|---|---|
| Registro do campo (F2.3–F2.5) | Com nome de header personalizado, o ID chega em header HTTP separado com esse nome. Repetir com o campo já listado pela aplicação em `remote-fields` e verificar que o registro preserva os outros campos e não duplica o header. |
| Entrada descartada e restauração (F2.6, F2.11) | Com `trust-inbound=false` e entrada `forjado`, a chamada dentro do escopo envia o UUID presente nos logs. Fazer outra chamada após fechar o escopo de correlação, com o tracing ainda ativo e sem header explícito. Nessa chamada o header de correlação deve estar ausente. Em ambas, procurar também no baggage W3C e confirmar a ausência de `forjado`. |
| Escopos aninhados (F2.11) | Abrir um escopo com ID `A`, abrir outro com `B` e fechar o interno. Fazer uma chamada em cada etapa. O destinatário recebe `A → B → A`, na mesma sequência dos eventos de log. |
| Header explícito (F2.7) | No escopo `A`, definir o header da primeira chamada como `B`. O destinatário recebe um único valor `B` nesse header. Uma segunda chamada, no mesmo escopo e sem header explícito, envia `A`. |
| Escopo manual sem span prévio (F2.6) | Em um job com tracing habilitado, fazer uma chamada sem contexto, abrir um escopo pela API do core com ID `job-1` e repetir a chamada. O header de correlação deve estar ausente na primeira e conter `job-1` na segunda. |

Registrar a versão do Boot e do bridge, as propriedades usadas e os headers observados por cenário. Se a integração com baggage não cumprir o contrato, levar o resultado ao mantenedor antes de rever o ADR-0002 ou a precedência da F2.7.

## Fatos verificados

- Spring Boot 4.1.3, seção Baggage (https://docs.spring.io/spring-boot/4.1/reference/actuator/tracing.html):
  - com propagação W3C, o baggage é propagado automaticamente; com B3, não;
  - `management.tracing.baggage.remote-fields` propaga o campo como header HTTP com o nome do campo (`baggage1: value1`), em W3C e B3;
  - `management.tracing.baggage.correlation.fields` copia o baggage para o MDC com o nome do campo;
  - a propagação automática só vale para o `RestClient` criado a partir do `RestClient.Builder` auto-configurado. Um `RestClient` criado sem ele não propaga.
- **Não confirmado pela documentação** (verificar em teste ou spike): o formato exato na rede com o bridge OTel (header separado ou dentro do header W3C `baggage`), os padrões de `management.tracing.propagation.*` e se o valor recebido como baggage vai automaticamente para o MDC.
