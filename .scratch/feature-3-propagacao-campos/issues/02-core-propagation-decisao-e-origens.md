# 02: `propagation` no core: decisão e origens

**Spec:** SPEC-004 · **CAs:** CA-01, CA-02, CA-03 · **RF/RNF:** RF-01, RF-02, RF-04, RF-05, RF-09 (entradas da allowlist), RNF-01, RNF-02, RNF-04 · **ADR:** ADR-0001, ADR-0011, ADR-0012

**What to build:** O componente `propagation` do core, sem Spring, decide quais campos de contexto seguem numa chamada de saída:
- **Configuração:** os campos com header de saída e a allowlist de origens. Uma entrada inválida é recusada com o motivo, sem aceitar a configuração: sem esquema `http`/`https`, sem host (inclusive um host que o `java.net.URI` não reconhece, como com `_`), com porta fora de 1 a 65535 ou malformada (R8, R9), com IPv6 com zone ID (R9), com caminho além de `/`, query, fragmento ou credenciais, ou em branco. `https://host/`, `http://[::1]:8080` e `http://[::1]` são aceitas.
- **Decisão:** para um `ExecutionContext` e uma `java.net.URI` de destino, devolve os pares header/valor dos campos com header de saída presentes no contexto, só se a origem da URI está na allowlist. O valor é o valor protegido do contexto (`field`), nunca outro.
- **Casamento das origens (RF-05, R4):** esquema; host sem distinguir caixa, inclusive um IPv6 literal entre colchetes, sem normalizar a forma do endereço; porta, com a porta padrão do esquema contando como explícita. Caminho, query e fragmento da chamada não contam. Sem curinga, sem DNS e sem normalizar o ponto final do host. Uma chamada cujo host o `java.net.URI` não reconhece não leva campos.

O nome e a forma dos tipos são decididos neste ticket, e o §4 da arquitetura registra o `api` real neste mesmo ticket, como pede a regra do §4 (decisão do mantenedor na revisão, 2026-12-12; antes, previsto para o ticket 08). Este ticket não sabe nada de `MASK` nem de headers proibidos: essas regras ficam no bind do starter (ticket 06). Por decisão do mantenedor na revisão (2026-12-12), o core também recusa dois campos com o mesmo header de saída e um nome de campo fora do kebab-case, para não depender só do starter; o ticket 06 continua validando no bind, nomeando a propriedade.

Seam 2 (unitário no core). Os códigos HMAC esperados são literais de referência, calculados fora da biblioteca, como na SPEC-003.

**Blocked by:** None (can start immediately)

**Status:** ready-for-agent

- [x] CA-01: com um campo `ALLOW` e um `HMAC` com header de saída, um sem header de saída e uma origem na allowlist, a decisão devolve exatamente os dois headers, com o valor e o código de referência; nenhum para outra origem; nenhum para um campo ausente; nenhum com a allowlist vazia
- [x] CA-02: casam host com outra caixa, porta padrão omitida e explícita (`80`/`443`), chamada com caminho, query e fragmento e IPv6 com outra caixa; não casam outro esquema, outra porta, IP contra nome de host, subdomínio, ponto final no host e host não reconhecido pelo `java.net.URI`
- [x] CA-03: as entradas inválidas são recusadas com o motivo, inclusive porta `0`, `65536`, vazia, negativa, não numérica e grande demais (R8, R9) e IPv6 com zone ID (R9), e `https://host/`, `http://[::1]:8080`, `http://[::1]` e as portas `1` e `65535` são aceitas
- [x] Core sem dependência nova, e a suíte de arquitetura verde
- [x] `.\gradlew.bat check` executado com sucesso, com o comando e o resultado registrados abaixo

## Comments

### 2026-12-12: implementação

Seam 2, combinado com o mantenedor: `FieldPropagationTest`, unitário no core, só pelo `api` de `propagation`. O código HMAC de referência de `12345678901` é o mesmo da SPEC-003, calculado com `openssl` (`09a2fc99613b0664f447bf48aeb37f33`).

**`api` decidido neste ticket** (`propagation.api`, no padrão de `security.api`):
- `PropagationDestination.parse(String)` devolve `DestinationParsing`, selado: `Valid(PropagationDestination)` ou `Invalid(DestinationRejectionReason)`. O motivo nunca traz a entrada, que pode ter credenciais.
- `DestinationRejectionReason`: `BLANK`, `MALFORMED`, `MISSING_SCHEME`, `UNSUPPORTED_SCHEME`, `MISSING_HOST`, `UNRECOGNIZED_HOST`, `INVALID_PORT`, `HAS_CREDENTIALS`, `HAS_PATH`, `HAS_QUERY`, `HAS_FRAGMENT`. O starter (ticket 06) transforma o motivo na mensagem que nomeia a propriedade.
- `FieldPropagation.of(Map<String, String> outboundHeaders, List<PropagationDestination> destinations)`, com o header de saída de cada campo pelo nome do campo, e `headersFor(ExecutionContext, URI)`, que devolve um mapa imutável header → valor protegido.
- A origem é interna (esquema e host em minúsculas, porta efetiva). Uma URI de chamada sem host reconhecido ou com esquema fora de `http`/`https` não casa com nada.
- O componente não sabe de `MASK` nem de headers proibidos, que ficam no bind do starter. Recusa, com `IllegalArgumentException`, header de saída repetido (sem distinguir caixa) e nome de campo fora do kebab-case, e argumentos nulos com `NullPointerException` que nomeia o argumento (atualizado na revisão de 2026-12-12).

Vermelhos:
- `givenFieldsWithOutboundHeaders_whenHeadersAreRequestedForAnAllowlistedOrigin_...` (CA-01): compilação, sem o `api`.
- `givenAllowlistedOrigin_whenTargetHasTheSameOriginWrittenDifferently_...` (CA-02): 7 dos 9 casos falharam (caixa do host, porta padrão nos dois sentidos e nos dois esquemas, IPv6 com outra caixa) antes da normalização.
- `givenInvalidEntry_whenItIsParsed_...` e `givenOriginWithRootPathOrIpv6Literal_...` (CA-03): compilação, sem `Invalid` e sem o enum de motivos.

Testes que passaram de primeira, provados por mutação. O código foi restaurado depois de cada mutação, e o teste voltou a passar:

| Mutação | Testes que falharam |
|---|---|
| M1: allowlist ignorada (`if (true)`) | `givenEmptyAllowlist_...`, `givenFieldsWithOutboundHeaders_whenHeadersAreRequestedForAnotherOrigin_...` |
| M2: campo ausente gravado com valor vazio | `givenFieldWithOutboundHeaderAbsentFromContext_...` |
| M3: esquema ignorado na origem | não casa: `https://localhost:8081` × `http://localhost:8081/a` |
| M4: porta ignorada | não casa: `http://localhost:8081` × `http://localhost:8082/a` |
| M5: subdomínio aceito (`endsWith`) | não casa: `https://api.example` × `https://internal.api.example/a` |
| M6: ponto final do host removido | não casa: `https://api.example` × `https://api.example./a` |
| M7: chamada sem host reconhecido casa | não casa: `http://localhost:8081` × `http://my_host:8081/a` |
| M8: host resolvido por DNS | não casa: `http://localhost:8081` × `http://127.0.0.1:8081/a` |

Ramos da validação, cujo vermelho foi só de compilação, também provados por mutação:

| Mutação | Testes que falharam |
|---|---|
| M9: credenciais aceitas | `"http://user:secret@localhost:8080" é recusada: HAS_CREDENTIALS` |
| M10: qualquer caminho aceito | `"http://localhost:8080/api" é recusada: HAS_PATH` |
| M11: caminho `/` recusado | `"https://host/" é aceita` |

Um tropeço: a primeira versão da M6 usava uma expressão regular com escape que não compilou; foi refeita sem regex, e o teste falhou como acima.

```
.\gradlew.bat check --rerun-tasks
BUILD SUCCESSFUL in 25s
440 testes (408 anteriores + 32 de FieldPropagationTest), 0 falhas, 0 erros, 0 ignorados
```

### Correções da revisão de código (2026-12-12)

Dois achados do `/code-review`, corrigidos com o mantenedor de acordo, no seam 2 (`api` de `propagation`), com vermelho de TDD:

| Achado | Teste novo | Vermelho observado | Correção |
|---|---|---|---|
| Entrada com credenciais e host não reconhecido saía como `UNRECOGNIZED_HOST` | linha `"http://user:secret@my_host:8080" é recusada: HAS_CREDENTIALS` no CA-03 | `expected: Invalid[reason=HAS_CREDENTIALS] but was: Invalid[reason=UNRECOGNIZED_HOST]` | credenciais verificadas pela autoridade (`@`), antes do host |
| Dois campos com o mesmo header de saída davam resultado não determinístico ou header duplicado | `givenTwoFieldsWithTheSameOutboundHeader_whenPropagationIsCreated_thenItIsRejected` (`X-Order-Id`/`X-Order-Id` e `X-Order-Id`/`x-order-id`) | `Expecting code to raise a throwable.` nos dois casos | `FieldPropagation.of` recusa com `IllegalArgumentException`, sem distinguir caixa; o core não depende só da validação do starter (ticket 06) |

A M9 continua coberta: a linha `http://user:secret@localhost:8080` passa pela nova verificação.

```
.\gradlew.bat check
exit=0 (BUILD SUCCESSFUL)
```

Achado 1 (porta fora de 1 a 65535 aceita como origem válida): decidido pelo mantenedor como R8 do grilling, ver abaixo.

### Porta da origem (R8, 2026-12-12)

O mantenedor escolheu recusar no core a porta fora de 1 a 65535 (opção A). A spec ganhou a regra no RF-05, no RF-09 e no CA-03.

- Teste: linhas `http://localhost:0` e `http://localhost:65536` → `INVALID_PORT` no CA-03. Antes, só a constante `INVALID_PORT` foi criada, para que o vermelho fosse de comportamento, e não de conversão do CSV: `expected: Invalid[reason=INVALID_PORT] but was: Valid[...]` nos dois casos.
- Correção: `PropagationDestination` recusa `getPort() == 0` ou `> 65535`, depois da verificação do host; a porta omitida (`-1`) continua aceita.
- Os limites aceitos (`http://localhost:1` e `http://localhost:65535`) passaram de primeira e foram provados por mutação, com o código restaurado depois de cada uma:

| Mutação | Testes que falharam |
|---|---|
| M12: `== 0` trocado por `== 1` | `"http://localhost:1" é aceita`, `"http://localhost:0" é recusada: INVALID_PORT` |
| M13: `> 65535` trocado por `>= 65535` | `"http://localhost:65535" é aceita` |

```
.\gradlew.bat check
exit=0 (BUILD SUCCESSFUL); FieldPropagationTest com 39 casos
```

### Ajustes da revisão do ticket (2026-12-12)

Revisão em dois eixos (standards e spec) e um `/code-review`. Pacote aceito pelo mantenedor; R9 registrado no grilling e na spec (RF-05, RF-09, CA-03). Seam 2, com vermelho de TDD em cada item:

| Item | Teste | Vermelho observado | Correção |
|---|---|---|---|
| Porta malformada recusada com o motivo errado | CA-03: `:99999999999`, `:-5`, `:abc`, `my_host:abc` → `INVALID_PORT`; `localhost:` → `INVALID_PORT` | quatro com `but was: Invalid[reason=UNRECOGNIZED_HOST]`, a porta vazia com `but was: Valid` | porta lida do texto da autoridade (depois do último `:`, fora dos colchetes do IPv6), antes do host; substitui a verificação por `getPort()` |
| IPv6 com zone ID aceito | CA-03: `http://[fe80::1%25eth0]:8080` → `UNRECOGNIZED_HOST` | `but was: Valid[...]` | host com `%` recusado |
| Nome de campo fora do kebab-case aceito | `givenFieldNameOutsideKebabCase_whenPropagationIsCreated_thenItIsRejected` | `Expecting code to raise a throwable.` | `FieldPropagation.of` aplica a regra de nome do `ExecutionContext` |
| Nulos sem validação | `givenNullArguments_whenPropagationIsUsed_thenFailsNamingTheArgument` | `Expecting message to be: "outboundHeaders"` (só a primeira asserção; as demais provadas por mutação) | `requireNonNull` em `of` (argumentos e header) e em `headersFor` |

Também: bloco `// given` nos dois testes parametrizados de CA-03 e o teste de entradas aceitas renomeado para `givenValidOriginAtTheEdgeOfTheRules_whenItIsParsed_thenItIsAccepted`, com o caso `http://[::1]` (IPv6 sem porta), que faltava para provar a regra dos colchetes.

Mutações, com o código restaurado depois de cada uma:

| Mutação | Testes que falharam |
|---|---|
| M14: porta mínima 2 | `"http://localhost:1" é aceita` |
| M15: porta máxima 65534 | `"http://localhost:65535" é aceita` |
| M16: colchetes do IPv6 ignorados na leitura da porta | `"http://[::1]" é aceita` |
| M17 a M20: sem `requireNonNull` de `destinations`, do header, de `context` e de `target` (uma por vez) | `givenNullArguments_whenPropagationIsUsed_thenFailsNamingTheArgument` em cada uma |

Um tropeço: a primeira M16 deixou um parêntese sobrando, não compilou, e o resultado lido era o da rodada anterior; foi refeita depois de acrescentar `http://[::1]`, e falhou como acima. A M12 e a M13 da R8 ficaram obsoletas com a troca da verificação; a M14 e a M15 provam os mesmos limites no código novo.

Decisões do mantenedor depois da revisão: o §4 da arquitetura é atualizado neste ticket (ver abaixo); a duplicação de `http`/`https` em `PropagationDestination` é removida (ver abaixo).

```
.\gradlew.bat check
exit=0 (BUILD SUCCESSFUL); FieldPropagationTest: 48 testes, 0 falhas, 0 erros
```

### §4 da arquitetura (2026-12-12)

O mantenedor decidiu atualizar o §4 neste ticket, pela regra "componente novo → atualizar esta tabela no mesmo ticket". A linha de `propagation` deixa de citar `PropagationPolicy` e registra o `api` real (`FieldPropagation`, `PropagationDestination`, `DestinationParsing`, `DestinationRejectionReason`) e a responsabilidade. O ticket 08 fica com a linha de `integration.restclient` no §4, o §5 e o §7.

### Esquemas e portas padrão num só lugar (2026-12-12)

O mantenedor aprovou remover a duplicação: a validação (`rejectionOf`, `UNSUPPORTED_SCHEME`) e a origem (`Origin.of`) listavam `http` e `https` cada uma por si, e uma mudança só numa delas faria o `orElseThrow()` de `parse` estourar. Agora as duas leem um único mapa privado, `DEFAULT_PORTS = Map.of("http", 80, "https", 443)`. Refatoração sem mudança de comportamento, sem teste novo; os testes existentes ficaram verdes antes e depois:

```
.\gradlew.bat check   (antes)  exit=0
.\gradlew.bat check   (depois) exit=0; FieldPropagationTest: 48 testes, 0 falhas, 0 erros
```
