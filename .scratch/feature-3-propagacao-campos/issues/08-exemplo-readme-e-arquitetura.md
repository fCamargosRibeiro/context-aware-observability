# 08: Exemplo, README e arquitetura

**Spec:** SPEC-004 · **CAs:** CA-17, CA-18 · **RF/RNF:** RF-14, RNF-01, RNF-02, RNF-06 · **ADR:** ADR-0006, ADR-0012 · **Decisões:** S4.8, S4.9, R1, R6

**What to build:**
- **`samples/payment-service`:** o `POST /pix/payments` passa a chamar o `account-service` pelo `RestClient` do builder auto-configurado. `end-to-end-id` (`ALLOW`) e `payer-document` (código `HMAC`) ganham `outbound-header`; `channel-id` e `pix-key`, não. A allowlist tem a origem do `account-service`, de preferência da mesma propriedade da URL base, para o teste com porta aleatória casar sem configuração extra. O `GET` não muda.
- **`samples/account-service`:** declara os dois campos como campos de header com `ALLOW`, sem chave do HMAC, e o formato de log ganha as duas chaves.
- **`PaymentServiceComponentTest`:** ganha o CA-18, com a chave fictícia da SPEC-003.
- **README**, com saídas reais de execução:
  - os dois passos (`outbound-header` e destino) e o padrão seguro;
  - o formato das origens, os casos de borda do R4 e a ausência de curinga;
  - o par de configurações de quem envia e de quem recebe, com o alerta de que reaplicar `HMAC` no serviço chamado quebra a correlação e que o código só é o mesmo entre serviços com a mesma chave;
  - o risco aceito do R1: o campo `ALLOW` do serviço chamado aceita o que chegar no header, de qualquer chamador; recomendar aceitar o header só de chamadas da rede interna;
  - a precedência do header da aplicação; `MASK` sem propagação, e que trocar para `MASK` por variável de ambiente a política de um campo com `outbound-header` impede a inicialização (só `DROP` é seguro);
  - o redirecionamento desligado com a propagação de campos ativa, como o ticket 07 implementou;
  - o campo de header propagado por um serviço de borda como valor declarado pelo cliente;
  - as falhas de inicialização, com mensagens reais;
  - as limitações: clientes não cobertos, threads.
- **`docs/architecture.md`:** §4, `integration.restclient` (a linha de `propagation` foi atualizada no ticket 02, por decisão do mantenedor em 2026-12-12); §5, o fluxo de saída dos campos; §7, o ADR-0012.
- **CA-17:** a suíte de arquitetura cobre `propagation` sem regra nova; provar com uma mutação.
- **RNF-02:** `grep` sem Pix, documento ou conta no código da biblioteca.

**Blocked by:** 04, 05, 06, 07

**Status:** ready-for-agent

- [ ] CA-17: core sem Spring, SLF4J ou transporte, sem ciclos, e `propagation` só usado pelo `api`, com a cobertura provada por mutação
- [ ] CA-18: o `POST` do README mostra, na linha do endpoint do `payment-service` e na do `account-service`, o mesmo `end-to-end-id` e o mesmo código de referência; `channel-id` e `pix-key` não aparecem no `account-service`; nenhuma linha contém o documento nem a chave Pix em claro
- [ ] README com todos os itens acima e saídas reais
- [ ] `docs/architecture.md` §4, §5 e §7 atualizados
- [ ] `.\gradlew.bat check` executado com sucesso, com o comando e o resultado registrados abaixo

## Comments
