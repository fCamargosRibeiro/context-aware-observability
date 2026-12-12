Approved: 2026-12-11
Status: done

# SPEC-003: Extração segura de identificadores de negócio para os logs

- **ID:** SPEC-003
- **Feature:** 3, primeira parte (`docs/architecture.md` §8). A propagação desses identificadores é a SPEC-004 (F3.1).
- **Status da spec:** CONCLUÍDA em 2026-12-12: os tickets 01 a 08 foram implementados, revisados e aceitos, e a revisão final (`review-final.md`) confirmou os 22 CAs, os 16 RFs e os 6 RNFs. Aprovada pelo mantenedor em 2026-12-11.
- **ADRs relacionados:** ADR-0001, ADR-0003, ADR-0004 (acréscimo de 2026-12-10, aceito em 2026-12-11), ADR-0005, ADR-0006, ADR-0009, ADR-0010, ADR-0011 (aceito em 2026-12-11)
- **Decisões de base:** `grilling.md` desta pasta (F3.1 a F3.24 e as premissas confirmadas)
- **Depende de:** SPEC-001 e SPEC-002 (concluídas)

> `ready-for-agent` **não** autoriza implementação. É preciso a linha `Approved: <data>` escrita pelo mantenedor no topo deste arquivo (regra 1 do `AGENTS.md`), e o ADR-0011 e o acréscimo ao ADR-0004 aceitos.

## Problem Statement

Com as features 1 e 2, todas as linhas de log de um fluxo têm o mesmo Correlation ID, inclusive entre serviços. Mas quem opera o serviço raramente começa uma investigação por um Correlation ID. Começa pelo que o cliente ou o negócio informa: o identificador de um pagamento, o canal de origem, o documento de quem pagou. Hoje, para achar as linhas de um pagamento, alguém precisa primeiro descobrir o Correlation ID dele em outro sistema.

As equipes resolvem isso colocando os identificadores no MDC à mão, em cada controller, e o resultado é frágil e inseguro:

- cada endpoint repete o código, e um endpoint esquecido fica sem o identificador;
- o valor vai para o log como chegou, inclusive documentos, chaves Pix e quebras de linha que injetam linhas falsas;
- o MDC não é restaurado em todos os caminhos, e um valor sobra para a próxima requisição na mesma thread.

O desenvolvedor quer declarar quais identificadores de negócio aparecem nos logs e como cada um aparece, sem código de MDC, sem que um dado sensível vá para o log em claro, e sem que um campo não declarado vaze.

## Solution

O desenvolvedor declara cada campo num registro central, em `context-aware.fields.<nome>`, com uma política (`ALLOW`, `MASK`, `HMAC` ou `DROP`) e, se o valor vier de um header, o nome do header. Para um valor do body, ele anota o componente do record do `@RequestBody` com `@ContextField("<nome>")`.

O starter:

- lê os campos de header quando abre o escopo da requisição, junto com o Correlation ID, e eles aparecem desde a primeira linha de log;
- lê os campos do body logo depois da desserialização e os acrescenta num escopo aninhado, que o fechamento do escopo da requisição encerra;
- valida cada valor e aplica a política na extração, de modo que o contexto de execução e o MDC só guardam o resultado: o valor (`ALLOW`), a máscara (`MASK`) ou o código HMAC (`HMAC`);
- omite um valor inválido, com um diagnóstico em DEBUG que traz o nome do campo e o motivo, nunca o valor;
- recusa na inicialização uma configuração perigosa: nome fora do padrão, política ausente, header de credencial ou de tracing, colisão de chave no MDC, chave do HMAC fraca ou ausente.

Campo não declarado não é extraído. Nada vai para a resposta, para o tracing ou para outros serviços nesta spec.

O `payment-service` ganha um endpoint `POST` que mostra no log um identificador em claro, um documento como código HMAC, uma chave Pix mascarada e o canal recebido num header.

## User Stories

1. Como operador, quero ver nos logs os identificadores de negócio de uma requisição, para começar uma investigação pelo que o cliente informou, sem precisar descobrir o Correlation ID antes.
2. Como desenvolvedor, quero declarar os campos na configuração, sem código de MDC nos controllers, para que nenhum endpoint fique sem o identificador.
3. Como desenvolvedor, quero mapear um header para um campo, para registrar dados que chegam fora do body, como o canal de origem.
4. Como desenvolvedor, quero marcar um componente do record do body com `@ContextField`, para registrar um identificador que só existe no body.
5. Como desenvolvedor, quero que os campos de header apareçam desde a primeira linha de log da requisição, inclusive nas linhas dos filtros e da segurança.
6. Como desenvolvedor, quero saber que os campos do body só aparecem depois que o body é lido, para não procurá-los nas linhas anteriores.
7. Como equipe de segurança, quero que um campo não declarado nunca vá para o log, mesmo que alguém o anote com `@ContextField`, para que a coleta de dados seja uma decisão explícita.
8. Como equipe de segurança, quero que todas as decisões de coleta fiquem num único lugar da configuração, para auditá-las sem ler o código.
9. Como equipe de LGPD, quero mascarar um campo, mantendo só os 4 últimos caracteres, para que o suporte reconheça o valor sem que ele fique legível.
10. Como equipe de LGPD, quero registrar um documento como código HMAC, para correlacionar as linhas do mesmo documento sem expô-lo, e sem que o código possa ser revertido por força bruta.
11. Como operador, quero que o mesmo documento gere o mesmo código HMAC em campos e serviços diferentes que usam a mesma chave, para achar todas as linhas sobre ele.
12. Como equipe de segurança, quero que serviços com chaves diferentes gerem códigos diferentes, para controlar quem consegue correlacionar.
13. Como operador de produção, quero desligar um campo por variável de ambiente, com `DROP`, sem apagar a configuração dos outros ambientes.
14. Como equipe de segurança, quero que o contexto de execução nunca guarde o valor original de um campo `MASK` ou `HMAC`, para que nenhuma saída futura, como a propagação, o exponha.
15. Como desenvolvedor, quero ler os campos do contexto atual pela API do core, sem depender do MDC.
16. Como mantenedor, quero que só um valor que passou pela política possa entrar no contexto, garantido pelo tipo, para que nenhuma integração nova grave um valor bruto.
17. Como desenvolvedor, quero que um valor com quebra de linha, caractere de controle, tamanho excessivo ou caractere fora do formato seja omitido, para que ninguém injete linhas falsas no log.
18. Como desenvolvedor, quero um diagnóstico em DEBUG que diga qual campo foi omitido e por quê, sem o valor, para entender a ausência sem expor o dado.
19. Como desenvolvedor, quero que um header repetido seja tratado como inválido, como no Correlation ID.
20. Como desenvolvedor, quero que um campo `HMAC` aceite valores com espaços, `@` ou `+`, como e-mails e telefones, porque o log só recebe o código.
21. Como equipe de segurança, quero que a aplicação não suba se um campo mapear `Authorization`, `Proxy-Authorization` ou `Cookie`, para que credenciais nunca vão para o log.
22. Como mantenedor, quero que a aplicação não suba se um campo mapear o header de correlação ou os headers de tracing, para que eles não contornem a política de confiança nem o tracing.
23. Como desenvolvedor, quero que a aplicação não suba se um nome de campo colidir com a chave do Correlation ID, com `traceId`, com `spanId` ou com um campo de `correlation.fields` do tracing, para que um valor não substitua outro no log.
24. Como desenvolvedor, quero que um nome de campo fora do kebab-case, uma política ausente ou desconhecida e um header inválido impeçam a inicialização, com a propriedade nomeada.
25. Como equipe de segurança, quero que a chave do HMAC venha em Base64, com pelo menos 32 bytes, e nunca apareça em log ou mensagem de erro.
26. Como desenvolvedor, quero que a aplicação não suba se um campo usar `HMAC` sem chave.
27. Como operador, quero que os campos continuem nos logs da página de erro de uma exceção não tratada, porque são as linhas que mais importam numa investigação.
28. Como desenvolvedor, quero que os campos do body continuem nos logs de um `@ExceptionHandler`.
29. Como operador, quero que os campos de uma requisição nunca apareçam na próxima requisição atendida pela mesma thread.
30. Como operador, quero que requisições concorrentes registrem cada uma os seus próprios campos.
31. Como desenvolvedor, quero que um escopo aninhado aberto pela API do core sem os campos não mostre os campos do escopo externo no MDC, e que eles voltem quando o escopo fecha.
32. Como desenvolvedor, quero que tipos simples de componente (texto, inteiros, `UUID`, `enum`) sejam aceitos, e que outros tipos sejam omitidos com diagnóstico, sem derrubar a requisição.
33. Como desenvolvedor, quero que um `@ContextField` apontando para um campo de header ou para um nome repetido no mesmo record seja ignorado com diagnóstico, sem derrubar a requisição.
34. Como responsável por um serviço de borda, quero que os campos de header sejam extraídos mesmo com `trust-inbound=false`, sabendo que são valores declarados pelo cliente.
35. Como desenvolvedor, quero que, sem nenhum campo declarado, a aplicação se comporte exatamente como antes.
36. Como desenvolvedor, quero que, com o starter desligado, nada desta feature seja registrado ou validado.
37. Como desenvolvedor, quero autocomplete e documentação das novas propriedades na IDE.
38. Como avaliador da POC, quero um exemplo no `payment-service` que mostre no log um identificador em claro, um documento como HMAC, uma chave Pix mascarada e um campo de header.
39. Como desenvolvedor, quero que o README explique as limitações: variável de caminho, query string, records aninhados, coleções, formulários e valores fora do formato com `MASK`.
40. Como mantenedor, quero que os novos componentes respeitem as fronteiras verificadas pela suíte de arquitetura, e que o core continue sem Spring.

## Requisitos funcionais

- **RF-01: Registro de campos.** Cada campo é declarado em `context-aware.fields.<nome>`, com `policy` (obrigatória: `ALLOW`, `MASK`, `HMAC` ou `DROP`) e, opcionalmente, `header`. Com `header`, o campo só é lido desse header; sem `header`, só de `@ContextField` no body (F3.3, F3.15). Campo não declarado não é extraído. Dois campos podem ler o mesmo header.
- **RF-02: Nome do campo.** O nome segue o kebab-case minúsculo: começa por letra e só tem letras minúsculas, dígitos e `-`. É o mesmo na configuração, em `@ContextField` e como chave no MDC, sem prefixo nem conversão (F3.11).
- **RF-03: Validação do valor**, antes da política (F3.13):
  - `ALLOW` e `MASK`: de 1 a 128 caracteres de `[A-Za-z0-9._-]`, a regra do ADR-0005;
  - `HMAC`: de 1 a 256 caracteres, sem caractere de controle;
  - valor vazio ou só com espaços conta como ausente, como no ADR-0005;
  - header repetido, em mais de uma linha ou com valores separados por vírgula, é inválido.
- **RF-04: Políticas** (ADR-0004 e o acréscimo de 2026-12-10):
  - `ALLOW`: o valor como chegou;
  - `MASK`: `***` seguido dos 4 últimos caracteres, ou só `***` com menos de 8 caracteres;
  - `HMAC`: hexadecimal minúsculo dos 16 primeiros bytes do HMAC-SHA256 dos bytes UTF-8 do valor, com a chave configurada;
  - `DROP`: o campo não é extraído, sem diagnóstico.
- **RF-05: Política na extração.** O contexto de execução só guarda o resultado da política. O `api` do core só aceita um campo como `ProtectedValue`, que só é criado aplicando uma política a um valor validado (ADR-0011).
- **RF-06: Leitura pelo core.** O contexto de execução expõe `field(nome)` e `fields()` (mapa imutável). Um contexto montado com um campo mantém o Correlation ID e os demais campos. Um nome fora do RF-02 é recusado com exceção cuja mensagem não traz o nome nem o valor.
- **RF-07: Campos de header.** São extraídos quando o escopo da requisição abre, junto com o Correlation ID, e independem de `trust-inbound` (F3.24).
- **RF-08: Campos do body.** Para um `@RequestBody` cujo tipo é um record, lido por um conversor de mensagem, o starter lê os componentes anotados com `@ContextField` logo depois da desserialização e abre um escopo aninhado com o contexto atual mais esses campos. Ninguém o fecha explicitamente: o fechamento do escopo da requisição o encerra (ADR-0010, F3.4).
  - Só os componentes do próprio record valem: records aninhados, coleções e mapas ficam fora.
  - Tipos aceitos: `String`, `int`, `long` e seus wrappers, `BigInteger`, `UUID` e `enum` (pelo `name()`). `null` conta como ausente (F3.14).
  - `@ContextField` só pode anotar componentes de record.
- **RF-09: Diagnóstico.** Cada valor omitido gera exatamente um evento DEBUG do starter, emitido dentro do escopo, com o nome do campo (ou do componente) e o motivo, nunca o valor. São motivos:
  - valor inválido (pelo motivo do RF-03) e header repetido;
  - tipo não suportado;
  - componente que aponta para um campo de header ou para um nome não declarado;
  - nome repetido no mesmo record, caso em que o campo é omitido.

  Valor ausente e `DROP` não geram diagnóstico. Nenhuma dessas situações falha a requisição.
- **RF-10: Projeção no MDC.** Ao ativar um contexto, o adaptador `mdc` grava cada campo declarado presente e remove os campos declarados ausentes. Ao fechar o escopo, restaura o valor anterior de cada uma dessas chaves. Só altera as chaves dos campos declarados e a do Correlation ID.
- **RF-11: Despacho `ERROR`.** O filtro reabre o escopo com o Correlation ID e todos os campos já protegidos da requisição original, de header e de body, guardados num atributo da requisição. Não há nova extração, nova validação nem novo diagnóstico (F3.19, ADR-0011).
- **RF-12: Validação na inicialização.** Com o starter habilitado numa aplicação web servlet, a inicialização falha, com a propriedade nomeada e nunca com o valor da chave, quando:
  - um nome viola o RF-02;
  - `policy` está ausente ou é desconhecida (a mensagem lista as políticas aceitas, inclusive para `HASH`);
  - `header` está em branco ou não é um token da RFC 9110;
  - `header` é, sem distinguir caixa, `Authorization`, `Proxy-Authorization`, `Cookie`, o header de correlação efetivo, `traceparent`, `tracestate` ou `baggage` (F3.10);
  - o nome de qualquer campo declarado, inclusive `DROP`, coincide, sem distinguir caixa, com a `mdc-key` efetiva, com `traceId`, com `spanId` ou com uma entrada de `management.tracing.baggage.correlation.fields`, lida pelo `Binder` (F3.12);
  - a chave do HMAC é exigida e está ausente, ou está presente e não é Base64 válido ou tem menos de 32 bytes decodificados (F3.17).

  A falha acontece antes da primeira requisição, também com inicialização preguiçosa.
- **RF-13: Chave do HMAC.** `context-aware.security.hmac.key`, em Base64 padrão, resolvida pelo `Environment`. É exigida quando algum campo tem `HMAC` e, se presente, é validada mesmo sem campo `HMAC`. Nunca aparece em log, mensagem de erro ou `toString`.
- **RF-14: Saídas.** Os campos ficam só no contexto de execução e no MDC. Não vão para headers de resposta, tracing, baggage nem chamadas de saída (F3.18). A propagação da feature 2 continua levando só o Correlation ID.
- **RF-15: Starter desligado e ausência de campos.** Com `context-aware.enabled=false` ou fora de web servlet, nada desta spec é registrado ou validado. Sem nenhum campo declarado, o comportamento é o da SPEC-002.
- **RF-16: Exemplo e README.** O `payment-service` ganha `POST /pix/payments` (F3.21, F3.23), e o README documenta a feature (ver Implementation Decisions).

## Requisitos não funcionais

- **RNF-01:** `observability-core` continua sem Spring, SLF4J/MDC ou transporte (ADR-0001). O HMAC usa o `javax.crypto` do JDK, sem dependência nova.
- **RNF-02:** A biblioteca continua agnóstica de domínio (ADR-0006). Pix, documento e conta só aparecem em `samples/`.
- **RNF-03:** Java 25 e Spring Boot 4.1.x (ADR-0007). Nenhuma dependência de runtime nova no starter.
- **RNF-04:** Nenhum log da biblioteca acima de DEBUG por requisição. Nenhum log, exceção ou `toString` contém valor bruto de campo nem a chave do HMAC.
- **RNF-05:** As novas propriedades têm metadata de configuração para a IDE.
- **RNF-06:** Nenhuma afirmação de overhead sem medição.

## Critérios de aceite

No seam 1, um evento "antes do body" é emitido pela aplicação de teste depois do filtro de correlação e antes da leitura do body, e o evento do endpoint é emitido no controller. Uma chave HMAC fictícia de teste é gerada para a suíte. Os códigos HMAC esperados vêm de um valor de referência calculado fora da biblioteca e registrado no teste.

| ID | Critério | Seam | User stories | RF/RNF |
|---|---|---|---|---|
| CA-01 | Dadas as quatro políticas, quando se aplica cada uma a valores válidos pela API do core, então `ALLOW` devolve o valor; `MASK` devolve `***` mais os 4 últimos caracteres para valores com 8 ou mais caracteres e `***` para 7 ou menos (inclusive no limite de 7 e 8); `HMAC` devolve exatamente o código de referência, com 32 caracteres hexadecimais minúsculos; `DROP` não produz valor. O mesmo valor gera o mesmo código com a mesma chave, e códigos diferentes com chaves diferentes | 2 | 9, 10, 11, 12 | RF-04 |
| CA-02 | Dados valores inválidos, quando se aplica a política pela API do core, então: para `ALLOW` e `MASK`, um espaço interno, `@`, 129 caracteres, CR/LF e tabulação são recusados; para `HMAC`, `a b@c.com` e 256 caracteres são aceitos, e 257 caracteres, CR/LF e tabulação são recusados. Cada recusa nomeia o motivo, não produz valor e não contém o valor recebido. Vazio e só espaços contam como ausentes | 2 | 17, 20 | RF-03, RNF-04 |
| CA-03 | Dado o `api` do core, então um `ProtectedValue` não pode ser criado a partir de uma `String` sem aplicar uma política: não há construtor nem fábrica pública que o faça, e o contexto não tem escrita de campo com `String` | 2 | 14, 16 | RF-05 |
| CA-04 | Dado um contexto com Correlation ID, quando se acrescentam campos protegidos e se abrem escopos aninhados pela API do core, então `field` e `fields` devolvem os valores do escopo ativo, o Correlation ID é mantido, o escopo externo volta ao fechar (inclusive com exceção), e `fields()` é imutável. Um nome fora do kebab-case é recusado, e a mensagem não contém o nome nem o valor | 2 | 15 | RF-05, RF-06 |
| CA-05 | Dado um record com componentes anotados de cada tipo aceito (`String`, `int`, `Long`, `BigInteger`, `UUID`, `enum`), um componente `null`, um de tipo não suportado (`BigDecimal`), um record aninhado anotado, dois componentes com o mesmo nome e componentes apontando para um campo de header e para um nome não declarado, quando a extração do core lê o record, então devolve o texto canônico de cada tipo aceito, trata o `null` como ausente, ignora o aninhado e informa cada outra situação com o motivo, sem valor | 2 | 32, 33 | RF-08, RF-09 |
| CA-06 | Dados um campo de header `ALLOW` e `trust-inbound=false`, quando a requisição traz o header, então o evento "antes do body" e o evento do endpoint trazem o campo com o valor recebido, e a leitura pela API do core devolve o mesmo valor | 1 | 3, 5, 34 | RF-07, RF-10 |
| CA-07 | Dados campos de body `ALLOW`, `MASK` e `HMAC`, um componente sem anotação e um campo de header `HMAC`, quando a requisição traz o body e o header, então o evento "antes do body" traz o código de referência do campo de header e nenhum campo do body; o evento do endpoint traz o valor `ALLOW`, a máscara e os códigos de referência; o componente sem anotação não aparece; e nenhum evento capturado contém o valor original dos campos `MASK` e `HMAC` | 1 | 3, 4, 5, 6, 9, 10, 14 | RF-04, RF-05, RF-07, RF-08, RF-10 |
| CA-08 | Dados valores inválidos (um header `ALLOW` com espaço interno, o mesmo header em duas linhas, o mesmo header com dois valores separados por vírgula, um campo de body com 129 caracteres e um com CR/LF), quando a requisição chega, então cada campo é omitido; o starter emite exatamente um evento DEBUG por campo omitido, com o nome do campo, o motivo e o Correlation ID da requisição; nenhum evento contém o valor recebido; e a resposta é a do endpoint. Um header vazio, um componente `null` e um campo `DROP` não geram evento | 1 | 17, 18, 19 | RF-03, RF-09, RNF-04 |
| CA-09 | Dados um `@ContextField` que aponta para um campo de header, um que aponta para um nome não declarado, dois componentes com o mesmo nome e um componente `BigDecimal` anotado, quando a requisição chega, então nenhum deles entra no contexto, cada situação gera exatamente um DEBUG com o nome do componente e o motivo, sem valor, e a requisição termina normalmente | 1 | 7, 32, 33 | RF-01, RF-08, RF-09 |
| CA-10 | Dadas uma requisição com campos de header e de body e, em seguida, outra sem nenhum, num executor de 1 thread, e um valor preexistente no MDC sob a chave de um campo declarado, então a segunda requisição não traz nenhum campo da primeira, e o valor preexistente volta ao MDC depois de cada requisição, inclusive quando o endpoint lança exceção tratada e não tratada | 1 | 29 | RF-08, RF-10 |
| CA-11 | Dadas N requisições concorrentes, sincronizadas por barreira com timeout e sem `sleep`, cada uma com valores distintos de header e de body, então cada evento do endpoint traz exatamente os valores da sua requisição | 1 | 30 | RF-07, RF-08 |
| CA-12 | Dada uma requisição com campos de header e de body cujo endpoint lança exceção não tratada depois de ler o body, servida pelo servidor embarcado, então os eventos da página de erro trazem o Correlation ID e todos os campos protegidos da requisição original, e nenhum novo DEBUG de campo é emitido. Quando a exceção é tratada por um `@ExceptionHandler`, o evento dele traz os campos do body | 1 (servidor embarcado) | 27, 28 | RF-11 |
| CA-13 | Dado um escopo aninhado aberto pela API do core com `ExecutionContext.empty()` dentro do endpoint, então os eventos dentro dele não trazem os campos da requisição, e os eventos depois de fechá-lo voltam a trazê-los | 1 | 31 | RF-10 |
| CA-14 | Dada uma configuração inválida, quando um contexto servlet mínimo inicia, então a inicialização falha e a mensagem nomeia a propriedade: nomes `endToEndId`, `1-campo` e `end_to_end`; `policy` ausente; `policy` `HASH`, com as políticas aceitas na mensagem; `header` em branco e `header` com espaço; `header` `authorization`, `Proxy-Authorization`, `COOKIE`, o header de correlação padrão e um configurado (`X-Fluxo`), `traceparent`, `tracestate` e `baggage`. Também falha com inicialização preguiçosa. Dois campos lendo o mesmo header iniciam | Inicialização | 21, 22, 24 | RF-02, RF-12 |
| CA-15 | Dado um campo cujo nome coincide, sem distinguir caixa, com a `mdc-key` padrão (`correlationid`), com uma `mdc-key` configurada, com `traceid`, com `spanid` ou com uma entrada de `correlation.fields`, inclusive quando a política é `DROP`, quando o contexto inicia, então a inicialização falha nomeando as duas propriedades. Sem o Micrometer Tracing no classpath, a colisão com `correlation.fields` falha igual | Inicialização | 23 | RF-12 |
| CA-16 | Dado um campo `HMAC`, quando a chave está ausente, não é Base64 válido ou tem 31 bytes decodificados, então a inicialização falha nomeando `context-aware.security.hmac.key` e o motivo, sem o valor da chave em nenhuma parte da mensagem ou da causa. Sem campo `HMAC`, uma chave inválida presente também falha, e a ausência de chave inicia. Uma chave de 32 bytes inicia | Inicialização | 25, 26 | RF-12, RF-13, RNF-04 |
| CA-17 | Com `context-aware.enabled=false` (nas grafias do binder) ou numa aplicação que não é web servlet, uma configuração com cada erro dos CAs 14 a 16 não impede a inicialização, e nenhum bean desta spec é registrado. Sem nenhum campo declarado, as suítes das SPECs 001 e 002 passam sem alteração | Inicialização | 35, 36 | RF-15 |
| CA-18 | Dado um campo `end-to-end-id` com `ALLOW` no arquivo de configuração e a variável de ambiente `CONTEXT_AWARE_FIELDS_END_TO_END_ID_POLICY=DROP`, quando a requisição traz o valor, então o campo não aparece em nenhum evento e nenhum outro campo é criado | 1 | 13 | RF-01, RF-02 |
| CA-19 | Dados campos de header e de body e uma chamada de saída pelo `RestClient` do builder auto-configurado, então o destinatário recebe só o header de correlação, e nenhum header da resposta nem da chamada de saída contém valor de campo | 1 | 14 | RF-14 |
| CA-20 | Dado o JAR do starter, quando se lê `META-INF/spring-configuration-metadata.json`, então `context-aware.fields` e `context-aware.security.hmac.key` aparecem com tipo e descrição, além das seis propriedades da SPEC-002 | Artefato do starter | 37 | RNF-05 |
| CA-21 | Dada a suíte de arquitetura, quando ela roda, então o core continua sem Spring, SLF4J ou transporte, não há ciclos, e os novos componentes `extraction` e `security` só são usados pelo `api` | ArchUnit | 40 | RNF-01 |
| CA-22 | Dado o `payment-service` com o formato de log do exemplo e uma chave fictícia, quando se executa o `POST` documentado no README, então a linha do endpoint mostra `channel-id` e `end-to-end-id` em claro, `pix-key` como `***` mais os 4 últimos caracteres e `payer-document` como o código de referência, e nenhuma linha da saída contém o documento nem a chave Pix em claro | Exemplo | 38 | RF-16 |

## Casos de erro

| Situação | Comportamento |
|---|---|
| Campo não declarado, inclusive anotado | Não é extraído, sem diagnóstico se for header não mapeado; DEBUG se for `@ContextField` (RF-09) |
| Valor ausente, vazio ou só com espaços; componente `null` | Campo ausente, sem diagnóstico |
| Valor inválido para a política; header repetido | Campo omitido, um DEBUG com nome e motivo, sem o valor |
| Tipo de componente não suportado; `@ContextField` apontando para campo de header; nome repetido no record | Campo omitido, um DEBUG com o nome do componente e o motivo |
| `DROP` | Campo não extraído, sem diagnóstico |
| Escopo aninhado sem os campos, aberto pela aplicação | Campos removidos do MDC enquanto ele está ativo, restaurados ao fechar |
| Exceção não tratada depois da leitura do body | Página de erro com o Correlation ID e os campos protegidos da requisição original |
| Configuração inválida (nome, política, header, header proibido, colisão no MDC, chave do HMAC) | Falha na inicialização nomeando a propriedade, nunca com o valor da chave |
| Starter desligado ou fora de servlet | Nada desta spec é registrado ou validado |

## Implementation Decisions

**Módulos Gradle:** `observability-core` e `observability-spring-boot-starter` (alterados), `samples/payment-service` (alterado). `samples/account-service` não muda.

**Componentes:**
- `security` (core, **novo**, previsto no §4):
  - `api`: a enumeração `FieldPolicy` (`ALLOW`, `MASK`, `HMAC`, `DROP`), o tipo `ProtectedValue` e o ponto de entrada que valida um valor bruto e aplica uma política, com a chave do HMAC quando houver. O resultado distingue três casos: valor protegido, ausência por `DROP` e recusa com motivo. O ticket decide o nome e a forma desse ponto de entrada.
  - Usa a regra de formato de `correlation.api` (`CorrelationIdFormat`) para `ALLOW` e `MASK`, sem duplicá-la. `correlation` não depende de `security`, então não surge ciclo.
  - A chave do HMAC é recebida em bytes e nunca aparece em `toString`, exceção ou motivo de recusa.
- `extraction` (core, **novo**, previsto no §4):
  - `api`: a anotação `@ContextField` (`@Target(RECORD_COMPONENT)`, retenção em runtime) e a leitura dos componentes anotados de um record: texto canônico por tipo aceito, `null` como ausente e as situações do CA-05 informadas com motivo.
  - Não conhece servlet nem Spring. A inspeção de um tipo de record pode ser feita uma vez e guardada.
- `context` (core, alterado): `field`, `fields` e `withField(nome, ProtectedValue)`, com o nome validado pelo RF-02. Passa a usar `security.api` (ADR-0011).
- `autoconfigure` (starter, alterado): o record de propriedades ganha `fields` (mapa de nome para `header` e `policy`) e `security.hmac.key`. A validação da forma (nome, política, header, header proibido) acontece no bind.
- `integration.webmvc` (starter, alterado):
  - o filtro de correlação extrai os campos de header ao abrir o escopo da requisição e emite os DEBUGs depois da projeção no MDC, como já faz com o diagnóstico do Correlation ID;
  - um `RequestBodyAdvice` lê os campos do body no `afterBodyRead`, abre o escopo aninhado do RF-08 e atualiza o atributo da requisição usado no despacho `ERROR`;
  - o filtro reabre o escopo com esse atributo no despacho `ERROR`.
- `mdc` (starter, alterado):
  - a projeção passa a cobrir os campos declarados (RF-10);
  - a verificação de colisão do F3.12 fica com a auto-configuração do MDC, ao lado da do RF-11 da SPEC-002, e lê `correlation.fields` pelo `Binder`;
  - as verificações que dependem de outras propriedades (colisões e chave do HMAC) falham num bean que não é preguiçoso, como no ticket 11 da feature 2.
- `propagation` (core) continua fora: nasce na SPEC-004.

**Propriedades** (prefixo `context-aware.*`):

| Propriedade | Padrão | Origem |
|---|---|---|
| `context-aware.fields.<nome>.policy` | — (obrigatória) | F3.3, F3.20 |
| `context-aware.fields.<nome>.header` | — (sem header, o campo é de body) | F3.3, F3.15 |
| `context-aware.security.hmac.key` | — (exigida com algum campo `HMAC`) | §9 decisão 7, F3.17 |

As seis propriedades da SPEC-002 não mudam.

**Exemplo** (`payment-service`, F3.21, F3.23):
- `POST /pix/payments`, que inicia um pagamento fictício com o record `PixPaymentRequest(endToEndId, payerDocument, pixKey, amount)`:
  - `end-to-end-id`: `ALLOW`;
  - `payer-document`: `HMAC`;
  - `pix-key`: `MASK`, com uma chave aleatória no formato UUID no exemplo;
  - `amount`: sem anotação.
- O header `X-Channel-Id` alimenta `channel-id`, com `ALLOW`.
- Os campos são declarados em `application.properties`, e o formato de log ganha as quatro chaves.
- A chave do HMAC vem de uma variável de ambiente nas instruções do README, gerada com `openssl rand -base64 32`, nunca no arquivo. Sem a variável, o exemplo não sobe, e o README mostra a mensagem real.
- O `GET` existente e o `account-service` não mudam.

**Documentação:**
- **README:** o registro de campos e as duas fontes, as quatro políticas com exemplos de saída e a chave do HMAC (Base64, 32 bytes, `openssl`). Também precisa cobrir:
  - a correlação entre campos e serviços com a mesma chave;
  - o `DROP` por variável de ambiente, com o nome em kebab-case;
  - os campos de header como valores declarados pelo cliente;
  - a ausência dos campos do body antes da leitura do body;
  - as falhas de inicialização;
  - o alerta para não anotar segredos com `@ContextField`;
  - as limitações: variável de caminho, query string, records aninhados, coleções, formulário e multipart, e valores fora de `[A-Za-z0-9._-]` com `ALLOW` e `MASK`, para os quais a política adequada é `HMAC`.
- **`docs/architecture.md`:**
  - §4: `security` expõe `ProtectedValue`, e `extraction` expõe `@ContextField` e a leitura de records;
  - §5: o fluxo da feature 3;
  - §9: decisão 2 (prefixo encerrado pela F3.11) e decisão 7 (Base64 da F3.17).
- **`GLOSSARY.md`:** "Campo de contexto" e "Valor protegido", se a revisão confirmar que os termos são novos.
- **ADRs:** ADR-0011 e o acréscimo ao ADR-0004, propostos com esta spec e aceitos em 2026-12-11.

## Testing Decisions

- **Bom teste:** verifica o que sai pela fronteira: o valor devolvido pela API do core, os eventos de log capturados e o que a aplicação de teste lê do contexto. Não inspeciona o advice, o filtro nem o adaptador `mdc`. `MDC.get` direto não é usado (`CODING_STANDARDS.md` §6). Os valores esperados de `MASK` e `HMAC` são literais de referência, nunca recalculados pela mesma regra no teste.
- **Seam 2 (`api` do core, unitário, sem Spring):** CAs 01 a 05, como `ExecutionContextTest`. O código HMAC de referência é calculado fora da biblioteca (por exemplo, com `openssl dgst -sha256 -hmac`) e registrado como literal.
- **Seam 1 (suíte de componente do starter):** CAs 06 a 13, 18 e 19.
  - A aplicação de teste ganha um endpoint `POST` com um record anotado e um ponto que emite o evento "antes do body", depois do filtro de correlação e antes da leitura do body.
  - O CA-12 usa o servidor embarcado, como `CorrelationIdEmbeddedServerComponentTest`.
  - O CA-11 usa barreira com timeout, como `ConcurrencyBarrierConfiguration`.
  - O CA-18 acrescenta ao ambiente uma fonte de variáveis de ambiente (`SystemEnvironmentPropertySource`).
  - O CA-19 reaproveita o destinatário do `OutboundReceiverConfiguration`.
- **Inicialização:** CAs 14 a 17, com `WebApplicationContextRunner`, `ApplicationContextRunner` e `FilteredClassLoader`, como `StarterStartupComponentTest` e `MdcKeyCollisionStartupComponentTest`.
- **Artefato:** `ConfigurationMetadataTest` passa a esperar as novas propriedades (CA-20).
- **ArchUnit:** as regras de `ComponentBoundariesTest` e `CoreIndependenceTest` cobrem os novos componentes sem regra nova (CA-21). A revisão prova a cobertura com uma mutação, como na feature 2.
- **Exemplo:** `PaymentServiceComponentTest` ganha o CA-22, com a chave fictícia passada como propriedade do teste.
- **Prior art:** `CorrelationIdComponentTest`, `CorrelationIsolationComponentTest`, `CorrelationIdEmbeddedServerComponentTest`, `RestClientPropagationComponentTest`, `StarterStartupComponentTest`, `MdcKeyCollisionStartupComponentTest`, `ExecutionContextTest` e `CapturedLogs`.

## Dependências

- **SPEC-001 e SPEC-002 concluídas:** o filtro de correlação, o despacho `ERROR`, a API do core, a regra de formato (`CorrelationIdFormat`), a projeção no MDC e a verificação de `correlation.fields`.
- **Core:** nenhuma dependência nova. `javax.crypto` e `java.lang.reflect` (records) são do JDK.
- **Starter:** nenhuma dependência de runtime nova. O `RequestBodyAdvice` vem do `spring-webmvc`, que já é `compileOnly`.
- **Exemplo:** nenhuma dependência nova.

## Out of Scope

- Propagação dos campos de negócio, o componente `propagation`, a allowlist por destino e a reavaliação do ADR-0008: SPEC-004.
- Variável de caminho, query string, formulário e multipart.
- Records aninhados, coleções, mapas, `BigDecimal`, datas e conversão por `toString()`.
- Classes comuns como body (só records).
- Máscara configurável por campo, prefixo das chaves no MDC, confiança por campo e lista configurável de headers proibidos.
- Campos em headers de resposta, tags ou *key values* do tracing e baggage.
- Enriquecimento em métodos internos e SpEL (feature 4), SPI `ContextExtractor`.
- Escrita de campos pela aplicação fora da extração do starter, como API documentada. O `withField` é público por necessidade, mas exige um `ProtectedValue`.
- Rotação da chave do HMAC (limitação declarada na decisão 7 do §9).
- Propagação entre threads (feature 5), WebFlux e Kafka.
- Benchmarks.

## Questões abertas

Nenhuma.

## Further Notes

- Pelo F3.4, as linhas de log anteriores à leitura do body (filtros, segurança e o próprio Spring antes do controller) saem sem os campos do body. É o comportamento esperado, verificado no CA-07.
- O Spring Boot converte `policy` sem distinguir caixa (`allow` vale `ALLOW`). O relatório de falha de bind do Boot lista os valores aceitos de uma enumeração; o ticket confirma se essa mensagem já atende ao RF-12 ou se é preciso uma validação própria.
- Verificado no Boot 4.1.3 (2026-12-10): com a chave `end-to-end-id` no arquivo, a variável `CONTEXT_AWARE_FIELDS_END_TO_END_ID_POLICY` sobrepõe a política, e a forma `CONTEXT_AWARE_FIELDS_ENDTOENDID_POLICY` não. O README e o CA-18 usam a forma com `_` no lugar de cada `-`.
