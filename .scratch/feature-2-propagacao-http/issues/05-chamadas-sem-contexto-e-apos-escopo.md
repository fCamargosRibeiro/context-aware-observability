# 05: Chamadas sem contexto, escopo manual e chamada após o fim do escopo

**Spec:** SPEC-002 · **CAs:** CA-04, CA-05 · **RF/RNF:** RF-02, RF-03, RF-08 · **ADR:** ADR-0009

**What to build:** Sem Correlation ID no contexto, a chamada segue sem o header e sem log, mesmo com um span de tracing ativo (terceira linha da tabela do ADR-0009).
- Código fora de requisição (job, thread própria) chama sem header; ao abrir um escopo pela API do core com um ID próprio, esse ID é propagado.
- Uma chamada feita depois que o filtro de correlação fechou o escopo da requisição, ainda dentro do span HTTP de entrada, sai sem o header de correlação e mantém o trace no `traceparent`.

Na suíte de componente:
- o CA-04 executa o código fora de requisição numa thread própria da fixture;
- o CA-05 reaproveita a fixture `ObservationProbeConfiguration`, que envolve o filtro real de observação HTTP, para fazer a chamada depois da saída do filtro de correlação, ainda dentro do span.

**Blocked by:** 03 (Tracer bullet)

**Status:** ready-for-agent

- [ ] CA-04: fora de requisição e de escopo, com tracing ativo e sem span prévio, o destinatário não recebe o header de correlação e o starter não emite evento; dentro de um escopo `job-1` aberto pela API do core, recebe exatamente `job-1`
- [ ] CA-05: com o span HTTP de entrada ainda ativo depois do fechamento do escopo da requisição, a chamada chega sem o header de correlação e com `traceparent` do mesmo trace da entrada
- [ ] `.\gradlew.bat check` executado com sucesso, sem regressão

## Comments
