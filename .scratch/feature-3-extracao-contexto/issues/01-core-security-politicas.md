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

- [x] CA-01: `ALLOW` devolve o valor; `MASK` devolve `***` mais os 4 últimos caracteres com 8 ou mais caracteres e `***` com 7 ou menos (limites de 7 e 8 testados); `HMAC` devolve exatamente o código de referência, com 32 caracteres hexadecimais minúsculos; `DROP` não produz valor; o mesmo valor gera o mesmo código com a mesma chave e códigos diferentes com chaves diferentes
- [x] CA-02: para `ALLOW` e `MASK`, espaço interno, `@`, 129 caracteres, CR/LF e tabulação são recusados; para `HMAC`, `a b@c.com` e 256 caracteres são aceitos, e 257 caracteres, CR/LF e tabulação são recusados; cada recusa nomeia o motivo, não produz valor e não contém o valor recebido; vazio e só espaços contam como ausentes
- [x] CA-03: não há construtor nem fábrica pública que crie um `ProtectedValue` a partir de uma `String` sem aplicar uma política
- [x] Suíte de arquitetura verde e `docs/architecture.md` §4 atualizado
- [x] `.\gradlew.bat check` executado com sucesso, com o comando e o resultado registrados abaixo

## Comments

### 2026-12-11: implementação

Seam 2 combinado com o mantenedor: `FieldProtectorTest`, só pelo `security.api`.

- **Interface:** `FieldProtector.withHmacKey(byte[])` (menos de 32 bytes → `IllegalArgumentException`, sem a chave) e `FieldProtector.withoutHmacKey()` (`HMAC` nele → `IllegalStateException`); `protect(FieldPolicy, String)` devolve `FieldProtection`: `Protected(ProtectedValue)`, `Absent` (`DROP`, vazio ou só espaços) ou `Rejected(FieldRejectionReason)`.
- **Motivos:** `FieldRejectionReason` (`CONTROL_CHARACTER`, `TOO_LONG`, `INVALID_FORMAT`), próprio do `security`. `ALLOW` e `MASK` usam `CorrelationIdFormat` e traduzem o motivo; `REPEATED` fica com a leitura de header (ticket 05).
- **Códigos de referência:** calculados com `openssl dgst -sha256 -hmac` (OpenSSL 3.5.8), com duas chaves fictícias de 32 bytes ASCII, e registrados como literais.
- **CA-03 provado por mutação:** o teste passa sem mutação e falha com o construtor de `ProtectedValue` público e com uma fábrica `public static ProtectedValue of(String)`; o código foi restaurado depois.
- **`docs/architecture.md` §4:** a linha de `security` cita o `api` real.

```
.\gradlew.bat check --rerun-tasks
BUILD SUCCESSFUL in 22s
251 testes (217 anteriores + 34 de FieldProtectorTest), 0 falhas, 0 erros, 0 ignorados
```

### Correções da revisão (`/code-review` sobre as alterações não commitadas, 2026-12-11)

Os sete achados foram aceitos pelo mantenedor. Cada correção com comportamento observável ganhou primeiro um caso que falhava no `FieldProtectorTest`; foram 11 casos vermelhos antes das correções.

1. **`switch` sem `default`:** `protect` lista `ALLOW`, `MASK`, `HMAC` e `DROP`, e o `DROP` lança `IllegalStateException`, porque é tratado antes. Uma política nova não compila sem decidir como protegê-la. Não tem caso de teste, porque é uma garantia de compilação.
2. **Argumentos nulos:** `Objects.requireNonNull` na política e no valor, no início de `protect`. Cinco casos, entre eles `protect(null, "a b")`, que devolvia `Rejected`, e `protect(DROP, null)`, que devolvia `Absent`.
3. **HMAC sem chave:** a ausência de chave é recusada antes da validação, com qualquer valor. Quatro casos (vazio, só espaços, tabulação e 257 caracteres), que antes devolviam `Absent` ou `Rejected`.
4. **`ProtectedValue`:** ganhou `equals` e `hashCode` pelo valor protegido.
5. **Esta caixa do `check`:** marcada com o resultado abaixo, rodado nesta sessão.
6. **Limite do HMAC em caracteres:** a contagem usa `codePointCount`, como diz o RF-03, e não `length()`. 256 emojis, que somam 512 unidades UTF-16, são aceitos; 257 são recusados como `TOO_LONG`.
7. **Surrogate sem par:** é recusado como `INVALID_FORMAT` no `HMAC`, porque nos bytes UTF-8 viraria `?`, e `"ab\uD800"` teria o mesmo código de `"ab?"`. Esclarece o RF-03, com a autorização do mantenedor. `ALLOW` e `MASK` já recusavam esse caso pelo formato ASCII.

```
.\gradlew.bat check --rerun-tasks
BUILD SUCCESSFUL in 17s
265 testes (251 anteriores + 14 novos em FieldProtectorTest), 0 falhas, 0 erros, 0 ignorados
```
