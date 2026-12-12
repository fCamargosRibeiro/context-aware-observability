---
status: accepted
---

# Correlation ID em chamadas do RestClient a destinos internos e terceiros

Com a propagação habilitada, o starter envia o Correlation ID do contexto ativo a qualquer destino chamado pelo `RestClient` criado com o `RestClient.Builder` auto-configurado, inclusive terceiros, pelo interceptor único do ADR-0002. A aplicação pode definir o header daquela chamada conforme a F2.7. Identificadores de negócio continuam sujeitos à política de campo e à allowlist de destinos da feature 3.

O objetivo é que serviços e parceiros possam correlacionar o mesmo fluxo. Com `trust-inbound=true`, o ADR-0005 permite preservar valores como `pedido-12345`. A validação verifica o formato, e o texto aceito pode revelar informação do chamador a cada destinatário. O README deve explicitar essa consequência de habilitar a confiança na entrada.

Com `context-aware.propagation.enabled=false`, o starter não instala o interceptor nem faz a verificação de colisão do header (ADR-0009). A recusa da chave do MDC em `correlation.fields` continua, porque protege os logs da entrada. A aplicação mantém o controle dos headers que define e da sua configuração de tracing. Por exemplo, um campo listado pela aplicação em `remote-fields` ainda pode propagar o valor recebido.

**Considered Options:**

- **Allowlist de destinos vazia por padrão:** rejeitada. Obrigaria a abandonar o baggage e usar sempre um interceptor próprio, contrariando o ADR-0002, e o starter não propagaria nada sem configuração.
- **Allowlist de destinos com padrão "todos":** rejeitada. Só teria efeito sem o Micrometer; com ele, a restrição seria ignorada sem aviso.

> **Nota (2026-12-03):** as duas rejeições acima se apoiavam no caminho do baggage. Com o interceptor único do ADR-0002 revisado, uma allowlist de destinos passou a ser tecnicamente viável. A decisão de enviar a todos os destinos continua valendo; a reavaliação dessas justificativas está pendente com o mantenedor.

> **Nota (2026-12-12, com a SPEC-004, aceita em 2026-12-12):** reavaliação encerrada. A allowlist de destinos passa a existir, mas só para os campos de contexto (ADR-0012). O Correlation ID continua indo a todos os destinos, pelo motivo original: permitir que serviços e parceiros correlacionem o mesmo fluxo. As duas justificativas de rejeição acima, que dependiam do baggage, deixam de valer; a decisão se mantém pelo motivo do Correlation ID, não por limitação técnica.
