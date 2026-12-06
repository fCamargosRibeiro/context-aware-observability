# 02: Confiança em IDs recebidos e diagnóstico de rejeição

**Spec:** SPEC-001 · **CAs:** CA-02, CA-03, CA-04, CA-05, CA-06 · **RF/RNF:** RF-02, RF-03, RF-04, RF-05, RF-06, RNF-06 · **ADR:** ADR-0005

**What to build:** Com `context-aware.correlation.trust-inbound=true`, um serviço interno mantém o Correlation ID recebido no header, quando ele é válido: um único valor que casa integralmente com `[A-Za-z0-9._-]{1,128}`, preservado com a grafia exata. Fora disso:
- header ausente, ou com um único valor vazio ou só com espaços ASCII: gera um UUID sem diagnóstico;
- dois ou mais valores (mesmo iguais ou vazios), formato inválido, mais de 128 caracteres, caractere de controle, tabulação, CR/LF ou espaços nas pontas: gera um UUID novo e emite **um único** evento DEBUG com o motivo e o novo `correlationId`, **nunca** com o valor recebido.

A quantidade de valores é verificada antes do conteúdo. O `CorrelationIdResolver` do core devolve o ID e o resultado (aceito, gerado por ausência, gerado por rejeição com motivo, gerado por desconfiança).

**Blocked by:** 01 (Tracer bullet: Correlation ID gerado em toda requisição)

**Status:** ready-for-agent

- [ ] CA-02: com `X-Correlation-Id: abc-123.X_9` e confiança ligada, os logs e a resposta usam exatamente `abc-123.X_9`
- [ ] CA-03: com confiança ligada e valor inválido (` AbC-9 `, 129 caracteres, controle, tab, CR/LF), o resolver retorna um UUID novo e o motivo (seam 2). Na borda HTTP, a resposta e os eventos usam o mesmo UUID novo, há exatamente um DEBUG com o motivo e o novo ID, e o valor rejeitado não aparece em nenhum evento do starter
- [ ] CA-04: um valor válido de 128 caracteres é aceito exatamente como recebido (seam 2)
- [ ] CA-05: um único valor vazio ou só com espaços ASCII gera um UUID, sem DEBUG de rejeição
- [ ] CA-06: dois valores (distintos, iguais ou ambos vazios) geram um UUID novo e um único DEBUG com o motivo de repetição, sem os valores recebidos
- [ ] `.\gradlew.bat check` executado com sucesso, sem regressão nos CAs do ticket 01

## Evidências

_(preencher na implementação)_

## Comments
