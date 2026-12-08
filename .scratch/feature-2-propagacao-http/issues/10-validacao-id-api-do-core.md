# 10: Validação do Correlation ID definido pela API do core

**Spec:** SPEC-002 · **CAs:** CA-18 · **RF/RNF:** RF-10, RNF-01 · **ADR:** ADR-0001, ADR-0005 (nota de 2026-12-07)

**What to build:** Um Correlation ID inválido definido pela aplicação na API do core é recusado quando o contexto é montado. Assim, ele nunca chega ao MDC nem ao header das chamadas de saída.
- `ExecutionContext.withCorrelationId` aplica a regra de formato do ADR-0005: até 128 caracteres de `[A-Za-z0-9._-]`, sem vazio e sem caractere de controle.
- Com `null`, lança `NullPointerException`; com valor fora da regra, `IllegalArgumentException`. A mensagem nomeia o motivo (vazio, caractere de controle, tamanho ou formato) sem repetir o valor.
- A regra é uma só: `context.api` a usa pelo `api` de `correlation.api`, sem duplicar e sem criar ciclo (hoje `correlation` não depende de `context`). Como expô-la no `api` fica para este ticket decidir.
- O interceptor do `RestClient` não muda.

Origem: pendência registrada na revisão do ticket 06.

**Blocked by:** nenhum. Não bloqueia os tickets 07 a 09.

**Status:** ready-for-agent

- [ ] CA-18 (core): IDs válidos (`job-1`, um UUID, 128 caracteres permitidos) montam o contexto. `null`, `""`, `" "`, CR/LF ou tabulação, 129 caracteres e caractere fora do formato (`pedido 123`) falham com a exceção do RF-10. A mensagem nomeia o motivo e não contém o valor, e o contexto ativo na thread continua o anterior
- [ ] CA-18 (seam 1): tentar abrir um escopo com CR/LF antes de uma chamada lança a exceção, e nenhuma chamada chega ao destinatário
- [ ] Suíte de arquitetura sem ciclo nem dependência nova no core (RNF-01)
- [ ] `.\gradlew.bat check` executado com sucesso, sem regressão

## Comments
