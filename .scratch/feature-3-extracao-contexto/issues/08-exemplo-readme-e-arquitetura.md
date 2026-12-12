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
