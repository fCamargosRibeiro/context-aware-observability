# 04: Validação de configuração e chave do HMAC

**Spec:** SPEC-003 · **CAs:** CA-14, CA-15, CA-16, CA-17, CA-20 · **RF/RNF:** RF-02, RF-12, RF-13, RF-15, RNF-04, RNF-05 · **ADR:** ADR-0004 (acréscimo), ADR-0009

**What to build:** A inicialização falha, nomeando a propriedade, quando a configuração dos campos ou a chave do HMAC é inválida (RF-12):
- **Forma dos campos, validada no bind:**
  - nome fora do kebab-case;
  - `policy` ausente ou desconhecida, com as políticas aceitas na mensagem, inclusive para `HASH`. Confirmar se o relatório de bind do Boot já atende ou se é preciso uma validação própria;
  - `header` em branco ou fora do token da RFC 9110;
  - `header` proibido, sem distinguir caixa: `Authorization`, `Proxy-Authorization`, `Cookie`, o header de correlação efetivo, `traceparent`, `tracestate` e `baggage`.
- **Colisões no MDC (F3.12),** com o nome de qualquer campo declarado, inclusive `DROP`, comparado sem distinguir caixa com:
  - a `mdc-key` efetiva;
  - `traceId` e `spanId`;
  - as entradas de `management.tracing.baggage.correlation.fields`, lidas pelo `Binder`.

  A verificação fica na auto-configuração do MDC, ao lado da do RF-11 da SPEC-002, num bean que não é preguiçoso.
- **Chave do HMAC (RF-13):**
  - `context-aware.security.hmac.key`, em Base64 padrão, com pelo menos 32 bytes decodificados;
  - exigida com algum campo `HMAC` e validada sempre que presente;
  - nunca aparece na mensagem nem na causa.

  O uso da chave pelo filtro (campos de header) e pelo advice (campos de body) chega no ticket 06, com o primeiro teste que extrai um campo `HMAC` (CA-07).
- **Starter desligado ou fora de servlet:** nada é validado.
- **Metadata:** `context-aware.fields` e `context-aware.security.hmac.key`, com descrição. `ConfigurationMetadataTest` é atualizado.

Testes de inicialização com `WebApplicationContextRunner`, `ApplicationContextRunner` e `FilteredClassLoader`, como `MdcKeyCollisionStartupComponentTest`.

**Blocked by:** 03

**Status:** ready-for-agent

- [x] CA-14: falham, nomeando a propriedade, os nomes `endToEndId`, `1-campo` e `end_to_end`; `policy` ausente; `policy` `HASH`, com as políticas aceitas na mensagem; `header` em branco e com espaço; `header` `authorization`, `Proxy-Authorization`, `COOKIE`, o header de correlação padrão e um configurado (`X-Fluxo`), `traceparent`, `tracestate` e `baggage`. Também falham com inicialização preguiçosa. Dois campos lendo o mesmo header iniciam
- [x] CA-15: um campo cujo nome coincide, sem distinguir caixa, com a `mdc-key` padrão (`correlationid`), com uma `mdc-key` configurada, com `traceid`, com `spanid` ou com uma entrada de `correlation.fields`, inclusive com política `DROP`, falha nomeando as duas propriedades; sem o Micrometer Tracing no classpath, a colisão com `correlation.fields` falha igual
- [x] CA-16: com um campo `HMAC`, chave ausente, Base64 inválido ou 31 bytes decodificados falham nomeando `context-aware.security.hmac.key` e o motivo, sem o valor da chave na mensagem nem na causa; sem campo `HMAC`, uma chave inválida presente falha e a ausência inicia; uma chave de 32 bytes inicia
- [x] CA-17: com `context-aware.enabled=false` (nas grafias do binder) ou fora de servlet, cada erro dos CAs 14 a 16 não impede a inicialização, e nenhum bean desta spec é registrado
- [x] CA-20: `context-aware.fields` e `context-aware.security.hmac.key` aparecem na metadata do JAR com tipo e descrição, além das seis propriedades da SPEC-002
- [ ] `.\gradlew.bat check` executado com sucesso, com o comando e o resultado registrados abaixo

## Comments

### 2026-12-11: nota da revisão do ticket 03

Uma entrada de campo vazia no YAML (`context-aware.fields.foo:`, sem `header` nem `policy`) pode chegar ao bind como um `Field` nulo e, hoje, derrubar a inicialização com `NullPointerException` em `WebMvcCorrelationAutoConfiguration.headerFields`, sem nomear a propriedade. É um caso de "policy ausente" do CA-14: o teste do CA-14 deve cobri-lo, e a falha deve nomear a propriedade (`context-aware.fields.foo.policy`).

### 2026-12-11: implementação

Seams combinados com o mantenedor: inicialização (`ContextFieldsStartupComponentTest`, CAs 14 a 17) e artefato (`ConfigurationMetadataTest`, CA-20).

- **`policy` desconhecida (Further Notes):** a falha de bind do Boot nomeia a propriedade, mas não lista as políticas aceitas (a última causa era `No enum constant ...FieldPolicy.HASH`). Por decisão do mantenedor (opção b), a nova auto-configuração interna `autoconfigure.ContextAwarePropertiesAutoConfiguration` registra um `Converter<String, FieldPolicy>` com `@ConfigurationPropertiesBinding` (bean `contextAwareFieldPolicyConverter`), que converte sem distinguir caixa e, para um valor desconhecido, lista as aceitas. O tipo da propriedade continua `FieldPolicy`. A auto-configuração tem as condições do starter (habilitado e servlet); a condição `StarterEnabled` passa a ter quatro cópias, e o comentário em `MdcAutoConfiguration` foi atualizado.
- **Forma, no bind** (`ContextAwareProperties`): nome fora do RF-02, `policy` ausente (com as aceitas na mensagem), `header` em branco ou fora do token da RFC 9110 e header proibido (`Authorization`, `Proxy-Authorization`, `Cookie`, `traceparent`, `tracestate`, `baggage` e o header de correlação efetivo), sem distinguir caixa. A regra do nome repete o padrão privado do `ExecutionContext` (ticket 02), porque o core não o expõe.
- **Colisões e chave, em `SmartInitializingSingleton` da auto-configuração do MDC:** `contextAwareFieldNameCollisionCheck` (nome de qualquer campo, inclusive `DROP`, contra a `mdc-key` efetiva, `traceId`, `spanId` e `correlation.fields` lido pelo `Binder`) e `contextAwareHmacKeyCheck` (chave exigida com campo `HMAC`, validada sempre que presente: Base64 padrão e pelo menos 32 bytes decodificados; a falha não traz a chave nem encadeia a exceção do decodificador).
- **Propriedade nova:** `context-aware.security.hmac.key` (`Security(Hmac(String key))`), com o `toString()` do `Hmac` sobrescrito para nunca mostrar a chave.
- **Provas por mutação:**
  - política em minúsculas: a mutação que tira a normalização de caixa do conversor **sobreviveu**. Quando o conversor próprio recusa um valor, o binder do Boot tenta o conversor dele, que já ignora a caixa (verificado forçando o conversor a sempre falhar: `allow` sobe e só a mensagem de `HASH` some). É um mutante equivalente; a normalização fica para o conversor não depender dessa ordem;
  - entrada vazia no YAML (nota da revisão do ticket 03): a mutação que tirava a guarda de campo nulo também sobreviveu, porque o binder entrega `Field(null, null)`, nunca um campo nulo. A guarda era código morto e foi removida; o teste prova que a falha nomeia `context-aware.fields.foo.policy`. O achado 8 da revisão do ticket 03 (NPE sem nomear a propriedade) não acontece por esse caminho;
  - sem a validação da forma, o teste com inicialização preguiçosa falha; recusar header repetido entre campos derruba o teste dos dois campos com o mesmo header;
  - sem o `toString()` do `Hmac`, o teste do RF-13 falha;
  - sem a condição de starter habilitado na nova auto-configuração, 28 testes do CA-17 falham; sem a de servlet, 24;
  - sem a descrição (Javadoc) da chave, o `ConfigurationMetadataTest` falha.

  O código foi restaurado depois de cada mutação.
- **`ConfigurationMetadataTest`:** passa a verificar tipo e descrição de `context-aware.fields` e `context-aware.security.hmac.key`; o nome do teste deixou de citar "seis propriedades".

```
.\gradlew.bat check --rerun-tasks
BUILD SUCCESSFUL in 18s
369 testes (284 anteriores + 85 de ContextFieldsStartupComponentTest), 0 falhas, 0 erros, 0 ignorados
```

### Revisão (`/code-review` sobre as alterações não commitadas, 2026-12-11)

Cinco achados; decisões do mantenedor:

1. **Campo de header `HMAC` com chave válida → 500:** é o achado 1 da revisão do ticket 03. Com este ticket a aplicação passa a subir com essa configuração, mas o filtro continua com `FieldProtector.withoutHmacKey()`, e a requisição com o header falha até o ticket 06, cujo CA-07 liga a chave ao filtro. Sem mudança aqui.
2. **Chave vazia impedia a inicialização (corrigido):** uma chave vazia ou só com espaços (por exemplo, `key: ${HMAC_KEY:}` sem a variável) conta como ausente, como um valor vazio no RF-03. Com um campo `HMAC`, a falha é a de chave exigida; sem campo `HMAC`, a aplicação inicia.
3. **Chave com espaços ou quebra de linha nas pontas era recusada como "não é Base64" (corrigido):** a chave passa por `strip()` antes de decodificar. Espaços nunca fazem parte do Base64 padrão, então os bytes da chave não mudam. O ticket 06 deve decodificar a chave do mesmo jeito.
4. **O nome aceita `tenant-` e `a--b`:** o código segue o RF-02 ao pé da letra ("começa por letra e só tem letras minúsculas, dígitos e `-`"), igual ao `ExecutionContext`. Sem mudança; endurecer a regra começaria pela spec.
5. **Variável de ambiente para um campo que não está no arquivo:** segundo a revisão, `CONTEXT_AWARE_FIELDS_END_TO_END_ID_POLICY` sozinha vira o campo `end`, e a mensagem cita `context-aware.fields.end.policy`. Não verificado. Pela F3.11, a variável só sobrepõe um campo declarado no arquivo. Sem mudança no código; o ticket 08 verifica o comportamento e o documenta no README.

Os itens 2 e 3 ganharam primeiro sete casos no `ContextFieldsStartupComponentTest`, que falharam antes da correção: chave vazia e só com espaços, com e sem campo `HMAC`, e chave válida com `\n`, `\r\n` e espaços nas pontas.

```
.\gradlew.bat check --rerun-tasks
BUILD SUCCESSFUL in 18s
376 testes (369 anteriores + 7 novos em ContextFieldsStartupComponentTest), 0 falhas, 0 erros, 0 ignorados
```
