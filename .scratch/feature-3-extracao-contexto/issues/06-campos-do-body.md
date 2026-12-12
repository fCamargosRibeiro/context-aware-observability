# 06: Campos do body com `@ContextField`

**Spec:** SPEC-003 · **CAs:** CA-05, CA-07, CA-08 (parte de body), CA-09, CA-17 (advice), CA-19 (parte de body) · **RF/RNF:** RF-04, RF-05, RF-07, RF-08, RF-09, RF-10, RF-14, RF-15, RNF-01, RNF-04 · **ADR:** ADR-0003, ADR-0010, ADR-0011

**What to build:**
- **Core, componente `extraction` (novo):**
  - a anotação `@ContextField` (`@Target(RECORD_COMPONENT)`, retenção em runtime);
  - a leitura dos componentes anotados de um record, sem Spring:
    - texto canônico de `String`, `int`, `long` e seus wrappers, `BigInteger`, `UUID` e `enum` (`name()`);
    - `null` como ausente;
    - records aninhados ignorados;
    - tipo não suportado, nome repetido no record, componente que aponta para um campo de header e nome não declarado informados com motivo, sem valor.

  A inspeção de um tipo de record pode ser guardada.
- **Starter, `integration.webmvc`:** um `RequestBodyAdvice` que, no `afterBodyRead` de um `@RequestBody` cujo tipo é record:
  - lê os campos de body declarados;
  - aplica a política com a chave do HMAC configurada no ticket 04;
  - abre um escopo aninhado com `ExecutionContext.current()` mais esses campos, sem fechá-lo (ADR-0010).

  Cada campo omitido gera um DEBUG, como no ticket 05. Nenhuma situação falha a requisição.

  O advice segue as mesmas condições dos beans do ticket 04: com o starter desligado ou fora de servlet, não é registrado (CA-17).
- **Starter, filtro de correlação:** a chave do HMAC configurada no ticket 04 passa a ser usada também nos campos de header, para que um campo de header `MASK` ou `HMAC` saia protegido desde a primeira linha (RF-07).
- **Seam 1:** a aplicação de teste ganha um endpoint `POST` com um record anotado.
- **`docs/architecture.md` §4:** a linha de `extraction` reflete o `api` real. A suíte de arquitetura continua verde.

O atributo da requisição para o despacho `ERROR` fica no ticket 07.

**Blocked by:** 04, 05

**Status:** ready-for-agent

- [x] CA-05: a extração do core devolve o texto canônico de cada tipo aceito, trata `null` como ausente, ignora o record aninhado e informa com motivo, sem valor, o tipo não suportado (`BigDecimal`), o nome repetido e os componentes que apontam para um campo de header ou para um nome não declarado
- [x] CA-07: com campos de body `ALLOW`, `MASK` e `HMAC`, um componente sem anotação e um campo de header `HMAC`, o evento "antes do body" traz o código de referência do campo de header e nenhum campo do body; o evento do endpoint traz o valor `ALLOW`, a máscara e os códigos de referência; o componente sem anotação não aparece; nenhum evento contém o valor original dos campos `MASK` e `HMAC`
- [x] CA-08 (body): um campo de body com 129 caracteres e um com CR/LF são omitidos, com exatamente um DEBUG cada, com o nome, o motivo e o Correlation ID, sem o valor; um componente `null` não gera evento
- [x] CA-09: um `@ContextField` apontando para um campo de header, um para um nome não declarado, dois componentes com o mesmo nome e um componente `BigDecimal` anotado não entram no contexto; cada situação gera exatamente um DEBUG com o nome do componente e o motivo, sem valor; a requisição termina normalmente
- [x] CA-17 (advice): com `context-aware.enabled=false` ou fora de servlet, o advice não é registrado, e o teste do CA-17 do ticket 04 passa a verificá-lo
- [x] CA-19 (body): com campos de body e uma chamada de saída pelo `RestClient` do builder auto-configurado, o destinatário recebe só o header de correlação, e nenhum header da resposta nem da chamada de saída contém valor de campo
- [x] Suíte de arquitetura verde e `docs/architecture.md` §4 atualizado
- [x] `.\gradlew.bat check` executado com sucesso, com o comando e o resultado registrados abaixo

## Comments

### 2026-12-11: implementação

Seams combinados com o mantenedor:
- **Seam 2 (CA-05):** `ContextFieldReaderTest`, no `api` do novo componente `extraction` do core, sem Spring.
- **Seam 1 (CAs 07, 08 parte de body, 09 e 19 parte de body):** `BodyFieldComponentTest`, com o `POST` de prova em `ContextFieldsProbeController` e em `OutboundCallController`.
- **Inicialização (CA-17 do advice):** `ContextFieldsStartupComponentTest`.

O que foi feito:
- **Core, `extraction`:** `@ContextField` e `ContextFieldReader`. A leitura devolve o texto bruto, e a política continua no `FieldProtector` de `security`. O `toString` de `ContextFieldReading` só mostra os nomes dos campos (RNF-04).
- **Ajuste 1, regra da chave numa fonte só:** `ContextAwareProperties.Hmac.decodedKey()` concentra a regra. A verificação do ticket 04 e o bean `contextAwareFieldProtector` usam o método. Os testes do ticket 04 passaram sem mudança.
- **Filtro:** recebe o protetor com a chave. Com isso, o campo de header `HMAC` deixou de responder 500 (item 3 da revisão do ticket 05).
- **Advice:** `ContextFieldBodyAdvice`, um `@ControllerAdvice` registrado como bean, com `@ConditionalOnClass` do Spring MVC. Ele abre o escopo aninhado sem fechá-lo (ADR-0010) e emite os DEBUGs depois da abertura.
- **Sem cache da inspeção do record:** a spec permite, mas não exige (RNF-06).

Decisões do mantenedor durante a implementação:
- **Record aninhado anotado:** a proposta inicial, `UNSUPPORTED_TYPE`, contrariava o CA-05 e o RF-08. Seguimos a spec: o componente anotado cujo tipo é um record é ignorado sem diagnóstico.
- **Nome repetido, opção (c):** um único DEBUG nomeia todos os componentes, em ordem de declaração. Por isso `ComponentIssue` passou a ter `List<String> components`.

Mudanças fora do código de produção:
- **`spring-boot-starter-security-test` na suíte de componente:** o `POST` recebia 403 pelo CSRF da cadeia de segurança da suíte. O `csrf()` resolve sem afrouxar a cadeia.
- **`docs/architecture.md` §4:** a linha de `extraction` agora reflete o `api` real.

Testes que nasceram vermelhos:
- os três de `ContextFieldReaderTest`;
- o CA-07, que falhou primeiro pelo 500 do `HMAC` no header e depois pela falta dos campos do body.

Prova por mutação dos testes que passaram de primeira e das partes não cobertas por um vermelho. O código foi restaurado depois de cada mutação.

| Mutação | Testes que falharam |
|---|---|
| `enum` pelo `toString`, e não pelo `name()` | `givenEveryAcceptedTypeAndANullComponent_...` |
| `toString` padrão de `ContextFieldReading` | `givenComponentsThatCannotBeRead_whenRecordIsRead_...` (de início sobreviveu; o teste passou a procurar também `E2E-1`) |
| Advice sem o DEBUG de campo omitido | `givenInvalidBodyFieldsAndANullOne_...` (CA-08) |
| Advice sem abrir o escopo aninhado | `givenBodyAndHeaderFields_...` (CA-07) |
| Advice sem o DEBUG de componente não lido | `givenComponentsThatCannotBeRead_whenRequestArrives_...` (CA-09) |
| Um motivo de nome repetido por componente | `givenComponentsThatCannotBeRead_whenRecordIsRead_...` e `givenComponentsThatCannotBeRead_whenRequestArrives_...` |
| Bean do advice com outro nome | `givenStarterEnabled_whenContextStarts_thenItRegistersEverySpecBean` (teste novo, que impede as verificações de ausência do CA-17 de passarem à toa) |
| Interceptor de saída enviando os campos como headers | `givenBodyField_whenEndpointCallsThroughAutoConfiguredBuilder_...` (CA-19) |

```
.\gradlew.bat check --rerun-tasks
BUILD SUCCESSFUL in 17s
391 testes (383 anteriores + 3 de ContextFieldReaderTest + 4 de BodyFieldComponentTest + 1 de ContextFieldsStartupComponentTest), 0 falhas, 0 erros, 0 ignorados
```

### 2026-12-12: revisão

Revisão com `/code-review`: sete achados. O mantenedor aceitou corrigir os itens 1 a 4 e registrar os demais.

Correções, cada uma com um teste que falhou antes:

1. **Campo `DROP` gerava DEBUG.** Um componente anotado com um campo `DROP` ainda recebia `UNSUPPORTED_TYPE`, `DUPLICATE_NAME` ou `HEADER_FIELD`. Isso contraria o RF-04 e o RF-09 ("Valor ausente e `DROP` não geram diagnóstico"), e é o caso do CA-18, em que o operador desliga um campo por variável de ambiente. O `ContextFieldReader` passou a receber os campos `DROP`, de body e de header, e os deixa de fora antes de qualquer verificação, sem ler o valor.
   - Vermelhos: `givenComponentsOfDropFields_whenRequestArrives_...` (`BodyFieldComponentTest`, com os DEBUGs de `DUPLICATE_NAME` e `HEADER_FIELD`) e `givenComponentsOfDroppedFields_whenRecordIsRead_...` (`ContextFieldReaderTest`, por compilação).
2. **Acessor que lança exceção respondia 500.** O leitor embrulhava a falha numa `IllegalStateException`, que escapava do advice e contrariava o RF-09 ("Nenhuma dessas situações falha a requisição"). Agora o componente gera o motivo novo `UNREADABLE`, sem a causa, que pode trazer o valor.
   - Vermelhos: `givenComponentWhoseAccessorThrows_whenRequestArrives_...` (`ServletException` com 500) e `givenComponentWhoseAccessorThrows_whenRecordIsRead_...` (por compilação).
3. **Escopo do body ficava na thread sem o filtro.** Com o MockMvc sem filtros, ninguém fechava o escopo aberto pelo advice, e os campos sobravam na thread depois da requisição. Agora o advice só extrai quando o contexto atual tem Correlation ID, isto é, quando há o escopo da requisição.
   - Vermelho: `givenNoCorrelationFilter_whenRequestWithBodyFieldEnds_...` (nova `BodyFieldWithoutFilterComponentTest`), com `{end-to-end-id=E2E-1}` no contexto da thread.
4. **O bean `FieldProtector` tornava ambígua a injeção por tipo.** `contextAwareFieldProtector` era um bean de tipo público, e uma aplicação com o próprio `FieldProtector`, injetado por tipo, não subia. O protetor deixou de ser bean: as fábricas do filtro e do advice o montam pela mesma regra de `decodedKey()`. A lista `SPEC_BEANS` perdeu o nome.
   - Vermelho: `givenApplicationFieldProtectorInjectedByType_whenContextStarts_...` (`ContextFieldsStartupComponentTest`, com `UnsatisfiedDependencyException`).

Todos os testes novos nasceram vermelhos, então nenhum precisou de prova por mutação.

Registrados, sem mudança:

5. **`@ControllerAdvice` encontrado pelo component scan.** Só afeta uma aplicação cujo pacote raiz cubra `io.github.fcamargosribeiro`. O Spring MVC só encontra um `RequestBodyAdvice` declarado como bean se ele tiver `@ControllerAdvice`. A alternativa, registrar o advice direto no `RequestMappingHandlerAdapter`, é mais código para um caso improvável.
6. **`@RequestBody Optional<Record>` e `HttpEntity<Record>` são ignorados.** A spec fala em `@RequestBody` cujo tipo é record. A limitação foi acrescentada ao README do ticket 08.
7. **Falta a prova de que os campos do body não vazam entre requisições.** É o CA-10 do ticket 07, com campos de header e de body.

```
.\gradlew.bat check --rerun-tasks
exit=0
397 testes (391 anteriores + 2 de ContextFieldReaderTest + 2 de BodyFieldComponentTest + 1 de BodyFieldWithoutFilterComponentTest + 1 de ContextFieldsStartupComponentTest), 0 falhas, 0 erros, 0 ignorados
```

### 2026-12-12: segunda revisão

Segunda revisão com `/code-review`, sobre o código que já tinha as correções da revisão anterior: oito achados. O mantenedor aceitou corrigir os itens 1 e 2 e registrar os demais.

**Corrigidos:**

1. **O advice reconhecia o escopo da requisição pelo Correlation ID do contexto atual.** Isso dava errado em dois casos:
   - Quando a aplicação abria `ExecutionContext.empty().open()` em volta do handler, depois do filtro, os campos do body eram descartados sem nenhum DEBUG.
   - Sem o filtro e com um escopo com ID esquecido na thread, cada requisição empilhava mais um escopo que ninguém fechava.

   Agora o advice pergunta ao filtro pelo atributo que ele grava na requisição: `CorrelationFilter.isWithinRequestScope`, sobre `RESOLVED_ID_ATTRIBUTE`. A requisição vem do `RequestContextHolder`, porque o `inputMessage` chega embrulhado pelo Spring MVC.
   - Vermelho: `givenApplicationScopeWithEmptyContextInsideTheRequestScope_...`, na nova `BodyFieldUnderApplicationScopeComponentTest`, com `{}` no lugar de `{"end-to-end-id":"E2E-1"}`.
   - `BodyFieldWithoutFilterComponentTest` continua verde.
2. **Faltava teste para o `@ConditionalOnClass` do advice.** Novo `givenServletApplicationWithoutSpringMvc_...` em `ContextFieldsStartupComponentTest`, com `FilteredClassLoader(RequestBodyAdvice.class)`: o filtro existe e o advice não. Ele passou de primeira. Mutação: removido o `@ConditionalOnClass`, o teste falhou. Restaurado o código, o teste passou.

**Registrados, sem mudança:**

3. **Record aninhado e `String` com o mesmo nome:** pela decisão do mantenedor, o record aninhado é ignorado, ou seja, conta como se não estivesse anotado. Não há nome repetido, e o `String` é lido.
4. **Vários componentes apontando para o mesmo campo de header ou nome não declarado geram um DEBUG cada:** cada componente tem o seu erro. A opção (c) vale para o nome repetido, em que o problema é a ambiguidade entre componentes.
5. **`supports` só aceita o tipo declarado como record:** o RF-08 fala em "`@RequestBody` cujo tipo é um record". A limitação foi acrescentada ao README do ticket 08, ao lado do achado 6 da revisão anterior.
6. **Custo da leitura sem campos de body:** a diferença não é observável por teste. Pela decisão de não otimizar sem medição (RNF-06), fica para quando houver números.
7. **Chave inválida falha na criação do filtro, antes da verificação de inicialização:** a mensagem que nomeia a propriedade continua como causa raiz, e o teste percorre a cadeia de causas.
8. **Base64 quebrado em várias linhas:** já foi registrado na revisão do ticket 05 (item 5). O RF-13 e a F3.17 pedem Base64 padrão.

```
.\gradlew.bat check --rerun-tasks
BUILD SUCCESSFUL in 26s
399 testes (397 anteriores + 1 de BodyFieldUnderApplicationScopeComponentTest + 1 de ContextFieldsStartupComponentTest), 0 falhas, 0 erros, 0 ignorados
```
