# 07: Exemplo `payment-service` e README

**Spec:** SPEC-001 · **CAs:** CA-24 · **RF/RNF:** RF-13, RF-07, RF-08, RNF-02 · **ADR:** ADR-0006

**What to build:** Um avaliador da POC sobe o `samples/payment-service` e faz a chamada documentada no README a um endpoint com dados fictícios de Pix. A linha de log formatada mostra o mesmo Correlation ID que ele recebe no header da resposta. Chaves de domínio existem só no exemplo, nunca na biblioteca.

O README documenta:
- instalação;
- as cinco propriedades com seus padrões;
- o comportamento de borda (padrão: ignora o ID recebido);
- a preservação de um ID válido em serviço interno (`trust-inbound=true`);
- a limitação ao processamento síncrono.

Atualizar o `docs/architecture.md` §4 se algum pacote divergir da tabela.

**Blocked by:** 02 (Confiança em IDs recebidos e diagnóstico de rejeição), 05 (Configuração: nomes customizados, validação, desligamento e metadata)

**Status:** ready-for-agent

- [ ] CA-24: com o formato de log do exemplo, a chamada do README produz uma linha do endpoint com o mesmo Correlation ID do header da resposta
- [ ] O README cobre instalação, propriedades, borda × serviço interno e a limitação ao processamento síncrono
- [ ] Nenhuma chave de domínio fora de `samples/` (a revisão confirma)
- [ ] `docs/architecture.md` §4 coerente com os pacotes reais
- [ ] `.\gradlew.bat check` executado com sucesso, sem regressão

## Evidências

_(preencher na implementação)_

## Comments
