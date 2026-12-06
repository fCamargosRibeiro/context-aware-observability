Approved: 2026-12-06
Status: done

# SPEC-001: Correlation ID de ponta a ponta, com escopo de contexto seguro

- **ID:** SPEC-001
- **Feature:** 1 (`docs/architecture.md` §8)
- **Status da spec:** CONCLUÍDA em 2026-12-06: os 7 tickets foram implementados, revisados e aceitos, e a revisão final (`review-final.md`) confirmou os 26 CAs e os RF/RNF. Em 2026-12-06, o mantenedor reaprovou o RF-12, o CA-20 e a tabela de casos de erro após a revisão do ticket 05, e reescreveu o CA-16 após a revisão do ticket 06 (o `spanId` do endpoint pode ser de um span filho, como o do Spring Security). A versão anterior, com os ajustes de RF-04, RF-06, CA-03 e CA-06, foi aprovada em 2026-12-05.
- **ADRs relacionados:** ADR-0001, ADR-0002, ADR-0005, ADR-0006, ADR-0007, ADR-0010
- **Decisões de base:** `docs/architecture.md` §9 (itens 1 a 6)

> `ready-for-agent` **não** autoriza implementação. É preciso a linha `Approved: <data>` escrita pelo mantenedor no topo deste arquivo (regra 1 do `AGENTS.md`).

## Problem Statement

Quem opera um serviço Spring Boot não consegue juntar, nos logs, as linhas que pertencem ao mesmo fluxo lógico, nem dentro do serviço nem entre serviços. Hoje cada equipe resolve isso com um filtro próprio que grava um UUID no MDC. Esse filtro costuma ter três problemas:

- aceita qualquer valor que chegue no header, o que abre espaço para injeção em log e falsificação de rastreabilidade;
- chama `MDC.clear()` e apaga o `traceId` e o `spanId` do Micrometer;
- vaza o ID de uma requisição para a próxima quando a thread do pool é reaproveitada.

O desenvolvedor quer adicionar uma dependência e ter tudo isso resolvido, sem escrever código.

## Solution

O starter atribui um Correlation ID ao processamento síncrono de cada requisição Spring MVC. Por padrão, gera um UUID v4 mesmo quando o cliente envia um ID válido. Um serviço que recebe tráfego de origem confiável pode habilitar `context-aware.correlation.trust-inbound=true` para preservar um ID válido.

O contexto de execução é a fonte do ID. Enquanto o filtro atende a requisição, o starter projeta o ID no MDC dos eventos de log. A aplicação escolhe o formato de saída que exibe esse campo. Por padrão, o cliente recebe o mesmo ID no header da resposta, inclusive em erros. Os eventos registrados enquanto o contêiner encaminha a requisição para a página de erro trazem o mesmo ID. Ao sair do filtro, o starter restaura o contexto e o valor anterior da chave no MDC, inclusive após exceção.

## User Stories

1. Como desenvolvedor de um serviço, quero adicionar só a dependência do starter, para ter o Correlation ID nos eventos de log sem escrever código.
2. Como desenvolvedor, quero que um Correlation ID seja gerado quando a requisição não trouxer nenhum, para que toda linha de log de uma requisição seja correlacionável.
3. Como desenvolvedor, quero que um Correlation ID válido recebido seja mantido, para que o mesmo fluxo tenha o mesmo ID em todos os serviços.
4. Como operador, quero filtrar os logs por `correlationId` e ver todas as linhas de uma requisição, para diagnosticar um incidente.
5. Como cliente que chama o serviço, quero receber o Correlation ID no header da resposta, para citá-lo ao abrir um chamado.
6. Como cliente, quero receber o Correlation ID também em respostas de erro (4xx e 5xx), porque é nelas que mais preciso dele.
7. Como cliente, quero receber o Correlation ID também quando a requisição for rejeitada pela camada de segurança (401/403), para rastrear a rejeição.
8. Como equipe de segurança, quero que um ID recebido com formato inválido seja descartado e substituído, para que o header não sirva de vetor de injeção em log.
9. Como equipe de segurança, quero que um ID recebido com caractere de controle ou quebra de linha seja descartado, para impedir a falsificação de linhas de log.
10. Como equipe de segurança, quero que um ID recebido com mais de 128 caracteres seja descartado, para limitar o tamanho do que entra nos logs.
11. Como equipe de segurança, quero que o valor de um ID rejeitado nunca apareça em log, para que a mensagem de diagnóstico não reabra o vetor de injeção.
12. Como responsável por um serviço de borda, quero que a confiança em IDs externos venha desligada, para que todo fluxo que entra na minha rede comece com um ID gerado por mim.
13. Como operador, quero saber por que um ID recebido foi rejeitado, ativando DEBUG, sem que um cliente com problema inunde os logs em produção.
14. Como operador, quero que a linha de diagnóstico da rejeição já saia com o novo Correlation ID, para correlacioná-la com o resto da requisição.
15. Como desenvolvedor, quero que um header vazio seja tratado como ausente, para não gerar ruído de diagnóstico por algo inofensivo.
16. Como equipe de segurança, quero que um header de correlação repetido na mesma requisição seja tratado como inválido, para que a biblioteca não escolha arbitrariamente entre valores.
17. Como desenvolvedor, quero trocar o nome do header de correlação, para me adequar a um padrão que já existe na empresa.
18. Como desenvolvedor, quero trocar o nome da chave do Correlation ID nos logs, para não quebrar dashboards e alertas que já usam outro nome.
19. Como desenvolvedor, quero desligar a devolução do Correlation ID na resposta, se a minha política exigir.
20. Como desenvolvedor, quero que, se a minha aplicação gravar o mesmo header na resposta, o meu valor prevaleça, para que a biblioteca não altere o comportamento que já existe.
21. Como desenvolvedor, quero desligar a biblioteca inteira por configuração, e que a aplicação se comporte exatamente como sem o starter, para isolar problemas.
22. Como operador, quero que o Correlation ID de uma requisição nunca apareça nos logs da requisição seguinte atendida pela mesma thread, para não misturar fluxos.
23. Como operador, quero que requisições concorrentes tenham cada uma o seu Correlation ID em cada linha de log, para que a correlação seja confiável sob carga.
24. Como operador que usa Micrometer Tracing, quero que `traceId` e `spanId` continuem nos logs com a biblioteca ativa, para não perder o tracing que já tenho.
25. Como operador que usa Micrometer Tracing, quero que o starter resolva o Correlation ID a partir do header confiável ou da geração de UUID e preserve os identificadores do span ativo, para que cada identificador mantenha a sua função.
26. Como desenvolvedor, quero que o contexto anterior seja restaurado quando a requisição termina com exceção, para que o erro não deixe resíduo.
27. Como desenvolvedor de bibliotecas internas, quero abrir um escopo de contexto aninhado pelo `api` do core e ter o contexto externo restaurado ao fechá-lo, para enriquecer trechos de processamento com segurança.
28. Como desenvolvedor, quero ler o Correlation ID atual pelo `api` do core, sem depender do MDC, para usá-lo no meu código.
29. Como desenvolvedor, quero que o core funcione sem Spring e sem SLF4J, para usá-lo fora de uma aplicação Spring no futuro.
30. Como desenvolvedor de uma aplicação web servlet com o starter habilitado, quero que a inicialização falhe e a mensagem identifique a propriedade pelo nome completo quando eu configurar um nome de header HTTP ou uma chave do MDC que viole as regras do RF-12, para que eu possa corrigir a configuração antes da primeira requisição.
31. Como desenvolvedor, quero autocomplete e documentação das propriedades `context-aware.*` na IDE, para configurar sem ler o código.
32. Como avaliador da POC, quero um serviço de exemplo (`payment-service`) com dados fictícios, para ver o Correlation ID nos logs e no header de resposta.
33. Como mantenedor, quero que a separação entre componentes seja verificada automaticamente, para que as fronteiras não se degradem com o tempo.

## Requisitos funcionais

- **RF-01:** Abrir um escopo de contexto para o processamento síncrono da requisição servlet e fechá-lo ao sair da cadeia, inclusive com exceção.
- **RF-02:** Ler um único header configurável (padrão `X-Correlation-Id`). Com `trust-inbound=false` (padrão), ignorar a entrada e gerar um UUID v4 canônico minúsculo sem diagnóstico. Com `true`, aplicar RF-03 a RF-06. Toda geração usa o mesmo formato UUID v4.
- **RF-03:** Com a confiança ligada, gerar o ID sem diagnóstico quando o header estiver ausente ou tiver um único valor vazio ou composto apenas por espaços ASCII (U+0020).
- **RF-04:** Verificar a quantidade de valores antes de examinar seu conteúdo. Com a confiança ligada, rejeitar dois ou mais valores, inclusive iguais ou vazios. Um valor único com vírgula conta como dois ou mais valores, porque um intermediário pode juntar linhas repetidas do header numa só, separada por vírgula (RFC 9110 §5.3).
- **RF-05:** Com a confiança ligada, a rejeição por repetição, formato, tamanho ou caractere de controle gera um novo ID. Depois de projetá-lo no MDC, emitir um único evento DEBUG com o motivo da rejeição, sem incluir o valor recebido.
- **RF-06:** Aceitar o valor único entregue pelo Servlet quando corresponder integralmente a `[A-Za-z0-9._-]{1,128}`. Preservar a grafia exata. Espaços nas extremidades do valor recebido pelo resolver, espaços internos, tabulações e quebras de linha invalidam o valor. Espaços e tabulações nas extremidades do header são removidos pela camada HTTP antes de o valor chegar ao Servlet (RFC 9110, verificado no Tomcat embarcado em 2026-12-04) e não fazem parte do valor entregue.

- **RF-07:** Durante o processamento síncrono da requisição, o starter projeta o Correlation ID do escopo ativo na chave configurada do MDC (padrão `correlationId`). Se a aplicação abrir um escopo aninhado pela API pública do core na mesma thread, os eventos passam a usar o ID desse escopo. Ao fechar cada escopo, inclusive após exceção, o starter restaura o valor anterior da chave ou a remove se antes estava ausente. Só a chave configurada é alterada. O adaptador nunca chama `MDC.clear()` (ADR-0001).
- **RF-08:** Com `return-in-response` ligado (padrão), gravar o Correlation ID no header de resposta de mesmo nome **antes** de seguir pela cadeia de filtros. Se a aplicação gravar o mesmo header depois, prevalece o valor dela.
- **RF-09:** Expor no `api` do core uma forma de obter o contexto de execução atual, e nele o Correlation ID, sem depender do MDC.
- **RF-10:** Expor no `api` do core a abertura de um escopo de contexto (`AutoCloseable`) que, ao fechar, restaura o contexto anterior, inclusive em escopos aninhados e com exceção.
- **RF-11:** Com `context-aware.enabled=false`, não registrar nenhum bean da biblioteca.
- **RF-12:** Em aplicação web servlet com o starter habilitado, usar os padrões para propriedades omitidas. Quando fornecido, `context-aware.correlation.header` deve ser um nome de header HTTP válido (token da RFC 9110 §5.6.2). A chave `context-aware.correlation.mdc-key` não pode estar em branco, conter espaços em branco nas extremidades ou caracteres de controle em qualquer posição, nem ser exatamente `traceId` ou `spanId`. Se uma dessas regras for violada, a inicialização falha com uma mensagem que identifica a propriedade pelo nome completo. Com `context-aware.enabled=false` ou fora de uma aplicação web servlet, o starter não registra beans nem valida essas propriedades.
- **RF-13:** Fornecer o serviço de exemplo `samples/payment-service`, com um endpoint fictício que registra logs, e mostrar o uso no README.

## Requisitos não funcionais

- **RNF-01:** `observability-core` não depende de Spring, de SLF4J/MDC nem de transporte (ADR-0001, `docs/architecture.md` §9.6).
- **RNF-02:** A biblioteca não conhece nenhuma chave de domínio. Pix só aparece em `samples/` (ADR-0006).
- **RNF-03:** Java 25 e Spring Boot 4.1.x (ADR-0007), Gradle Kotlin DSL com Wrapper.
- **RNF-04:** O armazenamento do contexto é desenhado para poder ser registrado depois como `ThreadLocalAccessor` do Micrometer Context Propagation, sem `InheritableThreadLocal`. O registro em si fica fora do escopo.
- **RNF-05:** Nenhuma afirmação de overhead sem medição. Benchmarks ficam fora do escopo.
- **RNF-06:** Nenhum log em nível acima de DEBUG por requisição, emitido pela própria biblioteca.
- **RNF-07:** As propriedades têm metadata de configuração para a IDE.

## Critérios de aceitação

Na borda HTTP (seam 1), o `ListAppender` captura o contexto de cada evento no momento da emissão. A captura abrange toda a janela do cenário, inclusive os eventos de verificação emitidos após a saída do filtro nos CAs 14 e 16. O CA-24 verifica a linha formatada que o operador lê no exemplo.

| CA | Cenário (Given / When / Then) | Seam | Histórias | RF/RNF |
|---|---|---|---|---|
| CA-01 | Dada a configuração padrão e uma requisição sem header de correlação, quando o endpoint lê o ID atual pela API pública do core e registra seus eventos, então o valor lido é um UUID v4 canônico minúsculo, cada evento traz esse ID na chave `correlationId` e a resposta traz o mesmo ID em `X-Correlation-Id` | 1 | 1, 2, 4, 5, 28 | RF-01, RF-02, RF-07, RF-08, RF-09 |
| CA-02 | Dado um `X-Correlation-Id` válido (`abc-123.X_9`) e `trust-inbound=true`, quando a requisição é processada, então os logs e a resposta usam exatamente `abc-123.X_9` | 1 | 3 | RF-02, RF-06 |
| CA-03 | Dados `trust-inbound=true` e um valor inválido (formato, inclusive ` AbC-9 ` no seam 2 e um espaço interno no seam 1, tamanho de 129 caracteres ou controle, incluindo tabulação e CR/LF), quando `CorrelationIdResolver` recebe o valor no seam 2, então retorna um UUID novo e o motivo da rejeição. Quando o MockMvc entrega o valor ao starter no seam 1, então a resposta e os eventos usam o mesmo UUID novo. Para cada rejeição, o starter emite exatamente um diagnóstico, em DEBUG, com o motivo e o novo `correlationId`. O valor rejeitado fica ausente dos eventos do starter | 1 e 2 | 8, 9, 10, 11, 13, 14 | RF-02, RF-05, RF-06, RNF-06 |
| CA-04 | Dados confiança ligada e um valor válido de 128 caracteres, quando `CorrelationIdResolver` recebe esse único valor, então retorna o resultado de aceitação e o ID exatamente como recebido | 2 | 3, 10 | RF-02, RF-06 |
| CA-05 | Dados `trust-inbound=true` e um único valor vazio ou só com espaços ASCII, quando a requisição é processada, então um UUID é gerado e nenhuma linha DEBUG de rejeição é emitida | 1 | 15 | RF-03 |
| CA-06 | Dados `trust-inbound=true` e dois valores no header, quando chegam valores distintos, iguais ou ambos vazios, em linhas separadas ou numa única linha separada por vírgula, então a resposta traz um UUID novo e há um único DEBUG por requisição com o motivo de repetição e o novo ID, sem incluir os valores recebidos | 1 | 16 | RF-04, RF-05, RNF-06 |
| CA-07 | Dada a propriedade `trust-inbound` omitida ou explicitamente `false`, quando chega um header válido, inválido ou repetido, então a resposta traz um UUID novo, os eventos usam esse ID e o starter não emite diagnóstico | 1 | 12 | RF-02, RF-05 |
| CA-08 | Dado um contexto externo aberto pela API do core e um controller que registra o ID da requisição e lança exceção, quando o MockMvc executa a chamada, então o caso tratado por `@ControllerAdvice` devolve o 4xx com o ID registrado no header de correlação, e o caso sem tratamento propaga a exceção. Tanto após o retorno quanto após capturar a exceção, a leitura pela API do core na mesma thread devolve o contexto externo original | 1 | 6, 26, 28 | RF-01, RF-08, RF-09, RF-10 |
| CA-09 | Dada a cadeia real do Spring Security, quando ela rejeita uma chamada sem autenticação ou com permissão insuficiente, então o cliente recebe respectivamente 401 ou 403, com o header de correlação em ambos os casos | 1 | 7 | RF-08 |
| CA-10 | Dado `return-in-response=false`, quando a requisição é processada, então a resposta não traz o header e os logs continuam com o `correlationId` | 1 | 19 | RF-08 |
| CA-11 | Dados `trust-inbound=true` e o ID de entrada `id-entrada`, quando o controller lê `X-Correlation-Id` da resposta ao entrar e em seguida o substitui por `app-value`, então o valor observado na entrada é `id-entrada` e o cliente recebe um único `X-Correlation-Id` com `app-value` | 1 | 20 | RF-02, RF-08 |
| CA-12 | Dados `trust-inbound=true`, `header=X-Trace-Ref` e `mdc-key=correlation_id`, quando chega uma requisição com `X-Trace-Ref` válido, então os logs usam a chave `correlation_id`, a resposta traz em `X-Trace-Ref` o valor válido recebido nesse header e um `X-Correlation-Id` recebido é ignorado | 1 | 17, 18 | RF-02, RF-07 |
| CA-13 | Dadas a mesma aplicação sem o starter e com `context-aware.enabled=false`, quando ambas atendem a mesma chamada, então as respostas e os eventos são equivalentes quanto à correlação. No endpoint sem instrumentação própria, o header e a chave estão ausentes. Quando a aplicação define seu próprio `X-Correlation-Id` e registra `correlationId` no evento, cada valor coincide com o da execução de referência | 1 | 21 | RF-11 |
| CA-14 | Dados `trust-inbound=true` e um executor de uma thread, quando A chega com `id-a` e B sem header, então os eventos de A usam `id-a`, os de B usam o UUID devolvido a B e um evento fora de cada requisição fica sem a chave. Dado um valor anterior `correlationId=externo`, quando a cadeia termina normalmente ou por exceção, então o evento dentro do filtro usa o ID da requisição e o seguinte, na mesma thread e fora do filtro, volta a usar `externo` | 1 | 22, 26 | RF-01, RF-07 |
| CA-15 | Dados `trust-inbound=true` e N requisições concorrentes, cada uma com um ID distinto, sincronizadas por latch/barreira e com timeout, quando todas terminam, então cada linha de log tem o ID da própria requisição | 1 | 23 | RF-01 |
| CA-16 | Dados Micrometer Tracing ativo, `trust-inbound=true` e o header `X-Correlation-Id: fluxo-A`, quando a requisição atravessa o filtro, então o evento do endpoint contém `correlationId=fluxo-A` e o mesmo `traceId` observado no span HTTP antes da entrada no filtro. Ao sair do filtro, um segundo evento ainda sob o mesmo span contém o mesmo `traceId` e o mesmo `spanId` observados antes da entrada | 1 | 3, 24, 25 | RF-02, RF-06, RF-07 |
| CA-17 | Dado um escopo externo com ID `A`, quando a aplicação abre pela API pública do core um escopo aninhado com ID `B` e o fecha, então as leituras do contexto atual no core, antes da abertura, dentro do escopo aninhado e após seu fechamento, retornam `A → B → A`. Ao fechar o escopo externo, o core restaura o contexto anterior a `A`. Na borda HTTP, com `trust-inbound=true` e `X-Correlation-Id: A`, o endpoint emite um evento em cada um dos mesmos três momentos. O `ListAppender` captura `correlationId` na sequência `A → B → A` | 1 e 2 | 27, 28 | RF-07, RF-09, RF-10 |
| CA-18 | Dado um escopo aberto, quando o código dentro dele lança exceção (com try-with-resources), então o contexto anterior é restaurado | 2 | 26 | RF-10 |
| CA-19 | Dado um escopo com um Correlation ID, quando o contexto atual é lido pelo `api` do core, então o ID é retornado. Fora de qualquer escopo, nenhum ID é retornado | 2 | 28 | RF-09 |
| CA-20 | Dado um contexto servlet mínimo com o starter habilitado, quando se fornece um dos valores inválidos de `header` ou `mdc-key` da tabela de casos de erro abaixo, então a inicialização falha e a mensagem identifica a propriedade pelo nome completo. Quando as propriedades são omitidas, o contexto inicia com o header `X-Correlation-Id` e a chave `correlationId`. Com `context-aware.enabled=false`, o contexto inicia sem beans do starter, tanto com as propriedades omitidas quanto com cada valor inválido. Um contexto não web também inicia sem beans do starter com cada valor inválido | Inicialização | 21, 24, 30 | RF-07, RF-11, RF-12 |
| CA-21 | Dada a suíte de arquitetura, quando ela roda, então o core não depende de `org.springframework..`, de `org.slf4j..` nem de APIs de transporte (incluindo `jakarta.servlet..` e `java.net.http..`), não há ciclos entre componentes e as classes internas de cada componente só são acessadas pelo próprio componente | ArchUnit | 29, 33 | RNF-01 |
| CA-22 | Dado o servidor embarcado e um endpoint que registra um evento e lança uma exceção não tratada, quando o cliente HTTP faz a chamada, então recebe a resposta final 500 com o mesmo ID registrado no evento | 1 (servidor embarcado) | 6 | RF-01, RF-07, RF-08 |
| CA-23 | Dado o JAR do starter, quando se lê `META-INF/spring-configuration-metadata.json`, então as cinco propriedades da tabela de configuração têm nome, tipo, descrição e valor padrão correspondentes ao contrato | Artefato do starter | 31 | RNF-07 |
| CA-24 | Dado o `payment-service` com o formato de log do exemplo, quando se executa a chamada documentada no README, então a linha emitida pelo endpoint mostra o mesmo Correlation ID recebido no header da resposta | Exemplo | 4, 32 | RF-07, RF-08, RF-13 |
| CA-25 | Dado o servidor embarcado e um endpoint que registra um evento e lança uma exceção não tratada, quando o contêiner encaminha a requisição para a página de erro, então os eventos registrados nesse encaminhamento trazem o mesmo `correlationId` do evento do endpoint e do header da resposta 500, com `trust-inbound` desligado e ligado | 1 (servidor embarcado) | 6 | RF-01, RF-07, RF-08 |
| CA-26 | Dado um escopo `A` com `B` aninhado e `C` aninhado em `B`: quando `B` é fechado duas vezes, o segundo fechamento não altera o contexto atual. Quando `B` é fechado com `C` aberto, o contexto atual volta a `A` e o fechamento posterior de `C` não o altera. Quando um escopo é fechado em uma thread diferente da que o abriu, o fechamento lança `IllegalStateException` e não altera o contexto de nenhuma das threads | 2 | 26, 28 | RF-10 |

## Casos de erro

| Situação | Comportamento |
|---|---|
| Confiança desligada, qualquer entrada | Gera UUID sem diagnóstico |
| Confiança ligada, ID recebido inválido (formato, tamanho, controle, CR/LF, repetido) | Gera UUID, DEBUG com o motivo, sem o valor |
| Um único valor vazio ou só com espaços ASCII | Tratado como ausente, sem log |
| Exceção na aplicação | Escopo e MDC restaurados; header de resposta presente; a semântica HTTP da aplicação é preservada |
| `header` vazio, só com espaços ou fora da sintaxe de token HTTP (por exemplo, espaço inicial ou interno, dois-pontos ou CR/LF) | Em aplicação servlet com o starter habilitado, a inicialização falha e a mensagem identifica `context-aware.correlation.header` |
| `mdc-key` vazia, só com espaços, com espaço em branco no início ou no fim, com caractere de controle em qualquer posição ou igual a `traceId` ou `spanId` (comparação sensível a maiúsculas e minúsculas) | Em aplicação servlet com o starter habilitado, a inicialização falha e a mensagem identifica `context-aware.correlation.mdc-key` |
| Qualquer configuração inválida de `header` ou `mdc-key` acima, com o starter desabilitado ou fora de uma aplicação web servlet | A aplicação inicia sem beans do starter e sem validar essas propriedades |
| Resposta já enviada (committed) antes do fim da cadeia | Sem efeito: o header já foi gravado antes da cadeia |

## Implementation Decisions

**Módulos Gradle** (`docs/architecture.md` §3):
- `observability-core`;
- `observability-spring-boot-starter`;
- `samples/payment-service`.

Valem também:
- groupId `io.github.fcamargosribeiro` e versão `0.1.0-SNAPSHOT`;
- pacote base `io.github.fcamargosribeiro.observability`;
- nenhum outro módulo é criado.

**Componentes criados nesta feature** (só os da feature 1 no §4):
- `context` (core), com `api` `ExecutionContext` e `ContextScope`:
  - o contexto de execução é imutável;
  - abrir um escopo com um novo contexto devolve um `ContextScope`, e fechá-lo restaura o anterior;
  - fechar um escopo de novo não tem efeito; fechar um escopo com escopos internos ainda abertos encerra também esses internos e restaura o contexto anterior a ele; fechar em outra thread lança `IllegalStateException` sem alterar contexto (CA-26);
  - o contexto atual pode ser consultado a qualquer momento e fica vazio fora de escopo;
  - o armazenamento é por thread, sem herança entre threads, e fica pronto para virar `ThreadLocalAccessor` (RNF-04).
- `correlation` (core), com `api` `CorrelationIdResolver`:
  - recebe os valores do header de entrada (zero, um ou vários) e a configuração de confiança;
  - devolve o Correlation ID resolvido e o resultado (aceito, gerado por ausência, gerado por rejeição com motivo, gerado por desconfiança);
  - o adaptador usa o resultado para decidir o log DEBUG;
  - não conhece HTTP nem MDC.
- `mdc` (starter, interno): acompanha o escopo ativo durante a requisição, inclusive quando a aplicação abre e fecha escopos aninhados pela API do core. Projeta o ID no MDC e restaura a chave conforme RF-07.
- `integration.webmvc` (starter, interno):
  - filtro de entrada que roda uma vez por requisição e não roda de novo no async dispatch;
  - também atende o encaminhamento do contêiner para a página de erro, reaproveitando o ID já resolvido na requisição, sem resolver de novo (CA-25);
  - registrar o filtro servlet em `Ordered.HIGHEST_PRECEDENCE + 2`. Com as ordens padrão do Boot 4.1.3, a observação HTTP abre o span antes da correlação e o Spring Security executa depois. Se a aplicação personalizar a ordem desses filtros, ela deve preservar essa relação para obter o mesmo comportamento.
  - sequência: resolve o ID, abre o escopo, projeta no MDC, grava o header de resposta, segue pela cadeia e fecha tudo no `finally`.
  - o `RequestBodyAdvice` **não** entra nesta feature; ele é da feature 3.
- `autoconfigure` (starter): propriedades e beans.
  - A auto-configuração só vale para aplicações web servlet.
  - Desliga-se por inteiro com `context-aware.enabled=false`.

**Propriedades** (prefixo `context-aware.*`, §9.1):

| Propriedade | Padrão | Origem |
|---|---|---|
| `context-aware.enabled` | `true` | — |
| `context-aware.correlation.header` | `X-Correlation-Id` | §9.3 |
| `context-aware.correlation.mdc-key` | `correlationId` | §9.2 |
| `context-aware.correlation.return-in-response` | `true` | §9.5 |
| `context-aware.correlation.trust-inbound` | `false` | RF-02, política do ADR-0005 |

O formato aceito (`[A-Za-z0-9._-]{1,128}`) é fixo nesta feature, não configurável.

**Exemplo e documentação**

O `samples/payment-service` expõe um endpoint com dados fictícios e configura a saída de log para exibir `correlationId`. O README mostra a chamada, o header de resposta e a linha formatada com o mesmo ID. Mostra também o comportamento de borda com a configuração padrão e a preservação de um ID válido em serviço interno com `trust-inbound=true`.

Documentar instalação, propriedades e limitação ao processamento síncrono. Atualizar `docs/architecture.md` §4 se algum pacote divergir da tabela.

## Testing Decisions

- **Bom teste:** verifica o comportamento visível pela fronteira:
  - no seam 1, o status, os headers observados na cadeia e na resposta final, os eventos capturados e, nos CAs 01 e 08, o contexto lido pela API pública do core;
  - no seam 2, o retorno do `api` do core.

  Detalhes internos não são verificados. `MDC.get` direto não é usado, porque o adaptador `mdc` é verificado pelo log (`CODING_STANDARDS.md` §6).
- **Seam 1 (borda HTTP):** suíte de componente do starter (`src/test-component/`). Uma aplicação de teste mínima com a auto-configuração real e um controller que registra log, exercitada pelo `MockMvc`. Para os CAs 22 e 25, a mesma suíte usa um cliente HTTP contra servidor embarcado e observa o 500 entregue pelo contêiner e os eventos do encaminhamento para a página de erro.
  - No CA-14, o executor de uma thread emite um evento logo após cada chamada, inclusive no caminho de exceção, com o appender ainda ativo. Isso permite conferir tanto a remoção da chave quanto a restauração de um valor preexistente.
  - A concorrência usa latch ou barreira com timeout, sem `sleep`.
  - No CA-16, a fixture de MockMvc envolve a cadeia delegada pelo filtro real de observação HTTP. Antes de delegar à correlação, lê os IDs do span ativo. No retorno dessa cadeia, emite o evento de verificação ainda dentro da chamada do filtro de observação. O appender permanece ativo até esse evento. As variantes de configuração usam propriedades de teste.
  - Cobre CA-01 a CA-03, CA-05 a CA-17, CA-22 e CA-25.
- **Seam 2 (`api` do core):** testes unitários sem Spring em `src/test/` do core. Cobre CA-03 (tabela de formatos), CA-04, CA-17, CA-18, CA-19 e CA-26.
- **Inicialização (CA-20):** no contexto servlet com o starter habilitado, verificar os padrões quando as propriedades forem omitidas e o nome completo da propriedade na falha de cada caso inválido. Com o starter desabilitado, verificar que o contexto inicia sem beans do starter tanto com propriedades omitidas quanto com cada valor inválido. Repetir os casos inválidos em um contexto não web e verificar que ele também inicia sem beans do starter. O CA-13 cobre o efeito observável ao atender requisições com o starter desabilitado.
- **Artefato (CA-23) e exemplo (CA-24):** inspecionar a metadata empacotada do starter e verificar a saída formatada do `payment-service` com a chamada do README.
- **Arquitetura:** teste ArchUnit na suíte unitária (CA-21).
- **Não são seams:** o filtro e o adaptador `mdc`, porque são internos e ficam cobertos pelo seam 1.
- **Nomes:** `given<Context>_when<Action>_then<Outcome>`, com blocos `// given`, `// when`, `// then`.
- **Gradle:** o source set `test-component` é configurado no starter e ligado ao `check`. Não há suíte de integração nesta feature.
- **Prior art:** nenhuma; o repositório não tem código. Os padrões vêm do `CODING_STANDARDS.md` §3 e §6.
- **Execução:** `.\gradlew.bat check` (Windows) ou `./gradlew check`.

## Dependências

- Nenhuma feature anterior.
- O core usa apenas o JDK em runtime. O starter usa auto-configuração do Boot, Spring MVC servlet e SLF4J. Para os testes de componente, usar MockMvc, Logback (`ListAppender`), Spring Security e o contêiner embarcado do Boot.
- O BOM do patch 4.1.x adotado gerencia JUnit Jupiter 6, AssertJ e Micrometer Tracing. No Boot 4.1.3, as versões de referência são Jupiter 6.0.3 e Micrometer Tracing 1.7.3. Para o CA-16, usar somente o bridge `io.micrometer:micrometer-tracing-bridge-otel` com o módulo `org.springframework.boot:spring-boot-micrometer-tracing-opentelemetry` e a observação HTTP ativa na aplicação de teste. Declarar essas dependências na suíte de componente, com versões fornecidas pelo BOM. [Dependências gerenciadas](https://docs.spring.io/spring-boot/4.1/appendix/dependency-versions/coordinates.html)
- A suíte unitária de arquitetura usa `com.tngtech.archunit:archunit-junit6:1.5.0`. [ArchUnit 1.5.0](https://github.com/TNG/ArchUnit/releases/tag/v1.5.0)
- Referência para a ordem do filtro no Boot 4.1.3: a observação HTTP usa `Ordered.HIGHEST_PRECEDENCE + 1` e a ordem do filtro de segurança é configurável por `spring.security.filter.order`. [Registro da observação](https://github.com/spring-projects/spring-boot/blob/v4.1.3/module/spring-boot-webmvc/src/main/java/org/springframework/boot/webmvc/autoconfigure/WebMvcObservationAutoConfiguration.java) · [Registro de ordem da segurança](https://github.com/spring-projects/spring-boot/blob/v4.1.3/module/spring-boot-security/src/main/java/org/springframework/boot/security/autoconfigure/web/servlet/SecurityFilterProperties.java)

## Out of Scope

- Propagação HTTP de saída (`RestClient`, baggage) e o `samples/account-service`: feature 2.
- Extração de negócio, `@ContextField`, `RequestBodyAdvice`, `FieldPolicy` e HMAC: feature 3.
- Request ID: a biblioteca não gera nem registra nenhum.
- MVC assíncrono (`DeferredResult`, `Callable`, `SseEmitter`), `@Async`, virtual threads e registro do `ThreadLocalAccessor`: feature 5. Fica declarado como limitação.
- WebFlux, Kafka e clientes não-servlet.
- Confiança por origem (IP/CIDR, mTLS).
- Lista de headers aceitos, alias `X-Request-Id` e formato aceito configurável.
- Métricas de rejeição.
- Benchmarks e publicação no Maven Central.

## Questões abertas

Nenhuma. As nove propostas da primeira revisão foram incorporadas aos requisitos, à ordem do filtro e aos limites de escopo antes da primeira aprovação (2026-11-29). As pendências que surgiram na implementação e ficam para outras features estão em `review-final.md`, seção "Pendências fora da Feature 1".

## Further Notes

- **Rastreabilidade:** cada ticket fica em um arquivo `issues/<NN>-<slug>.md` e referencia os CAs que cobre. Cada CA vira pelo menos um teste nomeado.
- **Status:** ao aprovar, o mantenedor acrescenta `Approved: <data>` no topo e passa o status da spec para APPROVED.
