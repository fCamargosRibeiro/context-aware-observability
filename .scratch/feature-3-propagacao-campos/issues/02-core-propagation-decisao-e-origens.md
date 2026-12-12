# 02: `propagation` no core: decisão e origens

**Spec:** SPEC-004 · **CAs:** CA-01, CA-02, CA-03 · **RF/RNF:** RF-01, RF-02, RF-04, RF-05, RF-09 (entradas da allowlist), RNF-01, RNF-02, RNF-04 · **ADR:** ADR-0001, ADR-0011, ADR-0012

**What to build:** O componente `propagation` do core, sem Spring, decide quais campos de contexto seguem numa chamada de saída:
- **Configuração:** os campos com header de saída e a allowlist de origens. Uma entrada inválida é recusada com o motivo, sem aceitar a configuração: sem esquema `http`/`https`, sem host (inclusive um host que o `java.net.URI` não reconhece, como com `_`), com caminho além de `/`, query, fragmento ou credenciais, ou em branco. `https://host/` e `http://[::1]:8080` são aceitas.
- **Decisão:** para um `ExecutionContext` e uma `java.net.URI` de destino, devolve os pares header/valor dos campos com header de saída presentes no contexto, só se a origem da URI está na allowlist. O valor é o valor protegido do contexto (`field`), nunca outro.
- **Casamento das origens (RF-05, R4):** esquema; host sem distinguir caixa, inclusive um IPv6 literal entre colchetes, sem normalizar a forma do endereço; porta, com a porta padrão do esquema contando como explícita. Caminho, query e fragmento da chamada não contam. Sem curinga, sem DNS e sem normalizar o ponto final do host. Uma chamada cujo host o `java.net.URI` não reconhece não leva campos.

O nome e a forma dos tipos são decididos neste ticket, e o §4 da arquitetura registra o `api` real no ticket 08. Este ticket não sabe nada de `MASK`, headers proibidos nem repetição de header de saída: essas regras ficam no bind do starter (ticket 06).

Seam 2 (unitário no core). Os códigos HMAC esperados são literais de referência, calculados fora da biblioteca, como na SPEC-003.

**Blocked by:** None (can start immediately)

**Status:** ready-for-agent

- [ ] CA-01: com um campo `ALLOW` e um `HMAC` com header de saída, um sem header de saída e uma origem na allowlist, a decisão devolve exatamente os dois headers, com o valor e o código de referência; nenhum para outra origem; nenhum para um campo ausente; nenhum com a allowlist vazia
- [ ] CA-02: casam host com outra caixa, porta padrão omitida e explícita (`80`/`443`), chamada com caminho, query e fragmento e IPv6 com outra caixa; não casam outro esquema, outra porta, IP contra nome de host, subdomínio, ponto final no host e host não reconhecido pelo `java.net.URI`
- [ ] CA-03: as entradas inválidas são recusadas com o motivo, e `https://host/` e `http://[::1]:8080` são aceitas
- [ ] Core sem dependência nova, e a suíte de arquitetura verde
- [ ] `.\gradlew.bat check` executado com sucesso, com o comando e o resultado registrados abaixo

## Comments
