# 01: Core `security`: validação, políticas e `ProtectedValue`

**Spec:** SPEC-003 · **CAs:** CA-01, CA-02, CA-03 · **RF/RNF:** RF-03, RF-04, RF-05, RNF-01, RNF-04 · **ADR:** ADR-0004 (acréscimo de 2026-12-10), ADR-0011

**What to build:** O componente `security` nasce no core, sem Spring, com o `api` que valida um valor bruto e aplica uma política:
- a enumeração `FieldPolicy` (`ALLOW`, `MASK`, `HMAC`, `DROP`);
- o tipo `ProtectedValue`, que só pode ser criado pela aplicação de uma política (sem construtor nem fábrica pública a partir de `String`);
- o ponto de entrada que recebe a política, o valor bruto e, quando houver, a chave do HMAC em bytes, e devolve um de três resultados: valor protegido, ausência por `DROP` ou recusa com motivo. O nome e a forma desse ponto de entrada são decididos aqui.

Regras (RF-03 e RF-04):
- `ALLOW` e `MASK` validam com `CorrelationIdFormat` de `correlation.api`, sem duplicar a regra;
- `HMAC` aceita de 1 a 256 caracteres sem caractere de controle;
- vazio ou só espaços contam como ausentes;
- `MASK`: `***` mais os 4 últimos caracteres, ou só `***` com menos de 8;
- `HMAC`: HMAC-SHA256 com `javax.crypto` sobre os bytes UTF-8 do valor, hexadecimal minúsculo dos 16 primeiros bytes.

Nenhum motivo, exceção ou `toString` contém o valor bruto ou a chave.

Seam 2 (unitário no core). O código HMAC de referência é calculado fora da biblioteca (por exemplo, `openssl dgst -sha256 -hmac`) e registrado como literal no teste.

`docs/architecture.md` §4: a linha de `security` passa a citar `ProtectedValue`. A suíte de arquitetura continua verde com o novo componente.

**Blocked by:** None (can start immediately)

**Status:** ready-for-agent

- [ ] CA-01: `ALLOW` devolve o valor; `MASK` devolve `***` mais os 4 últimos caracteres com 8 ou mais caracteres e `***` com 7 ou menos (limites de 7 e 8 testados); `HMAC` devolve exatamente o código de referência, com 32 caracteres hexadecimais minúsculos; `DROP` não produz valor; o mesmo valor gera o mesmo código com a mesma chave e códigos diferentes com chaves diferentes
- [ ] CA-02: para `ALLOW` e `MASK`, espaço interno, `@`, 129 caracteres, CR/LF e tabulação são recusados; para `HMAC`, `a b@c.com` e 256 caracteres são aceitos, e 257 caracteres, CR/LF e tabulação são recusados; cada recusa nomeia o motivo, não produz valor e não contém o valor recebido; vazio e só espaços contam como ausentes
- [ ] CA-03: não há construtor nem fábrica pública que crie um `ProtectedValue` a partir de uma `String` sem aplicar uma política
- [ ] Suíte de arquitetura verde e `docs/architecture.md` §4 atualizado
- [ ] `.\gradlew.bat check` executado com sucesso, com o comando e o resultado registrados abaixo

## Comments
