# 05: Valores inválidos de header e sobreposição por variável de ambiente

**Spec:** SPEC-003 · **CAs:** CA-08 (parte de header), CA-18 · **RF/RNF:** RF-01, RF-02, RF-03, RF-09, RNF-04 · **ADR:** ADR-0005

**What to build:**
- **Valor inválido num campo de header:** o campo é omitido, e o starter emite exatamente um DEBUG por campo, dentro do escopo (com o Correlation ID), com o nome do campo e o motivo, nunca o valor (RF-09). A requisição segue normalmente.
  - Header repetido, em duas linhas ou com valores separados por vírgula, é inválido, como no ADR-0005.
  - Um header vazio e um campo `DROP` não geram evento.
- **CA-18:** `CONTEXT_AWARE_FIELDS_END_TO_END_ID_POLICY=DROP` sobrepõe a política do campo `end-to-end-id` declarado no arquivo, sem criar outro campo. O comportamento foi verificado no Boot 4.1.3 em 2026-12-10; o teste o fixa no seam 1 com uma `SystemEnvironmentPropertySource` acrescentada ao ambiente.

A parte do CA-08 com campos de body (129 caracteres e CR/LF) fica no ticket 06.

**Blocked by:** 03

**Status:** ready-for-agent

- [x] CA-08 (header): um header `ALLOW` com espaço interno, o mesmo header em duas linhas e o mesmo header com dois valores separados por vírgula omitem o campo; o starter emite exatamente um DEBUG por campo omitido, com o nome do campo, o motivo e o Correlation ID; nenhum evento contém o valor recebido; a resposta é a do endpoint; header vazio e campo `DROP` não geram evento
- [x] CA-18: com `end-to-end-id` `ALLOW` no arquivo e `CONTEXT_AWARE_FIELDS_END_TO_END_ID_POLICY=DROP` no ambiente, o campo não aparece em nenhum evento e nenhum outro campo é criado
- [x] `.\gradlew.bat check` executado com sucesso, com o comando e o resultado registrados abaixo

## Comments

### 2026-12-11: implementação

Seam 1, combinado com o mantenedor: `HeaderFieldValidationComponentTest` (CA-08) e `HeaderFieldEnvironmentOverrideComponentTest` (CA-18), com a fixture `ContextFieldsProbeConfiguration` do ticket 03.

- **`integration.webmvc`:** o filtro lê cada campo de header com `getHeaders`. Mais de uma linha, ou uma linha com vírgula, é `REPEATED`, verificado antes do conteúdo, como o ADR-0005 faz com o Correlation ID. Depois disso, aplica a política: um valor `Rejected` é omitido com o motivo do `FieldRejectionReason`, e `Absent` (`DROP`, vazio ou só espaços) não gera nada. As omissões são registradas depois de abrir o escopo, para o DEBUG sair com o Correlation ID: `Context field {} omitted ({})`, com o nome e o motivo, nunca o valor. Isso fecha o achado 6 da revisão do ticket 03.
- **CA-08 (header):** os três casos inválidos (espaço interno, duas linhas e vírgula) falharam antes da implementação: dois sem o DEBUG e um porque o filtro aceitava a primeira linha.
- **Header vazio e campo `DROP`:** o teste passou de primeira, porque o comportamento já existia. Prova por mutação: com o ramo `Absent` registrando uma omissão, o teste falha; restaurado, passa.
- **CA-18:** o campo fica numa `MapPropertySource` no fim da lista, com a precedência de um arquivo de configuração, e a variável numa `SystemEnvironmentPropertySource` logo acima, como no ambiente real. Um `@TestPropertySource` ficaria acima da variável e não serviria. O mesmo pedido traz um segundo campo, `channel-id`, sem sobreposição, que aparece, para mostrar que a extração funciona. O teste passou de primeira, porque a sobreposição é do binder do Boot. Provas por mutação:
  - com a auto-configuração trocando `DROP` por `ALLOW` ao montar os campos do filtro, o teste falha;
  - com a variável na forma `CONTEXT_AWARE_FIELDS_ENDTOENDID_POLICY`, que não sobrepõe (verificação de 2026-12-10), o teste falha. Isso confirma que a montagem passa pelo mapeamento real de nomes de variável de ambiente.

  O código e o teste foram restaurados depois de cada mutação.

```
.\gradlew.bat check --rerun-tasks
BUILD SUCCESSFUL in 20s
381 testes (376 anteriores + 4 de HeaderFieldValidationComponentTest + 1 de HeaderFieldEnvironmentOverrideComponentTest), 0 falhas, 0 erros, 0 ignorados
```

### 2026-12-11: code review

Cinco achados, conferidos contra o código, a spec e a revisão do ticket 03.

**Corrigidos:**
1. **Campo `DROP` com header repetido gerava DEBUG `REPEATED`:** a checagem de repetição rodava antes da política. Contrariava o RF-04 ("`DROP`: sem diagnóstico"), o CA-08 e a F3.9. Agora o filtro pula os campos `DROP` antes de ler o header. Teste novo `givenDropFieldWithRepeatedHeader_whenRequestArrives_thenNoFieldAndNoDiagnostic`, com duas linhas e com vírgula, que falhou nos dois casos antes da correção.
2. **`"REPEATED"` como literal solto:** passou a ser a constante privada `REPEATED` do filtro, ao lado dos motivos de `FieldRejectionReason`.

**Registrados sem mudança:**
3. **Campo de header `HMAC` responde 500:** é o item 1 da revisão do ticket 03, que o mantenedor deixou para o ticket 06 (chave ligada ao filtro, CA-07). Desde o ticket 04, a aplicação sobe com chave válida; o 500 vale só até o ticket 06.
4. **Duas linhas vazias geram `REPEATED`:** é o comportamento do Correlation ID (o `CorrelationIdResolver` conta as linhas antes do conteúdo, ADR-0005), e o RF-03 diz que header "em mais de uma linha" é inválido.
5. **Chave Base64 com quebra de linha no meio é recusada:** o RF-13 e a F3.17 pedem Base64 padrão, e o `openssl rand -base64 32` gera uma linha só.

```
.\gradlew.bat check --rerun-tasks
BUILD SUCCESSFUL in 22s
383 testes (381 anteriores + 2 casos do teste novo), 0 falhas, 0 erros, 0 ignorados
```
