---
status: accepted
---

# Política de confiança do Correlation ID recebido

Um ID recebido só é aceito se:

- casar com o formato permitido (padrão: UUID ou `[A-Za-z0-9._-]{1,128}`);
- não tiver caracteres de controle nem quebras de linha;
- a configuração confiar em IDs vindos de fora.

Senão, a biblioteca gera um novo UUID. Existe uma opção para nunca confiar em IDs externos, para serviços de borda. `traceId` e `transactionId` nunca são usados como fallback.

**Por quê:** um header de correlação aceito sem validação vira vetor de injeção em logs e de spoofing de rastreabilidade.

> **Nota (2026-12-07):** a regra de formato vale também para o Correlation ID definido pela aplicação na API do core (`ExecutionContext.withCorrelationId`). Lá, em vez de gerar um UUID, um valor fora da regra é recusado com exceção, porque é um erro de programação, e não uma entrada externa. Sem isso, um escopo aberto pela aplicação levaria o valor sem validação ao MDC e ao header das chamadas de saída (SPEC-002, RF-10). A confiança (`trust-inbound`) continua valendo só para IDs recebidos.
