Approved: 2026-12-06
Status: done

# SPEC-002: Propagação HTTP de saída do Correlation ID pelo RestClient

- **ID:** SPEC-002
- **Feature:** 2 (`docs/architecture.md` §8)
- **Status da spec:** CONCLUÍDA em 2026-12-07: os tickets 03 a 12 foram implementados, revisados e aceitos, e a revisão final (`review-final.md`) confirmou os 19 CAs, os 11 RFs e os 6 RNFs. Aprovada pelo mantenedor em 2026-12-06. Alterada em 2026-12-07, com autorização do mantenedor, para validar o Correlation ID definido pela API do core (história 30, RF-10, RNF-01, CA-18), a partir da revisão do ticket 06. Alterada de novo em 2026-12-07, com autorização do mantenedor, para recusar a chave do MDC em `correlation.fields` (história 31, RF-07, RF-11, CA-19), a partir da revisão do ticket 09.
- **ADRs relacionados:** ADR-0001, ADR-0002, ADR-0005, ADR-0006, ADR-0007, ADR-0008, ADR-0009, ADR-0010
- **Decisões de base:** `grilling.md` desta pasta (F2.1 a F2.14, com as revisões após o primeiro spike) e os spikes [01](issues/01-spike-baggage-otel.md) e [02](issues/02-spike-interceptor-restclient.md)
- **Depende de:** SPEC-001 (concluída em 2026-12-06)

> `ready-for-agent` **não** autoriza implementação. É preciso a linha `Approved: <data>` escrita pelo mantenedor no topo deste arquivo (regra 1 do `AGENTS.md`).

## Problem Statement

Com a feature 1, cada serviço tem um Correlation ID em todas as linhas de log de uma requisição. Mas o ID para na fronteira do serviço: quando o `payment-service` chama o `account-service`, o serviço chamado começa outro fluxo, com outro ID. Quem opera os dois não consegue juntar, por `correlationId`, as linhas de log do mesmo fluxo lógico entre serviços.

Hoje as equipes resolvem isso de dois jeitos, ambos frágeis:

- cada chamada de saída copia o header à mão, e qualquer chamada esquecida quebra a correlação;
- o ID é colocado no baggage do tracing. O spike 01 mostrou que esse caminho reexpõe um ID recebido e descartado depois que o escopo fecha, e sobrescreve um header que a aplicação definiu na chamada.

O desenvolvedor quer que o ID do fluxo siga nas chamadas HTTP de saída sem escrever código, sem perder o tracing que já tem, e sem que a biblioteca reabra a falha de confiança que a feature 1 fechou.

## Solution

O starter instala um único interceptor no `RestClient.Builder` auto-configurado pelo Spring Boot. Em cada chamada feita por um `RestClient` criado a partir desse builder, o interceptor lê o contexto de execução atual:

- se a aplicação já definiu o header de correlação naquela chamada, o valor dela prevalece;
- senão, se há um Correlation ID no contexto, o interceptor grava esse ID, que é o mesmo dos logs;
- senão, a chamada segue sem o header.

O Micrometer continua responsável pelo tracing (`traceparent` e baggage), sem interferência do starter. Para que o Correlation ID tenha um único caminho, o starter recusa na inicialização uma configuração de tracing que use o mesmo nome do header como campo de baggage. Uma propriedade desliga só a propagação, mantendo o resto da feature 1.

O `payment-service` passa a chamar um novo `account-service`, configurado como serviço interno, e o README mostra o mesmo `correlationId` e o mesmo `traceId` nos logs dos dois.

## User Stories

1. Como operador, quero que o Correlation ID de uma requisição chegue aos serviços que ela chama, para filtrar por um único `correlationId` todas as linhas de log do fluxo em todos os serviços.
2. Como desenvolvedor, quero que a propagação aconteça só com a dependência do starter, sem copiar o header em cada chamada, para que nenhuma chamada esquecida quebre a correlação.
3. Como desenvolvedor, quero que o ID enviado seja o mesmo que aparece nos meus logs, para que o serviço chamado e o chamador mostrem o mesmo valor.
4. Como desenvolvedor, quero que um ID recebido e descartado pela política de confiança nunca saia no header de correlação, para que a propagação não reabra o vetor de injeção que a feature 1 fechou.
5. Como desenvolvedor, quero que, se eu definir o header de correlação numa chamada específica, o meu valor prevaleça e saia uma única vez, para manter o controle quando eu precisar.
6. Como desenvolvedor, quero que a chamada seguinte, sem header explícito, volte a levar o ID do escopo, para que a exceção de uma chamada não contamine as outras.
7. Como desenvolvedor, quero que definir o header numa chamada não altere o contexto de execução nem o MDC locais, para que meus logs continuem com o ID do fluxo.
8. Como desenvolvedor de bibliotecas internas, quero que um escopo aninhado aberto pela API do core mude o ID enviado nas chamadas feitas dentro dele, e que o ID anterior volte depois que ele fechar, inclusive com exceção.
9. Como desenvolvedor, quero que uma chamada feita fora de qualquer contexto (job, inicialização, thread própria) saia sem o header e sem log de diagnóstico, para não inventar uma correlação que não existe.
10. Como desenvolvedor de um job dentro de uma aplicação web servlet, quero abrir um escopo pela API do core com um ID meu e ter esse ID propagado nas chamadas feitas dentro dele.
11. Como desenvolvedor, quero que uma chamada feita depois do fim do escopo da requisição, mesmo com o span de tracing ainda ativo, saia sem o header de correlação, para que um ID não sobreviva ao seu escopo.
12. Como desenvolvedor, quero que o header de saída tenha o mesmo nome configurado para a entrada, para que a cadeia de serviços use um único nome.
13. Como operador que usa Micrometer Tracing, quero que o `traceparent` e o baggage independente continuem chegando intactos ao serviço chamado, para não perder o tracing distribuído.
14. Como operador que usa Micrometer Tracing, quero ver o mesmo `traceId` e o mesmo `correlationId` nos logs do chamador e do chamado, para cruzar as duas visões.
15. Como desenvolvedor sem Micrometer Tracing, quero que a propagação funcione igual, para não depender do tracer para correlacionar logs.
16. Como desenvolvedor, quero que a aplicação falhe na inicialização, nomeando as duas propriedades, se eu listar o nome do header de correlação em `management.tracing.baggage.remote-fields`, para não ter dois caminhos concorrentes para o mesmo ID.
17. Como equipe de segurança, quero a mesma falha se o nome do header estiver em `management.tracing.baggage.correlation.fields`, para que nenhum valor recebido pelo baggage chegue ao MDC sem passar pela política de confiança.
18. Como desenvolvedor, quero que essa comparação ignore maiúsculas e minúsculas, porque nomes de header HTTP não distinguem caixa.
19. Como desenvolvedor, quero desligar só a propagação por configuração, mantendo o Correlation ID na entrada e nos logs, para isolar problemas ou atender a uma política.
20. Como desenvolvedor, quero que, com a propagação desligada, a verificação de colisão do header (RF-06) também não rode, para que eu mantenha o controle da minha configuração de tracing.
21. Como desenvolvedor, quero que, com o starter inteiro desligado, nenhuma chamada de saída seja alterada, como se a biblioteca não existisse.
22. Como operador, quero que requisições concorrentes propaguem cada uma o seu próprio ID, para que a correlação entre serviços seja confiável sob carga.
23. Como desenvolvedor, quero que cada chamada leve exatamente um valor do header, para que o serviço chamado não rejeite a entrada por repetição.
24. Como desenvolvedor, quero saber exatamente quais clientes HTTP propagam e quais não, para não supor uma correlação que não existe.
25. Como responsável por um serviço com `trust-inbound=true`, quero que o README me avise que o ID aceito vai também para terceiros, porque ele pode carregar informação do chamador.
26. Como operador, quero que o README explique a limitação da chave homônima no baggage W3C recebido, para entender por que ela pode aparecer no header `baggage` de saída.
27. Como avaliador da POC, quero dois serviços de exemplo, `payment-service` (borda) e `account-service` (interno), para ver o mesmo Correlation ID atravessar a chamada entre eles.
28. Como desenvolvedor, quero autocomplete e documentação da nova propriedade na IDE.
29. Como mantenedor, quero que o novo componente respeite as fronteiras verificadas pela suíte de arquitetura.
30. Como desenvolvedor que abre escopos pela API do core, quero que um Correlation ID vazio, com caractere de controle ou fora do formato seja recusado ao montar o contexto, para que ele nunca chegue a um header de saída nem ao MDC.
31. Como equipe de segurança, quero que a aplicação falhe na inicialização se a chave do MDC do starter estiver em `management.tracing.baggage.correlation.fields`, mesmo com a propagação desligada, para que o tracing não grave nessa chave um valor recebido pelo baggage sem passar pela política de confiança.

## Requisitos funcionais

- **RF-01:** Instalar um único interceptor do Correlation ID em cada `RestClient.Builder` auto-configurado pelo Boot, por meio de um customizador. Só quando o starter e a propagação estiverem habilitados, a aplicação for web servlet e o `RestClientCustomizer` do Spring Boot (módulo `spring-boot-restclient`) estiver no classpath.
- **RF-02:** A cada chamada, aplicar a regra do ADR-0009: com o header configurado já presente na chamada, preservar o valor da aplicação, sem acrescentar outro; ausente e com Correlation ID no contexto atual, gravar exatamente um valor, o ID do escopo ativo; ausente e sem Correlation ID, seguir sem o header.
- **RF-03:** Ler o contexto de execução no momento de cada chamada, sem guardar valor entre chamadas. A leitura reflete escopos aninhados abertos e fechados, inclusive após exceção.
- **RF-04:** Usar como nome do header de saída o valor efetivo de `context-aware.correlation.header` (padrão `X-Correlation-Id`). A detecção do header explícito não distingue caixa.
- **RF-05:** Não ler, gravar, registrar nem remover nada do baggage do tracing. O starter não registra campo remoto nem campo de correlação.
- **RF-06:** Nas mesmas condições do RF-01, falhar na inicialização se o nome efetivo do header constar em `management.tracing.baggage.remote-fields` ou em `management.tracing.baggage.correlation.fields`, sem distinguir caixa e inclusive quando o header usa o padrão por omissão. A mensagem nomeia `context-aware.correlation.header` e a propriedade de tracing em conflito. A verificação não depende das classes do Micrometer estarem no classpath.
- **RF-07:** Nova propriedade `context-aware.propagation.enabled`, padrão `true`. Com `false`, nenhum interceptor é instalado e a verificação de colisão do header (RF-06) não roda (a do RF-11 continua); o restante da feature 1 continua igual. Com `context-aware.enabled=false`, nada da propagação é registrado, seja qual for essa propriedade.
- **RF-08:** O interceptor não emite logs, nem quando não acrescenta o header.
- **RF-09:** Fornecer `samples/account-service` (serviço interno, `trust-inbound=true`) e fazer o endpoint do `samples/payment-service` chamar o `account-service` pelo `RestClient` do builder auto-configurado. Os dois exemplos usam Micrometer Tracing com o bridge OTel, sem exporter, e exibem `correlationId` e `traceId` no formato de log. O README mostra a chamada e as linhas dos dois serviços.
- **RF-10:** `ExecutionContext.withCorrelationId` aplica ao ID a regra de formato do ADR-0005: até 128 caracteres de `[A-Za-z0-9._-]`, sem vazio e sem caractere de controle. Com `null`, lança `NullPointerException`; com valor fora da regra, `IllegalArgumentException`. A mensagem nomeia o motivo (vazio, caractere de controle, tamanho ou formato) sem repetir o valor recebido. O contexto não é criado, e nenhum escopo, log ou chamada de saída usa o valor.
- **RF-11:** Com o starter habilitado numa aplicação web servlet, seja qual for `context-aware.propagation.enabled`, falhar na inicialização se o valor efetivo de `context-aware.correlation.mdc-key` (padrão `correlationId`, inclusive omitido) constar em `management.tracing.baggage.correlation.fields`, sem distinguir caixa e sem os espaços em volta. A mensagem nomeia `context-aware.correlation.mdc-key` e `management.tracing.baggage.correlation.fields`. A verificação lê a lista pelo `Binder`, sem depender das classes do Micrometer, e falha antes da primeira requisição, também com inicialização preguiçosa. Motivo, confirmado por experimento na revisão do ticket 09: o Micrometer grava no MDC, sob o nome do campo, o valor recebido no `baggage` W3C, e esse valor substitui o Correlation ID do starter nos logs sem passar pela política de confiança (ADR-0005). Basta `correlation.fields`; `remote-fields` não é necessário.

## Requisitos não funcionais

- **RNF-01:** `observability-core` continua sem dependência de Spring, SLF4J/MDC ou transporte (ADR-0001). A única alteração da feature 2 no core é a validação do RF-10, sem dependência nova e sem ciclo entre componentes.
- **RNF-02:** A biblioteca continua sem chave de domínio. Pix e contas só aparecem em `samples/` (ADR-0006).
- **RNF-03:** Java 25 e Spring Boot 4.1.x (ADR-0007). O starter não ganha dependência de runtime nova: o cliente HTTP vem da aplicação. O `spring-boot-restclient` entra no starter só como dependência opcional (`compileOnly`).
- **RNF-04:** Nenhum log da biblioteca acima de DEBUG por chamada; o interceptor não registra nada (RF-08).
- **RNF-05:** A nova propriedade tem metadata de configuração para a IDE.
- **RNF-06:** Nenhuma afirmação de overhead sem medição.

## Critérios de aceite

Na borda HTTP (seam 1), um destinatário HTTP local, independente do starter, registra todos os valores do header de correlação, do `traceparent` e do header W3C `baggage` de cada chamada recebida. "Exatamente um valor" significa uma única ocorrência do header com um único valor.

| ID | Critério | Seam | User stories | RF/RNF |
|---|---|---|---|---|
| CA-01 | Dados a configuração padrão (`trust-inbound=false`) e uma requisição de entrada com `X-Correlation-Id: forjado`, quando o endpoint faz uma chamada pelo `RestClient` do builder auto-configurado, então o destinatário recebe exatamente um `X-Correlation-Id`, igual ao `correlationId` dos eventos do endpoint e ao header da resposta. `forjado` não aparece no header de correlação recebido | 1 | 1, 2, 3, 4, 23 | RF-01, RF-02, RF-04 |
| CA-02 | Dados `trust-inbound=true` e a entrada `A`, quando o endpoint faz uma chamada definindo o header como `B` e em seguida outra sem definir, então o destinatário recebe exatamente `B` na primeira e exatamente `A` na segunda. Os eventos do endpoint antes, entre e depois das chamadas trazem `correlationId=A`, e a leitura pela API do core devolve `A`. Na variante em que a primeira chamada define o header como `""`, o destinatário não recebe o ID do contexto no header de correlação | 1 | 5, 6, 7 | RF-02 |
| CA-03 | Dados `trust-inbound=true` e a entrada `A`, quando o endpoint faz três chamadas (antes de abrir pela API do core um escopo aninhado `B`, dentro dele e depois de fechá-lo), então o destinatário recebe `A → B → A`. Na variante em que o código dentro de `B` lança uma exceção capturada fora dele, antes da terceira chamada, o resultado é o mesmo | 1 | 8 | RF-02, RF-03 |
| CA-04 | Dada uma chamada feita fora de qualquer requisição e de qualquer escopo, com tracing ativo e sem span prévio, então o destinatário não recebe o header de correlação e o starter não emite evento. Quando o mesmo código abre pela API do core um escopo com `job-1` e repete a chamada, então o destinatário recebe exatamente `job-1` | 1 | 9, 10 | RF-02, RF-08 |
| CA-05 | Dado o span HTTP de entrada ainda ativo depois que o filtro de correlação fechou o escopo da requisição, quando se faz uma chamada nesse ponto, então o destinatário não recebe o header de correlação, e o `traceparent` recebido pertence ao mesmo trace da entrada | 1 | 11 | RF-02, RF-03 |
| CA-06 | Dados `context-aware.correlation.header=X-Fluxo` e `trust-inbound=true`, quando a entrada traz `X-Fluxo: custom-1` e o endpoint faz uma chamada, então o destinatário recebe exatamente `X-Fluxo: custom-1` e nenhum `X-Correlation-Id` | 1 | 12 | RF-04 |
| CA-07 | Dados tracing ativo, uma entrada com `traceparent` conhecido e um campo de baggage independente configurado pela aplicação em `remote-fields`, quando o endpoint faz uma chamada, então o destinatário recebe o mesmo trace no `traceparent`, o campo independente intacto e exatamente um header de correlação | 1 | 13 | RF-05 |
| CA-08 | Dado o tracing desligado (auto-configuração do tracer excluída), quando se repetem os cenários dos CAs 01, 02 e 04, então o header de correlação recebido é o mesmo, e nenhum `traceparent` é recebido | 1 | 15 | RF-01, RF-02 |
| CA-09 | Dados `trust-inbound=false` e uma entrada com `X-Correlation-Id: forjado` e `baggage: X-Correlation-Id=forjado`, quando o endpoint faz uma chamada, então o header de correlação recebido traz exatamente o ID dos logs. O reenvio da chave dentro do `baggage` W3C é a limitação aceita do ADR-0009 e não é verificado como erro | 1 | 4, 26 | RF-02, RF-05 |
| CA-10 | Dadas N requisições concorrentes com IDs distintos e `trust-inbound=true`, sincronizadas por latch ou barreira com timeout e sem `sleep`, quando cada uma faz uma chamada de saída, então o destinatário recebe, por chamada, exatamente o ID da requisição que a fez | 1 | 22 | RF-03 |
| CA-11 | Dado um contexto servlet mínimo com o starter e a propagação habilitados, quando o nome efetivo do header (inclusive o padrão omitido) consta em `remote-fields` ou em `correlation.fields`, com a mesma grafia ou só com caixa diferente, então a inicialização falha e a mensagem nomeia `context-aware.correlation.header` e a propriedade em conflito. Com um campo alheio nessas listas, o contexto inicia | Inicialização | 16, 17, 18 | RF-06 |
| CA-12 | Com `context-aware.propagation.enabled=false`, o contexto inicia mesmo com cada colisão do CA-11 e não registra o customizador do starter. No seam 1, com um escopo ativo, a chamada sai sem o header de correlação, e a entrada e os logs seguem como na feature 1. Com `context-aware.enabled=false`, nenhum bean da propagação é registrado | Inicialização e 1 | 19, 20, 21 | RF-07 |
| CA-13 | Dado o Micrometer Tracing ausente do classpath, quando o contexto servlet inicia sem colisão, então o contexto inicia e o customizador do starter é registrado. Com o nome do header em `remote-fields`, ainda sem o Micrometer, a inicialização falha com a mesma mensagem do CA-11. Sem o `spring-boot-restclient` no classpath, o contexto servlet inicia e nenhum bean da propagação é registrado. Dada uma aplicação que não é web servlet, nenhum bean da propagação é registrado. Nesses dois casos (sem `spring-boot-restclient` ou fora de servlet), o nome do header em `remote-fields` não impede a inicialização | Inicialização | 15 | RF-01, RF-06 |
| CA-14 | Dado o JAR do starter, quando se lê `META-INF/spring-configuration-metadata.json`, então as seis propriedades (as cinco da SPEC-001 mais `context-aware.propagation.enabled`) têm nome, tipo, descrição e valor padrão conforme a tabela de configuração | Artefato do starter | 28 | RNF-05 |
| CA-15 | Dada a suíte de arquitetura, quando ela roda, então o core continua sem dependência de Spring, SLF4J ou transporte, não há ciclos e o novo componente `integration.restclient` só usa outros componentes pelo `api` | ArchUnit | 29 | RNF-01 |
| CA-16 | Dados o `payment-service` (borda) e o `account-service` (interno), com o formato de log dos exemplos, quando se executa a chamada documentada no README, então a linha do endpoint do `payment-service` e a do `account-service` mostram o mesmo `correlationId`, igual ao header da resposta, e o mesmo `traceId` | Exemplo | 14, 27 | RF-09 |
| CA-17 | Dados `trust-inbound=true`, a entrada `A` e um interceptor da aplicação registrado no builder injetado depois do customizador do starter, quando o endpoint faz uma chamada em que esse interceptor usa `set` para o header de correlação com `B`, então o destinatário recebe exatamente `B`. Na variante com `add`, o destinatário recebe dois valores, `A` e `B`, o comportamento documentado | 1 | 5, 23 | RF-02 |
| CA-18 | Dados IDs válidos (`job-1`, um UUID, 128 caracteres permitidos), quando se monta o contexto pela API do core, então ele traz o ID. Dados `null`, `""`, `" "`, um valor com CR/LF ou tabulação, 129 caracteres e um valor com caractere fora do formato (por exemplo `pedido 123`), então a montagem falha com a exceção do RF-10, a mensagem nomeia o motivo e não contém o valor, e o contexto ativo na thread continua o anterior. No seam 1, um código que tenta abrir um escopo com CR/LF antes de uma chamada recebe a exceção, e nenhuma chamada chega ao destinatário | Core e 1 | 30 | RF-10 |
| CA-19 | Dado um contexto servlet mínimo com o starter habilitado, quando o valor efetivo de `mdc-key` (o padrão omitido `correlationId` ou um configurado, como `fluxoId`) consta em `correlation.fields`, com a mesma grafia, só com caixa diferente ou com espaços em volta num valor indexado, então a inicialização falha e a mensagem nomeia `context-aware.correlation.mdc-key` e `management.tracing.baggage.correlation.fields`. O mesmo vale com `propagation.enabled=false`, sem o Micrometer Tracing no classpath, sem o `spring-boot-restclient` e com inicialização preguiçosa. Com `mdc-key` só em `remote-fields`, ou com um campo alheio em `correlation.fields`, o contexto inicia. Com `context-aware.enabled=false` ou fora de servlet, a colisão não impede a inicialização | Inicialização | 31 | RF-11 |

## Casos de erro

| Situação | Comportamento |
|---|---|
| Sem contexto ativo na chamada | Header ausente, sem log |
| Header já definido pela aplicação na chamada | Valor da aplicação, uma única vez; contexto e MDC locais intactos |
| Header definido pela aplicação com valor vazio ou em branco | Preservado como explícito, sem validação na saída; o destinatário aplica a própria política de confiança |
| Header gravado por interceptor da aplicação executado depois do do starter | `set` substitui o valor; `add` resulta em dois valores (responsabilidade da aplicação, documentado no README) |
| Nome do header em `remote-fields` ou `correlation.fields` (sem distinguir caixa) | Nas mesmas condições do RF-01, a inicialização falha nomeando as duas propriedades |
| Mesma colisão com `propagation.enabled=false` ou `enabled=false` | A aplicação inicia; a configuração de tracing é dela |
| Chave do MDC (`mdc-key`) em `correlation.fields` (sem distinguir caixa) | Com o starter habilitado numa aplicação servlet, mesmo com `propagation.enabled=false`, a inicialização falha nomeando `context-aware.correlation.mdc-key` e `management.tracing.baggage.correlation.fields` (RF-11). Com `enabled=false`, a aplicação inicia |
| Chave homônima no `baggage` W3C recebido | Limitação aceita (ADR-0009): o propagador do tracer a reenvia dentro de `baggage`; o header dedicado leva o ID dos logs |
| Chamada por cliente fora do escopo (RF-01) | Sem propagação (limitação documentada) |
| Escopo montado pela API do core com ID nulo, vazio, com caractere de controle, longo demais ou fora do formato | A montagem falha (RF-10), com mensagem que nomeia o motivo sem repetir o valor; nenhum header nem log usa o valor |

## Implementation Decisions

**Módulos Gradle:**
- `observability-spring-boot-starter` (alterado);
- `samples/payment-service` (alterado);
- `samples/account-service` (novo, previsto no `docs/architecture.md` §3).

O `observability-core` muda só no RF-10: `context.api` passa a usar, pelo `api`, a regra de formato de `correlation.api`, que hoje fica privada em `CorrelationIdResolver`. Hoje `correlation` não depende de `context`, então não surge ciclo. A regra continua uma só, sem duplicação. O ticket decide como expô-la no `api`.

**Componentes:**
- `integration.restclient` (starter, interno), previsto no `docs/architecture.md` §4:
  - um customizador do `RestClient.Builder` acrescenta o interceptor uma única vez por builder;
  - o interceptor implementa a tabela do ADR-0009 lendo `ExecutionContext.current()` pelo `api` do core;
  - a auto-configuração fica condicionada ao starter habilitado (mesma condição de `enabled` da feature 1), a `context-aware.propagation.enabled`, a aplicação web servlet e à presença do `RestClientCustomizer` do Boot (`spring-boot-restclient`);
  - a verificação de colisão lê `management.tracing.baggage.remote-fields` e `management.tracing.baggage.correlation.fields` pelo `Binder` do ambiente, sem depender das classes do Micrometer, e falha antes da primeira requisição.
- `mdc` (starter): a verificação do RF-11 fica com a auto-configuração do MDC, condicionada só ao starter habilitado e à aplicação web servlet, como na feature 1, e não à propagação. Ela lê `management.tracing.baggage.correlation.fields` pelo `Binder` e falha num bean que não é preguiçoso, como a verificação do ticket 07.
- **`propagation` (core) não é criado nesta feature.** **Decidido pelo mantenedor em 2026-12-06.** A tabela do §4 o prevê para a feature 2 com a interface `PropagationPolicy` ("decidir o que propagar"). Mas pela F2.1 e pelo ADR-0008 a feature 2 propaga só o Correlation ID, a todos os destinos, e não há o que decidir. Criar o componente agora seria abstração por antecipação (`CODING_STANDARDS.md` §2). Ele nasce na feature 3, com a `FieldPolicy` e a allowlist de destinos de identificadores de negócio. O ticket que criar `integration.restclient` atualiza a linha de `propagation` no §4 para a feature 3.
- `autoconfigure` (starter): o record de propriedades ganha o grupo `propagation` com `enabled`.

**Propriedades** (prefixo `context-aware.*`):

| Propriedade | Padrão | Origem |
|---|---|---|
| `context-aware.enabled` | `true` | SPEC-001 |
| `context-aware.correlation.header` | `X-Correlation-Id` | SPEC-001; também o header de saída (F2.5) |
| `context-aware.correlation.mdc-key` | `correlationId` | SPEC-001 |
| `context-aware.correlation.return-in-response` | `true` | SPEC-001 |
| `context-aware.correlation.trust-inbound` | `false` | SPEC-001 |
| `context-aware.propagation.enabled` | `true` | F2.12, ADR-0008 |

**Clientes cobertos (F2.8):** só o `RestClient` criado a partir do `RestClient.Builder` auto-configurado. Não são cobertos: `RestClient.create()`, builder montado à mão, `RestTemplate`, `WebClient`, OpenFeign e `HttpClient` do JDK.

**Exemplos:**
- `account-service`: porta 8081, `trust-inbound=true`, um endpoint fictício de conta que registra um log.
- `payment-service`: o endpoint de consulta Pix chama o `account-service` pelo `RestClient` do builder auto-configurado. A URL base vem de uma propriedade do exemplo, com padrão `http://localhost:8081`.
- Os dois declaram `micrometer-tracing-bridge-otel` e `spring-boot-micrometer-tracing-opentelemetry` (ADR-0007), com amostragem 1.0 e sem exporter. O formato de log mostra `correlationId` e `traceId`.

**Documentação:**
- README: propagação de saída, a exigência do `spring-boot-starter-restclient`, clientes cobertos e não cobertos, o uso de `set` (e não `add`) para o header de correlação em interceptor próprio, falha por colisão, a falha por `mdc-key` em `correlation.fields`, que vale também com a propagação desligada (RF-11), `propagation.enabled`, a consequência de `trust-inbound=true` para terceiros (ADR-0008), a limitação do baggage W3C (ADR-0009) e o alerta da F2.12 (com a propagação desligada, um campo listado pela aplicação em `remote-fields` volta a propagar o valor recebido sem validação).
- `docs/architecture.md`: §4 conforme a decisão sobre `propagation`; §5 com o fluxo de saída.

## Testing Decisions

- **Bom teste:** verifica o que o destinatário recebe na rede e o que os eventos de log trazem, pela fronteira. Não inspeciona o interceptor, o customizador nem o builder. `MDC.get` direto não é usado (`CODING_STANDARDS.md` §6).
- **Seam 1 (suíte de componente do starter):** a aplicação de teste ganha um endpoint que faz chamadas pelo `RestClient` do builder auto-configurado a um destinatário HTTP local, em porta efêmera e independente do starter, que registra os headers recebidos. Chamadas HTTP reais, não `MockRestServiceServer`, porque os spikes mostraram diferenças que só aparecem no destinatário real.
  - O tracing já está ativo na suíte (CA-16 da SPEC-001). A variante sem tracing do CA-08 exclui a auto-configuração do tracer: o spike 02 mostrou que `management.tracing.enabled=false` ainda produzia `traceparent`.
  - O CA-05 reaproveita a fixture que envolve o filtro real de observação HTTP (`ObservationProbeConfiguration`) para fazer a chamada depois da saída do filtro de correlação, ainda dentro do span.
  - O CA-04 executa o código fora de requisição numa thread própria da fixture.
  - A concorrência do CA-10 usa barreira com timeout, sem `sleep`, como o CA-15 da SPEC-001.
  - O CA-17 registra um interceptor da aplicação de teste no builder injetado.
- **Inicialização:** `WebApplicationContextRunner` e `ApplicationContextRunner` com as auto-configurações do starter, como em `StarterStartupComponentTest`. O CA-13 remove o Micrometer Tracing e, em outra variante, o `spring-boot-restclient` com `FilteredClassLoader`.
- **Core (unitário):** o CA-18 testa `ExecutionContext` pela API pública, como `ExecutionContextTest`, sem Spring.
- **Artefato:** `ConfigurationMetadataTest` passa a esperar seis propriedades.
- **Exemplo:** um teste de componente no `payment-service` sobe as duas aplicações em portas efêmeras, faz a chamada do README e lê a saída formatada dos dois serviços, como `PaymentServiceComponentTest`.
- **ArchUnit:** as regras existentes de `ComponentBoundariesTest` e `CoreIndependenceTest` cobrem o novo componente sem regra nova.
- **Prior art:** `CorrelationIdEmbeddedServerComponentTest` (cliente HTTP do JDK e servidor embarcado), `TracingCoexistenceComponentTest`, `CorrelationIsolationComponentTest`, `StarterStartupComponentTest`, `StarterDisabledComponentTest`, `PaymentServiceComponentTest` e o experimento do spike 02.

## Dependências

- **SPEC-001 concluída.** Esta spec usa o filtro de correlação, a API do core (`ExecutionContext`), as propriedades e as condições `enabled` e servlet.
- **Starter:**
  - `org.springframework.boot:spring-boot-restclient` como `compileOnly`, porque o `RestClientCustomizer` vem da aplicação (RF-01, RNF-03).
  - O interceptor usa tipos do `spring-web`, que já chega como `compileOnly` pelo `spring-webmvc`.
  - Nenhuma dependência de runtime nova.
- **Suíte de componente do starter:**
  - `spring-boot-starter-restclient`.
  - O destinatário de teste é o `com.sun.net.httpserver.HttpServer` do JDK, em `127.0.0.1` com porta efêmera, como no spike 02, sem biblioteca nova.
  - O tracing continua com `micrometer-tracing-bridge-otel` e `spring-boot-micrometer-tracing-opentelemetry`, que já estão na suíte.
- **Exemplos:** `payment-service` e `account-service` declaram `spring-boot-starter-webmvc`, `micrometer-tracing-bridge-otel` e `spring-boot-micrometer-tracing-opentelemetry`. Só o `payment-service`, que faz chamadas, declara `spring-boot-starter-restclient`. Nenhum declara exporter.
- Ficam de fora o `spring-boot-starter-actuator` e o `opentelemetry-sdk` explícito usados no spike: a suíte da feature 1 já obtém o tracing ativo sem eles.

## Out of Scope

- Identificadores de negócio, `FieldPolicy`, allowlist de destinos e o componente `propagation`: feature 3.
- Reavaliar as opções rejeitadas no ADR-0008 (allowlist de destinos para o Correlation ID): feature 3, junto com a allowlist de identificadores de negócio.
- Propagação em aplicações que não são web servlet (worker, batch, `web-application-type=none`): o starter não registra nada fora de servlet, regra da SPEC-001.
- Clientes além do `RestClient` do builder auto-configurado (F2.8).
- Propagação entre threads, `@Async`, MVC assíncrono e `ThreadLocalAccessor`: feature 5.
- Kafka, WebFlux e clientes reativos.
- Remover ou reescrever a chave homônima do baggage W3C recebido (rejeitado no ADR-0009).
- Propriedade separada para o nome do header de saída (F2.5).
- Projeção no MDC fora de requisições (pendência da SPEC-001); a propagação de um escopo manual (CA-04) não depende dela.
- Exporter de tracing nos exemplos.
- Benchmarks e publicação no Maven Central.

## Questões abertas

Nenhuma.

Decididas:
- O componente `propagation` só nasce na feature 3 (mantenedor, 2026-12-06; ver Implementation Decisions).
- A reavaliação das justificativas rejeitadas no ADR-0008, que se apoiavam no caminho do baggage abandonado na revisão do ADR-0002, fica para a feature 3. A decisão de enviar a todos os destinos continua valendo nesta spec (mantenedor, 2026-12-06; ver Out of Scope).

## Further Notes

- Spring Boot 4.1.3 aplica os `RestClientCustomizer` ao `RestClient.Builder` auto-configurado, que é um bean de escopo protótipo: cada builder injetado recebe o customizador uma vez. O spike 02 registrou `INSTALL instances=1` com esse mecanismo.
- O `traceparent` e a observação do `RestClient` vêm da instrumentação do próprio Boot sobre o builder auto-configurado; o starter não participa.
- Versões de referência verificadas nos spikes: Boot 4.1.3, Micrometer Tracing 1.7.3 (bridge OTel), SDK OTel 1.62.0.
