# 04: Restauração e isolamento na borda HTTP

**Spec:** SPEC-001 · **CAs:** CA-08, CA-14, CA-15, CA-22, CA-25 · **RF/RNF:** RF-01, RF-07, RF-08, RF-09, RF-10

**What to build:** O Correlation ID de uma requisição nunca sobra para a próxima nem se mistura com o de outra.
- Depois de uma exceção, tratada (4xx via `@ControllerAdvice`) ou não tratada, o contexto externo é restaurado e a resposta traz o header de correlação.
- Num executor de uma thread, uma requisição com ID não contamina a seguinte.
- Um `correlationId` que já estava no MDC antes do filtro volta a valer depois dele, inclusive no caminho de exceção.
- Requisições concorrentes ficam isoladas.
- No servidor embarcado, o 500 final entregue pelo contêiner traz o mesmo ID registrado no evento.
- Os eventos registrados no encaminhamento do contêiner para a página de erro trazem o mesmo ID, sem resolver de novo.

**Blocked by:** 03 (Escopos aninhados pelo `api` do core)

**Status:** ready-for-agent

- [ ] CA-08: com um contexto externo aberto pelo `api` do core, o caso tratado devolve 4xx com o ID registrado no header e o caso não tratado propaga a exceção. Nos dois casos, a leitura pelo `api` do core na mesma thread devolve o contexto externo original
- [ ] CA-14: com confiança ligada e executor de 1 thread, A (`id-a`) e depois B (sem header): os eventos de A usam `id-a`, os de B usam o UUID devolvido a B, e um evento fora de cada requisição fica sem a chave. Com `correlationId=externo` antes do filtro, o evento seguinte fora do filtro volta a `externo`, tanto no término normal quanto no término por exceção
- [ ] CA-15: N requisições concorrentes com IDs distintos, sincronizadas por latch ou barreira com timeout e sem `sleep`: cada evento tem o ID da própria requisição
- [ ] CA-22: no servidor embarcado, uma exceção não tratada resulta em 500 com o mesmo ID do evento registrado
- [ ] CA-25: no servidor embarcado, os eventos registrados no encaminhamento para a página de erro trazem o mesmo `correlationId` do evento do endpoint e do header do 500, com `trust-inbound` desligado e ligado
- [ ] `.\gradlew.bat check` executado com sucesso, sem regressão

## Evidências

_(preencher na implementação)_

## Comments
