# 08: Exemplo `POST /pix/payments`, README e arquitetura

**Spec:** SPEC-003 · **CAs:** CA-21, CA-22 · **RF/RNF:** RF-16, RNF-01, RNF-02, RNF-06 · **ADR:** ADR-0004 (acréscimo), ADR-0006, ADR-0011

**What to build:**
- **`samples/payment-service`** (F3.21, F3.23):
  - `POST /pix/payments` com o record `PixPaymentRequest(endToEndId, payerDocument, pixKey, amount)`:
    - `end-to-end-id`: `ALLOW`;
    - `payer-document`: `HMAC`;
    - `pix-key`: `MASK`, com uma chave aleatória no formato UUID no exemplo;
    - `amount`: sem anotação.
  - O header `X-Channel-Id` alimenta `channel-id`, com `ALLOW`.
  - Os campos ficam em `application.properties`, e o formato de log ganha as quatro chaves.
  - A chave do HMAC vem de uma variável de ambiente (`openssl rand -base64 32`), nunca no arquivo. Sem ela, o exemplo não sobe.
  - O `GET` existente e o `account-service` não mudam.
- **`PaymentServiceComponentTest`:** ganha o CA-22, com uma chave fictícia passada como propriedade do teste e o código HMAC de referência calculado fora da biblioteca.
- **README**, com saídas reais de execução, nunca inventadas:
  - registro de campos e as duas fontes;
  - as quatro políticas com exemplos de saída;
  - a chave do HMAC (Base64, 32 bytes, `openssl`) e a mensagem real da falha sem a chave;
  - a correlação entre campos e serviços com a mesma chave;
  - `DROP` por variável de ambiente (`CONTEXT_AWARE_FIELDS_END_TO_END_ID_POLICY`);
  - campos de header como valores declarados pelo cliente;
  - os campos do body ausentes antes da leitura do body;
  - as falhas de inicialização;
  - que um campo é declarado no arquivo de configuração e que a variável de ambiente só o sobrepõe, com o comportamento verificado de uma variável para um campo que não está no arquivo (achado 5 da revisão do ticket 04);
  - o alerta para não anotar segredos;
  - as limitações: variável de caminho, query string, records aninhados, coleções, `@RequestBody` como `Optional` ou `HttpEntity` de um record (achado 6 da revisão do ticket 06), `@RequestBody` declarado como interface ou tipo abstrato cujo valor é um record (achado 4 da segunda revisão do ticket 06), formulário e multipart, e valores fora de `[A-Za-z0-9._-]` com `ALLOW` e `MASK`, para os quais se recomenda `HMAC`.
- **`docs/architecture.md`:**
  - §4: `security` e `extraction` coerentes com os pacotes reais;
  - §5: fluxo da feature 3;
  - §9: decisão 2 (prefixo encerrado pela F3.11) e decisão 7 (Base64 da F3.17).
- **`GLOSSARY.md`:** "Campo de contexto" e "Valor protegido", se a revisão confirmar que os termos são novos.
- **CA-21:** a suíte de arquitetura cobre `extraction` e `security` sem regra nova; provar com uma mutação, como na revisão da feature 2.
- **RNF-02:** `grep` sem Pix, documento ou conta no código da biblioteca.

**Blocked by:** 07

**Status:** ready-for-agent

- [ ] CA-21: core sem Spring, SLF4J ou transporte, sem ciclos, e `extraction` e `security` só usados pelo `api`, com a cobertura provada por mutação
- [ ] CA-22: o `POST` do README mostra, na linha do endpoint, `channel-id` e `end-to-end-id` em claro, `pix-key` como `***` mais os 4 últimos caracteres e `payer-document` como o código de referência, e nenhuma linha da saída contém o documento nem a chave Pix em claro
- [ ] README com todos os itens acima e saídas reais
- [ ] `docs/architecture.md` §4, §5 e §9 e `GLOSSARY.md` atualizados
- [ ] `.\gradlew.bat check` executado com sucesso, com o comando e o resultado registrados abaixo

## Comments

### 2026-12-12: implementação

Seams combinados com o mantenedor:
- **Exemplo (CA-22):** `PaymentServiceComponentTest`, com uma chave fictícia como propriedade do teste (`@TestPropertySource`) e o código HMAC de referência calculado com `openssl`, fora da biblioteca (`09a2fc99613b0664f447bf48aeb37f33` para `12345678901`).
- **ArchUnit (CA-21):** as suítes existentes `CoreIndependenceTest` e `ComponentBoundariesTest`, sem regra nova, só com a prova por mutação. O Javadoc das duas passou a citar o CA-21 da SPEC-003.
- **README e documentação:** sem seam de teste. Saídas reais da execução do exemplo, com uma chave gerada só para cada execução (`openssl rand -base64 32` passado ao processo), nunca impressa nem gravada.

O que mudou no exemplo:
- `PixPaymentController` ganhou `POST /pix/payments` (202), com o record `PixPaymentRequest` (`end-to-end-id`, `payer-document` e `pix-key` anotados; `amount` sem anotação).
- `application.properties` declara `channel-id` (header `X-Channel-Id`, `ALLOW`), `end-to-end-id` (`ALLOW`), `payer-document` (`HMAC`) e `pix-key` (`MASK`), e o formato de log ganhou as quatro chaves. A chave do HMAC não fica no arquivo.
- O `GET` e o `account-service` não mudaram.
- **Decisão do teste:** os dois serviços sobem na mesma JVM, e o Logback fica com o formato de quem inicia primeiro, o `account-service`. O teste o sobe com o `logging.pattern.console` do `payment-service`, lido do `application.properties`, sem alterar o `account-service`.

Vermelho:
- `givenSampleFieldConfiguration_whenReadmePostIsMade_thenEndpointLineShowsOnlyProtectedFieldValues` (CA-22): 404, porque o endpoint não existia.

A verificação de que nenhuma linha contém o documento nem a chave Pix em claro foi provada por mutação, com o código restaurado depois:

| Mutação | Testes que falharam |
|---|---|
| O endpoint registra `request.pixKey()` na mensagem | `givenSampleFieldConfiguration_whenReadmePostIsMade_...` |

CA-21, provas por mutação, com o código restaurado e as classes temporárias apagadas depois:

| Mutação | Testes que falharam |
|---|---|
| `java.net.http.HttpClient` referenciado em `ContextFieldReader` e em `FieldProtector` | `CoreIndependenceTest` (regra de transporte, 2 violações) |
| Ciclo entre `security` e `extraction` (`FieldPolicy` ↔ `IssueReason`) | `ComponentBoundariesTest.noCyclesBetweenComponents` |
| `ContextFieldReader` e `ContextFieldBodyAdvice` usando classes fora do `api` (`security.MutationSecurityInternal`, `extraction.MutationExtractionInternal`) | `ComponentBoundariesTest.componentsOnlyUseTheApiOfOtherComponents` (2 violações) |

Spring e SLF4J não estão no classpath de compilação do core, então o próprio build impede essa dependência.

**RNF-02:** a busca abaixo achou `(e.g. end-to-end-id)` na mensagem de nome de campo inválido de `ContextAwareProperties`, vinda do ticket 04. Mostrei o conflito ao mantenedor, que aprovou trocar o exemplo por `order-id`. Nenhum teste verificava o exemplo. Depois da troca, só restam falsos positivos ("contain" e o verbo "conta").

```
grep -rniE "pix|document|cpf|cnpj|conta|account|payer|payment|endtoend|end-to-end" observability-core/src/main observability-spring-boot-starter/src/main
```

README, com saídas reais:
- seção nova "Campos de contexto": declaração e as duas fontes, as quatro políticas, o `POST` com a linha do endpoint, a correlação pelo código HMAC (mesmo pagador, mesmo código; outra chave, outro código), a chave do HMAC e a falha real sem ela, `DROP` por variável de ambiente, campos de header como valores declarados pelo cliente, campos do body só depois da leitura, valores inválidos, falhas de inicialização (com a mensagem real de `HASH`) e o alerta para não anotar segredos;
- limitações: variável de caminho, query string, records aninhados, coleções e mapas, `Optional` e `HttpEntity`, interface ou tipo abstrato, formulário e multipart, e valores fora de `[A-Za-z0-9._-]` com `ALLOW` e `MASK`, com a recomendação de `HMAC`. A execução mostrou o caso: uma chave Pix de e-mail foi omitida com `MASK`;
- os comandos de execução do `payment-service` passaram a passar a chave pelo ambiente, e a linha do `GET` foi recapturada com o formato de log novo;
- propriedades, validação na inicialização e leitura dos campos pela API do core.

**Variável de ambiente para um campo fora do arquivo (achado 5 da revisão do ticket 04), verificado:** a variável só sobrepõe um campo declarado. Com `CONTEXT_AWARE_FIELDS_END_TO_END_ID_POLICY=HASH`, a inicialização falha com as políticas aceitas. Com `CONTEXT_AWARE_FIELDS_ORDER_ID_POLICY=HASH` ou `CONTEXT_AWARE_FIELDS_TENANT_POLICY=HASH`, o `payment-service` sobe normalmente: nenhum campo é criado, sem aviso.

`docs/architecture.md`:
- §4: `security` e `extraction` conferidos com os pacotes reais, sem divergência. `mdc`, `integration.webmvc` e `autoconfigure` passaram a descrever o que ganharam na feature 3;
- §5: novo "Fluxo dos campos de contexto (feature 3)";
- §9: decisão 2 encerrada pela F3.11 e decisão 7 complementada pela F3.17.

`GLOSSARY.md`: "Campo de contexto" e "Valor protegido" eram novos e foram acrescentados.

```
.\gradlew.bat check --rerun-tasks
BUILD SUCCESSFUL in 23s
408 testes (407 anteriores + 1 do CA-22), 0 falhas, 0 erros, 0 ignorados
```
