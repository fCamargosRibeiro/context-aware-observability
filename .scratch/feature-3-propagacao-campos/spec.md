Approved: 2026-12-12
Status: ready-for-agent

# SPEC-004: Propagação de saída dos campos de contexto

- **ID:** SPEC-004
- **Feature:** 3, segunda parte (`docs/architecture.md` §8). A primeira parte é a SPEC-003 (F3.1).
- **Status da spec:** aprovada pelo mantenedor em 2026-12-12. O mecanismo do RF-07 foi decidido no mesmo dia (R7); o primeiro ticket é o spike que confirma o ponto de extensão.
- **ADRs relacionados:** ADR-0001, ADR-0002 (nota de 2026-12-12, aceita em 2026-12-12), ADR-0004, ADR-0006, ADR-0008 (nota de 2026-12-12, aceita em 2026-12-12), ADR-0009, ADR-0010, ADR-0011 (nota de 2026-12-12, aceita em 2026-12-12), ADR-0012 (aceito em 2026-12-12)
- **Decisões de base:** `grilling.md` desta pasta (S4.1 a S4.14, as premissas confirmadas e os ajustes R1 a R9 da revisão)
- **Depende de:** SPEC-001, SPEC-002 e SPEC-003 (concluídas)

> `ready-for-agent` **não** autoriza implementação. É preciso a linha `Approved: <data>` escrita pelo mantenedor no topo deste arquivo (regra 1 do `AGENTS.md`), e o ADR-0012 e as notas nos ADRs 0002, 0008 e 0011 aceitos.

## Problem Statement

Com a SPEC-003, as linhas de log de um serviço trazem os identificadores de negócio da requisição: o identificador do pagamento em claro, o documento do pagador como código HMAC. Mas um fluxo raramente termina no primeiro serviço. Quando o `payment-service` chama o `account-service`, as linhas do serviço chamado têm o Correlation ID, e nenhum identificador de negócio. Quem investiga a partir de um documento acha as linhas do primeiro serviço e precisa descobrir o Correlation ID para chegar às demais.

As equipes resolvem isso copiando valores para headers à mão, em cada chamada. O resultado repete os problemas que a SPEC-003 resolveu na entrada:

- cada chamada repete o código, e uma chamada esquecida fica sem o identificador;
- o valor sai como chegou, inclusive um documento em claro, porque quem escreve a chamada não sabe qual política o campo tem;
- o valor sai para qualquer destino, inclusive terceiros, sem uma decisão explícita de compartilhamento.

O desenvolvedor quer declarar quais campos de contexto seguem nas chamadas de saída e para quais destinos, sem código nas chamadas, sem que um valor sair do serviço sem a política aplicada, e sem que um campo chegue a um destino não autorizado.

## Solution

O desenvolvedor marca no registro central os campos que seguem nas chamadas de saída, dando a cada um o nome do header de saída (`context-aware.fields.<nome>.outbound-header`). Ele lista, numa allowlist global (`context-aware.propagation.field-destinations`), as origens que podem receber esses campos.

Em cada chamada feita pelo `RestClient` do builder auto-configurado, o starter:

- consulta o contexto de execução ativo naquele momento;
- se a origem da chamada está na allowlist, grava em cada header de saída o valor protegido do campo correspondente: o valor em claro (`ALLOW`) ou o código HMAC (`HMAC`);
- preserva um header que a aplicação já tenha definido na chamada, e nunca remove nada.

Nada sai sem as duas decisões explícitas: o campo com header de saída e o destino na allowlist. O Correlation ID continua indo a todos os destinos, como hoje.

O serviço chamado recebe o valor com um campo de header da SPEC-003, declarado com `ALLOW`, porque o valor já chega protegido. Os mesmos identificadores, e o mesmo código HMAC, aparecem nas linhas dos dois serviços.

Uma configuração perigosa é recusada na inicialização: um campo `MASK` com header de saída, um header de saída proibido, repetido ou que colide com o baggage do tracing, e uma entrada da allowlist que não é uma origem válida. Um campo nunca chega a um destino fora da allowlist, nem por redirecionamento: com a propagação de campos ativa, o builder auto-configurado não segue redirecionamentos, e um 3xx volta para a aplicação.

O `payment-service` passa a chamar o `account-service` no `POST /pix/payments`, propagando o identificador do pagamento e o código do documento do pagador.

## User Stories

1. Como operador, quero ver nos logs do serviço chamado os identificadores de negócio da requisição original, para seguir um pagamento por todos os serviços sem descobrir o Correlation ID antes.
2. Como operador, quero que o código HMAC de um documento seja o mesmo nas linhas de todos os serviços do fluxo, para achar todas as linhas sobre ele com uma única busca.
3. Como desenvolvedor, quero declarar na configuração quais campos seguem nas chamadas de saída, sem código nas chamadas, para que nenhuma chamada fique sem o identificador.
4. Como desenvolvedor, quero escolher o nome do header de saída de cada campo, para seguir o contrato que o serviço chamado já espera.
5. Como desenvolvedor, quero que um campo sem header de saída continue só nos logs, como na SPEC-003, para que propagar seja uma decisão explícita por campo.
6. Como equipe de segurança, quero que a decisão de enviar um campo fique no mesmo registro central que a decisão de coletá-lo, para auditar as duas sem ler o código.
7. Como equipe de segurança, quero que os campos só saiam para destinos de uma allowlist, para que o compartilhamento com cada serviço ou parceiro seja uma decisão explícita.
8. Como equipe de segurança, quero que, sem destinos configurados, nenhum campo saia, para que o padrão seja seguro.
9. Como equipe de segurança, quero que a allowlist compare esquema, host e porta, para que um campo autorizado em `https` não saia em `http`.
10. Como equipe de segurança, quero que a allowlist não aceite curingas nem caminhos, para que um serviço novo no mesmo domínio não passe a receber campos sem uma decisão.
11. Como equipe de segurança, quero que uma entrada inválida da allowlist impeça a inicialização, para não descobrir em produção que um destino nunca casou.
12. Como equipe de LGPD, quero que só o valor protegido saia, nunca o original, para que a política de cada campo valha também fora do serviço.
13. Como equipe de LGPD, quero que a aplicação não suba se um campo mascarado tiver header de saída, porque a máscara não correlaciona e entregaria parte do dado a outro serviço.
14. Como operador de produção, quero desligar um campo por variável de ambiente com `DROP` mesmo que ele tenha header de saída, sem derrubar a aplicação.
15. Como operador de produção, quero esvaziar a allowlist num ambiente sem apagar os headers de saída do arquivo, e nada sai.
16. Como desenvolvedor, quero que um header definido pela minha aplicação na chamada prevaleça sobre o do starter, como já acontece com o Correlation ID.
17. Como desenvolvedor, quero que o starter nunca remova um header que eu defini, mesmo para um destino fora da allowlist, porque esse header é responsabilidade minha.
18. Como desenvolvedor, quero que um campo ausente no contexto não gere header nem log, para que a chamada siga normalmente.
19. Como desenvolvedor, quero que os campos do body só sigam em chamadas feitas depois da leitura do body, coerente com o que aparece nos logs.
20. Como desenvolvedor, quero que um escopo aninhado aberto pela API do core valha também para a saída, e que uma chamada depois do fechamento do escopo da requisição saia sem campos.
21. Como operador, quero que requisições concorrentes enviem cada uma os seus próprios campos.
22. Como mantenedor, quero que um header de saída não possa ser `Authorization`, `Proxy-Authorization`, `Cookie`, o header de correlação, um header de tracing ou um header de controle da conexão e do corpo (como `Host`, `Content-Length` e `Content-Type`), para que um campo não substitua uma credencial, não contorne o tracing nem quebre a chamada.
23. Como mantenedor, quero que dois campos não possam usar o mesmo header de saída, para que um valor não sobrescreva outro.
24. Como mantenedor, quero que a aplicação não suba se um header de saída constar no baggage do tracing, para que o valor não tenha um segundo caminho que não passou pela política.
25. Como desenvolvedor, quero que `context-aware.propagation.enabled=false` desligue toda a saída, Correlation ID e campos, com uma única chave.
26. Como equipe de segurança, quero que um campo nunca chegue a um destino fora da allowlist por um redirecionamento seguido pelo cliente HTTP.27. Como desenvolvedor do serviço chamado, quero receber o campo com a configuração de campos de header que já conheço, sem mecanismo novo.
28. Como desenvolvedor do serviço chamado, quero saber que devo declarar com `ALLOW` um valor que já chega protegido, para não recalcular o HMAC e quebrar a correlação, e que esse `ALLOW` aceita o valor de qualquer chamador, inclusive em claro, para restringir quem chega ao serviço.
29. Como responsável por um serviço de borda, quero saber que um campo de header recebido do cliente e propagado continua sendo um valor declarado pelo cliente, e não um dado autenticado.
30. Como desenvolvedor, quero que, sem nenhum header de saída declarado, a aplicação se comporte exatamente como na SPEC-003.
31. Como desenvolvedor, quero que, com o starter desligado, nada desta feature seja registrado ou validado.
32. Como desenvolvedor, quero autocomplete e documentação das novas propriedades na IDE.
33. Como mantenedor, quero que a decisão do que propagar fique num componente do core sem Spring, para que outros transportes, como Kafka, a reutilizem.
34. Como avaliador da POC, quero um exemplo em que o mesmo identificador e o mesmo código HMAC apareçam nos logs do `payment-service` e do `account-service`.
35. Como avaliador da POC, quero que o README explique os dois passos (header de saída e destino), o par de configurações de quem envia e de quem recebe e as limitações.
36. Como desenvolvedor, quero saber que, com a propagação de campos ativa, o `RestClient` do builder auto-configurado deixa de seguir redirecionamentos, e que, com uma fábrica própria, essa decisão é minha, para tratar um 3xx na minha aplicação.

## Requisitos funcionais

- **RF-01: Opt-in por campo.** Um campo declarado em `context-aware.fields.<nome>` é propagado quando tem `outbound-header`, com o nome do header de saída. Sem `outbound-header`, o campo fica só no contexto e no MDC, como na SPEC-003 (S4.2, S4.4).
- **RF-02: Valor propagado.** Sai o valor protegido que está no contexto de execução ativo no momento da chamada: o valor (`ALLOW`) ou o código HMAC (`HMAC`). A fonte do campo nunca é relida, e nenhuma política de saída diferente da de log existe (S4.1, ADR-0011).
- **RF-03: Políticas.** `ALLOW` e `HMAC` com `outbound-header` são aceitos. `MASK` com `outbound-header` impede a inicialização. `DROP` com `outbound-header` é aceito e não produz header, sem diagnóstico (S4.3).
- **RF-04: Allowlist de destinos.** `context-aware.propagation.field-destinations` é uma lista de origens, vazia por padrão. Um campo só sai numa chamada cuja origem está na lista; com a lista vazia, não sai para nenhum destino. A allowlist não se aplica ao Correlation ID, que continua indo a todos os destinos (S4.5, S4.14, ADR-0008).
- **RF-05: Formato e casamento das origens.** Cada entrada é uma origem: esquema `http` ou `https`, host e porta opcional, de 1 a 65535 (R8); uma porta vazia, negativa ou não numérica é inválida, e um IPv6 com zone ID não é aceito como host (R9). A comparação com a URI da chamada usa o esquema, o host sem distinguir caixa e a porta, com a porta padrão do esquema contando como explícita. O caminho, a query e o fragmento da chamada não contam. Não há curinga nem resolução de DNS: um IP e um nome de host são origens diferentes (S4.6). Um host que o `java.net.URI` não reconhece (ex.: com `_`) torna a entrada inválida, com o motivo na mensagem, e uma chamada para um host assim não leva campos. Um IPv6 literal é aceito entre colchetes e comparado sem distinguir caixa, sem normalizar a forma do endereço. O ponto final no host não é normalizado: `a.com.` e `a.com` são origens diferentes (R4).
- **RF-06: Headers da chamada.** Para cada campo com `outbound-header` presente no contexto, numa chamada a uma origem da allowlist:
  - se a chamada não tem o header de saída (comparando o nome sem distinguir caixa), o starter grava o valor protegido, uma vez;
  - se a aplicação já definiu o header, o valor dela prevalece e sai uma vez só.

  Um campo ausente não gera header. Numa origem fora da allowlist, o starter não grava nenhum campo e não remove um header definido pela aplicação. O starter não emite log nesse caminho (S4.7).
- **RF-07: Redirecionamento.** Um campo nunca chega a uma origem fora da allowlist, inclusive quando o cliente HTTP subjacente segue um redirecionamento (3xx). A garantia não admite exceção dentro do seu alcance (S4.13, R3). Mecanismo (R7): com a propagação de campos ativa, isto é, com `context-aware.propagation.enabled` ligada, pelo menos um campo com `outbound-header` e a allowlist com pelo menos uma origem, o starter configura o `RestClient.Builder` auto-configurado para não seguir redirecionamentos. Isso vale para todas as chamadas desse builder, para qualquer destino: um 3xx volta para a aplicação. Sem a propagação de campos ativa, o redirecionamento não muda. A garantia cobre as fábricas que o starter configura; se a aplicação define a própria fábrica de requisição no builder, o redirecionamento passa a ser responsabilidade dela. O spike do primeiro ticket confirma o ponto de extensão no Boot 4.1.3 antes dos tickets de implementação.
- **RF-08: Contexto ativo.** O valor é lido do escopo ativo no momento da chamada, como o Correlation ID (ADR-0009): um escopo aninhado aberto pela API do core vale para a saída; uma chamada depois do fechamento do escopo da requisição, ou fora de escopo, sai sem campos; os campos do body só existem no contexto depois da leitura do body.
- **RF-09: Validação na inicialização.** Com o starter habilitado numa aplicação web servlet, a inicialização falha, com a propriedade nomeada, quando:
  - `outbound-header` está em branco ou não é um token da RFC 9110;
  - `outbound-header` é, sem distinguir caixa, `Authorization`, `Proxy-Authorization`, `Cookie`, o header de correlação efetivo, `traceparent`, `tracestate` ou `baggage`;
  - `outbound-header` é, sem distinguir caixa, um header de controle da conexão ou do corpo: `Host`, `Connection`, `Content-Length`, `Content-Type`, `Transfer-Encoding`, `TE`, `Trailer`, `Upgrade`, `Expect`, `Keep-Alive` ou `Proxy-Connection` (R2);
  - dois campos têm o mesmo `outbound-header`, sem distinguir caixa;
  - um campo `MASK` tem `outbound-header`;
  - uma entrada de `field-destinations` não é uma origem válida: sem esquema `http`/`https`, sem host (inclusive um host que o `java.net.URI` não reconhece), com porta fora de 1 a 65535 ou malformada, com IPv6 com zone ID, ou com caminho (além de `/`), query, fragmento ou credenciais.

  Essas validações valem também com `context-aware.propagation.enabled=false` e com inicialização preguiçosa (S4.12).
- **RF-10: Colisão com o baggage.** Com o starter e a propagação habilitados, a inicialização falha, nomeando as duas propriedades, se um `outbound-header` constar, sem distinguir caixa, em `management.tracing.baggage.remote-fields` ou em `management.tracing.baggage.correlation.fields`, lidas pelo `Binder`, sem classes do Micrometer, como a verificação do header de correlação do ADR-0009 (S4.12).
- **RF-11: Desligamento.** Com `context-aware.propagation.enabled=false`, o interceptor não é instalado: nem o Correlation ID nem os campos saem, e a verificação do RF-10 não roda. A configuração sem efeito é aceita sem aviso: `outbound-header` com a allowlist vazia, e allowlist sem nenhum campo com `outbound-header` (S4.12).
- **RF-12: Starter desligado e ausência de opt-in.** Com `context-aware.enabled=false` ou fora de web servlet, nada desta spec é registrado ou validado. Sem nenhum `outbound-header`, o comportamento é o da SPEC-003, inclusive o CA-19 dela (os campos não saem em nenhuma chamada).
- **RF-13: Outras saídas.** Os campos não vão para headers de resposta, baggage, tags ou *key values* do tracing (F3.18). Só o `RestClient` criado a partir do `RestClient.Builder` auto-configurado leva os campos.
- **RF-14: Exemplo e README.** O `POST /pix/payments` do `payment-service` passa a chamar o `account-service` e propaga `end-to-end-id` e `payer-document`; o README documenta a feature (ver Implementation Decisions).

## Requisitos não funcionais

- **RNF-01:** `observability-core` continua sem Spring, SLF4J/MDC ou transporte (ADR-0001). A URI de destino é `java.net.URI`, do JDK.
- **RNF-02:** A biblioteca continua agnóstica de domínio (ADR-0006). Pix, documento e conta só aparecem em `samples/`.
- **RNF-03:** Java 25 e Spring Boot 4.1.x (ADR-0007). Nenhuma dependência de runtime nova no core ou no starter.
- **RNF-04:** Nenhum log da biblioteca por chamada de saída. Nenhum log, exceção ou `toString` contém valor de campo nem a chave do HMAC.
- **RNF-05:** As novas propriedades têm metadata de configuração para a IDE.
- **RNF-06:** Nenhuma afirmação de overhead sem medição.

## Critérios de aceite

No seam 1, o destinatário das chamadas de saída é o do `OutboundReceiverConfiguration`, e uma segunda origem fora da allowlist recebe as chamadas dos cenários de destino não autorizado. Os códigos HMAC esperados são os valores de referência calculados fora da biblioteca, como na SPEC-003.

| ID | Critério | Seam | User stories | RF/RNF |
|---|---|---|---|---|
| CA-01 | Dada uma configuração com um campo `ALLOW` e um `HMAC` com `outbound-header`, um campo sem `outbound-header` e uma allowlist com uma origem, quando se pede ao `api` de `propagation` os headers para um contexto com os três campos e uma URI dessa origem, então ele devolve exatamente os dois headers de saída, com o valor e o código de referência; para uma URI de outra origem, não devolve nenhum; um campo ausente no contexto não aparece; com a allowlist vazia, não devolve nenhum | 2 | 3, 5, 7, 8, 12 | RF-01, RF-02, RF-04 |
| CA-02 | Dadas entradas da allowlist e URIs de chamada, quando se compara a origem, então casam: host com outra caixa; porta padrão omitida de um lado e explícita do outro (`80` em `http`, `443` em `https`); chamada com caminho, query e fragmento. Casam também: um IPv6 literal com outra caixa. Não casam: outro esquema; outra porta; um IP e um nome de host para a mesma máquina; um subdomínio do host da entrada; o mesmo host com ponto final; uma chamada cujo host o `java.net.URI` não reconhece | 2 | 9, 10 | RF-05 |
| CA-03 | Dadas entradas inválidas (sem esquema, esquema `ftp`, sem host, host com `_`, porta `0`, `65536`, vazia, negativa e não numérica, IPv6 com zone ID, com caminho, com query, com fragmento, com credenciais, em branco), quando o `api` de `propagation` recebe a configuração, então cada uma é recusada com o motivo, e as entradas `https://host/` (caminho `/`), `http://[::1]:8080` e `http://[::1]` são aceitas | 2 | 11 | RF-05, RF-09 |
| CA-04 | Dados um campo de header `ALLOW` e um de body `HMAC` com `outbound-header`, um campo `ALLOW` sem `outbound-header` e o destinatário na allowlist, quando o endpoint chama o destinatário depois de ler o body, então o destinatário recebe cada header de saída com exatamente um valor, o valor recebido e o código de referência, e também o header de correlação; o campo sem `outbound-header` não chega em nenhum header; nenhum evento da biblioteca é emitido durante a chamada | 1 | 1, 2, 3, 4, 5, 12 | RF-01, RF-02, RF-06, RNF-04 |
| CA-05 | Dados os mesmos campos e uma chamada a uma origem fora da allowlist, então ela recebe o header de correlação e nenhum header de saída. Com a allowlist vazia, nem o destinatário da allowlist recebe headers de saída | 1 | 7, 8, 15 | RF-04, RF-11 |
| CA-06 | Dado um header de saída já definido pela aplicação na chamada, com outra caixa no nome, então, para uma origem da allowlist, o destinatário recebe só o valor da aplicação, uma vez; para uma origem fora da allowlist, o header da aplicação chega intacto | 1 | 16, 17 | RF-06 |
| CA-07 | Dados campos com `outbound-header` ausentes no contexto (header não enviado, valor inválido, `DROP` por variável de ambiente sobre um campo com `outbound-header` no arquivo), quando o endpoint chama o destinatário, então nenhum header de saída desses campos chega, a aplicação iniciou normalmente e a chamada termina com a resposta do destinatário | 1 | 14, 18 | RF-03, RF-06 |
| CA-08 | Dado um campo de body com `outbound-header`, quando uma chamada é feita antes da leitura do body (num `HandlerInterceptor.preHandle`), então ela leva os campos de header e não o de body; quando é feita no endpoint, leva os dois. Dentro de um escopo aninhado aberto com `ExecutionContext.empty()`, a chamada não leva nenhum campo; depois de fechá-lo, volta a levar. Uma chamada numa thread própria, fora de escopo, não leva nenhum campo | 1 | 19, 20 | RF-08 |
| CA-09 | Dadas N requisições concorrentes, sincronizadas por barreira com timeout e sem `sleep`, cada uma com valores distintos de header e de body, então cada chamada recebida pelo destinatário traz exatamente os valores da sua requisição | 1 | 21 | RF-08 |
| CA-10 | Com `context-aware.propagation.enabled=false`, campos com `outbound-header` e o destinatário na allowlist, então o destinatário não recebe nenhum header de saída nem o de correlação | 1 | 25 | RF-11 |
| CA-11 | Dado um destino da allowlist, servido pelo servidor embarcado, que responde com redirecionamento (3xx) para uma origem fora dela, quando a propagação de campos está ativa, então, para cada fábrica confirmada pelo spike, a chamada devolve o 3xx à aplicação e a origem fora da allowlist não recebe nenhuma requisição. Sem propagação de campos ativa (sem `outbound-header`, ou com a allowlist vazia), o redirecionamento segue o comportamento da fábrica, como antes desta spec | 1 (servidor embarcado) | 26, 36 | RF-07 |
| CA-12 | Dada uma configuração inválida, quando um contexto servlet mínimo inicia, então a inicialização falha nomeando a propriedade: `outbound-header` em branco e com espaço; `authorization`, `Proxy-Authorization`, `COOKIE`, o header de correlação padrão e um configurado (`X-Fluxo`), `traceparent`, `tracestate` e `baggage`; `host`, `Content-Length`, `content-type` e `Transfer-Encoding`; dois campos com `X-Saida` e `x-saida`; um campo `MASK` com `outbound-header`. Falha igual com `propagation.enabled=false` e com inicialização preguiçosa. Um campo `DROP` com `outbound-header` inicia, e um `outbound-header` com a allowlist vazia inicia | Inicialização | 13, 14, 15, 22, 23 | RF-03, RF-09, RF-11 |
| CA-13 | Dada uma entrada inválida em `field-destinations` (as do CA-03), quando o contexto inicia, então a inicialização falha nomeando a propriedade, também com `propagation.enabled=false`. A allowlist sem nenhum campo com `outbound-header` inicia | Inicialização | 11 | RF-09, RF-11 |
| CA-14 | Dado um `outbound-header` que consta, sem distinguir caixa, em `remote-fields` ou em `correlation.fields`, quando o contexto inicia com a propagação ligada, então a inicialização falha nomeando as duas propriedades, inclusive sem o Micrometer Tracing no classpath; com a propagação desligada, inicia | Inicialização | 24 | RF-10, RF-11 |
| CA-15 | Com `context-aware.enabled=false` (nas grafias do binder) ou numa aplicação que não é web servlet, uma configuração com cada erro dos CAs 12 a 14 não impede a inicialização, e nenhum bean desta spec é registrado. Sem nenhum `outbound-header`, as suítes das SPECs 001, 002 e 003 passam sem alteração | Inicialização | 30, 31 | RF-12 |
| CA-16 | Dado o JAR do starter, quando se lê `META-INF/spring-configuration-metadata.json`, então `context-aware.fields` (com `outbound-header` documentado) e `context-aware.propagation.field-destinations` aparecem com tipo e descrição, além das propriedades das SPECs 002 e 003 | Artefato do starter | 32 | RNF-05 |
| CA-17 | Dada a suíte de arquitetura, quando ela roda, então o core continua sem Spring, SLF4J ou transporte, não há ciclos, e o novo componente `propagation` só é usado pelo `api` | ArchUnit | 33 | RNF-01 |
| CA-18 | Dado o `payment-service` e o `account-service` com os formatos de log do exemplo e uma chave fictícia, quando se executa o `POST` documentado no README, então a linha do endpoint do `payment-service` e a linha do `account-service` trazem o mesmo `end-to-end-id` e o mesmo código de referência do documento; `channel-id` e `pix-key` não aparecem no `account-service`; e nenhuma linha da saída contém o documento nem a chave Pix em claro | Exemplo | 2, 34 | RF-14 |

## Casos de erro

| Situação | Comportamento |
|---|---|
| Campo com `outbound-header` ausente no contexto (não veio, inválido, `DROP`) | Header não gravado, sem log |
| Origem da chamada fora da allowlist; allowlist vazia | Nenhum header de saída gravado; header da aplicação preservado; Correlation ID enviado |
| Header de saída já definido pela aplicação | Valor da aplicação prevalece, uma vez |
| Redirecionamento (3xx) com a propagação de campos ativa | O builder auto-configurado não segue: o 3xx volta para a aplicação, e o campo não chega a outra origem |
| Redirecionamento com uma fábrica definida pela aplicação | Fora da garantia: responsabilidade da aplicação |
| Chamada fora de escopo ou depois do fechamento do escopo da requisição | Sem campos |
| `outbound-header` inválido, proibido (credencial, correlação, tracing, controle da conexão ou do corpo) ou repetido; `MASK` com `outbound-header`; entrada inválida da allowlist | Falha na inicialização nomeando a propriedade, mesmo com a propagação desligada |
| `outbound-header` em `remote-fields` ou `correlation.fields` | Falha na inicialização nomeando as duas propriedades, só com a propagação ligada |
| `propagation.enabled=false` | Nenhum header de saída, nem o de correlação |
| Starter desligado ou fora de servlet | Nada desta spec é registrado ou validado |

## Implementation Decisions

**Módulos Gradle:** `observability-core` e `observability-spring-boot-starter` (alterados), `samples/payment-service` e `samples/account-service` (alterados).

**Componentes:**
- `propagation` (core, **novo**, previsto no §4):
  - `api`: a configuração da propagação de campos (campos com header de saída e a allowlist de origens) e a decisão que, para um `ExecutionContext` e uma `java.net.URI` de destino, devolve os pares header/valor a gravar. O ticket decide o nome e a forma dos tipos.
  - A normalização das origens (caixa do host, porta padrão) e a validação das entradas ficam aqui, com o motivo da recusa, sem Spring.
  - Usa `context.api` para ler os campos. O `PropagationPolicy` previsto no §4 é renomeado ou mantido pelo ticket, e o §4 é atualizado.
- `autoconfigure` (starter, alterado): o record de propriedades ganha `outbound-header` em cada campo e `propagation.field-destinations`. As validações de forma do RF-09 acontecem no bind, como as da SPEC-003. A descrição de `context-aware.propagation` deixa de falar só do Correlation ID.
- `integration.restclient` (starter, alterado):
  - o interceptor único (ADR-0002) continua aplicando a regra do Correlation ID (ADR-0009) e passa a consultar o `api` de `propagation` para os campos, aplicando o RF-06 sobre os headers da chamada;
  - a verificação de colisão do RF-10 fica ao lado da do header de correlação, lida pelo `Binder`.
- RF-07: com a propagação de campos ativa, `integration.restclient` configura o builder auto-configurado para não seguir redirecionamentos. O ponto de extensão do Boot usado para isso é o que o spike confirmar.

**Propriedades** (prefixo `context-aware.*`):

| Propriedade | Padrão | Origem |
|---|---|---|
| `context-aware.fields.<nome>.outbound-header` | — (sem ele, o campo não é propagado) | S4.2, S4.4 |
| `context-aware.propagation.field-destinations` | vazia (nenhum destino recebe campos) | S4.5, S4.6, S4.14 |

As propriedades das SPECs 002 e 003 não mudam.

**Exemplo** (S4.9):
- `payment-service`: o `POST /pix/payments` passa a chamar o `account-service` pelo `RestClient` do builder auto-configurado. `end-to-end-id` e `payer-document` ganham `outbound-header`; `channel-id` e `pix-key`, não. A allowlist tem a origem do `account-service`; o ticket decide se ela vem da mesma propriedade da URL base, para que o teste com porta aleatória case sem configuração extra.
- `account-service`: declara os dois campos como campos de header com `ALLOW`, sem chave do HMAC, e o formato de log ganha as duas chaves.
- O `GET` existente não muda.

**Documentação:**
- **README:** os dois passos (header de saída e destino) e o padrão seguro; o formato das origens e a ausência de curinga; o par de configurações de quem envia e de quem recebe, com o alerta de que reaplicar `HMAC` no serviço chamado quebra a correlação; a precedência do header da aplicação; `MASK` sem propagação; o `DROP` por variável de ambiente; que, com a propagação de campos ativa, o builder auto-configurado deixa de seguir redirecionamentos, para qualquer destino, e que, com uma fábrica própria, o redirecionamento é responsabilidade da aplicação; o valor de um campo de header propagado como valor declarado pelo cliente; o alerta de que um campo `ALLOW` no serviço chamado aceita o valor de qualquer chamador, inclusive em claro, com a recomendação de aceitar o header só de chamadas da rede interna; que trocar para `MASK` por variável de ambiente a política de um campo com `outbound-header` impede a inicialização, e só `DROP` é seguro; que o código HMAC só é o mesmo entre serviços que usam a mesma chave; as falhas de inicialização com saídas reais; e as limitações (clientes não cobertos, threads).
- **`docs/architecture.md`:** §4, componente `propagation` e `integration.restclient`; §5, fluxo de saída dos campos; §7, ADR-0012.
- **ADRs:** ADR-0012 novo e as notas de 2026-12-12 nos ADRs 0002, 0008 e 0011, aceitos com esta spec em 2026-12-12 (S4.11, R5).

## Testing Decisions

- **Bom teste:** verifica o que sai pela fronteira: os pares devolvidos pelo `api` do core e os headers que o destinatário realmente recebe. Não inspeciona o interceptor nem a configuração interna. Os códigos HMAC esperados são literais de referência, nunca recalculados pela mesma regra no teste.
- **Seam 2 (`api` do core, unitário, sem Spring):** CAs 01 a 03, como `FieldProtectorTest` e `ExecutionContextTest`.
- **Seam 1 (suíte de componente do starter):** CAs 04 a 11, ao lado de `RestClientPropagationComponentTest`, com o destinatário do `OutboundReceiverConfiguration` e uma segunda origem fora da allowlist. O CA-09 usa barreira com timeout (`ConcurrencyBarrierConfiguration`); o CA-07 acrescenta uma fonte de variáveis de ambiente, como o CA-18 da SPEC-003; o CA-11 usa o servidor embarcado e as fábricas confirmadas pelo spike.
- **Inicialização:** CAs 12 a 15, com `WebApplicationContextRunner`, `ApplicationContextRunner` e `FilteredClassLoader`, como `ContextFieldsStartupComponentTest` e `RestClientPropagationStartupComponentTest`.
- **Artefato:** `ConfigurationMetadataTest` passa a esperar as novas propriedades (CA-16).
- **ArchUnit:** as regras de `CoreIndependenceTest` e `ComponentBoundariesTest` cobrem o novo componente sem regra nova (CA-17). A revisão prova a cobertura com uma mutação.
- **Exemplo:** `PaymentServiceComponentTest` ganha o CA-18, com a chave fictícia da SPEC-003.
- **Spike (primeiro ticket):** código descartável em `.scratch/`, como os spikes da feature 2. Confirma, no Boot 4.1.3, o mecanismo decidido no R7: (1) como o starter aplica "não seguir redirecionamento" ao builder auto-configurado; (2) se cada fábrica de requisição disponível respeita essa configuração; (3) se cada fábrica, seguindo redirecionamentos, reenvia a outra origem os headers definidos pelo interceptor; (4) o que acontece quando a aplicação define a própria fábrica com `builder.requestFactory(...)`; e qual fábrica o exemplo usa por padrão. Não deixa teste no projeto.
- **Prior art:** `RestClientPropagationComponentTest`, `RestClientPropagationStartupComponentTest`, `ContextFieldsStartupComponentTest`, `HeaderFieldEnvironmentOverrideComponentTest`, `ContextFieldsIsolationComponentTest`, `ContextFieldsEmbeddedServerComponentTest`, `FieldProtectorTest` e `PaymentServiceComponentTest`.

## Dependências

- **SPECs 001, 002 e 003 concluídas:** o contexto de execução com campos protegidos, o interceptor único do `RestClient`, a verificação de colisão com o baggage e o registro de campos.
- **Core:** nenhuma dependência nova; `java.net.URI` é do JDK.
- **Starter:** nenhuma dependência de runtime nova.
- **Exemplo:** nenhuma dependência nova.

## Out of Scope

- Allowlist para o Correlation ID, que continua indo a todos os destinos (ADR-0008).
- Allowlist por campo, curingas de subdomínio, prefixos de URL e resolução de DNS.
- Política de saída diferente da de log, e propagação do valor original.
- Propagação de campos `MASK`.
- Política nova de recebimento ou marcação dos headers propagados.
- A garantia do RF-07 quando a aplicação define a própria fábrica de requisição: o redirecionamento passa a ser responsabilidade da aplicação (R7).
- Clientes além do `RestClient` do builder auto-configurado: `RestTemplate`, `WebClient`, OpenFeign e o `HttpClient` do JDK.
- Campos em headers de resposta, baggage, tags ou *key values* do tracing.
- Propagação entre threads e `@Async` (feature 5), Kafka (feature 6) e benchmarks (feature 7).

## Questões abertas

- **Ponto de extensão do RF-07:** o mecanismo está decidido (R7). Falta o spike do primeiro ticket confirmar, no Boot 4.1.3, como o starter aplica "não seguir redirecionamento" ao builder auto-configurado e se cada fábrica respeita essa configuração. Se não houver como aplicá-la, a decisão volta ao mantenedor antes dos tickets de implementação, e a spec só é alterada com a autorização dele.

## Further Notes

- O CA-19 da SPEC-003 continua válido: ele usa campos sem `outbound-header`, que não saem em nenhuma chamada.
- O valor de `ALLOW` e o código `HMAC` já passaram pela validação de formato da SPEC-003 (`[A-Za-z0-9._-]` ou hexadecimal), então não podem injetar quebras de linha no header de saída.
- Com `trust-inbound=false`, um serviço de borda propaga campos de header vindos do cliente. O ADR-0005 continua valendo só para o Correlation ID; o README avisa que o campo é um valor declarado pelo cliente (F3.24).
- O serviço chamado não distingue um valor já protegido de um valor em claro: o seu campo `ALLOW` aceita o que chegar no header, de qualquer chamador. É um risco aceito (R1, ADR-0012), mitigado pela documentação e pela restrição de rede, não pela biblioteca.
- O RNF-04 prevalece sobre a premissa 6 do grilling: nenhum log da biblioteca por chamada de saída, em nenhum nível (R6).
