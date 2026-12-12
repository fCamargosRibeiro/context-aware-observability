# context-aware-observability

Biblioteca que gerencia o contexto de execução de uma requisição (identificadores técnicos e de negócio autorizados), projeta esse contexto nos logs e o propaga com segurança para outros serviços.

## Contexto

**Contexto de execução**:
O conjunto de valores (técnicos e de negócio) que a biblioteca associa à unidade de trabalho em andamento. É a fonte de verdade; o MDC é só uma projeção dele.
_Avoid_: MDC, contexto MDC, contexto de log

**Escopo de contexto**:
O intervalo em que um contexto de execução está ativo. Ao terminar, restaura o contexto que existia antes, inclusive em caso de exceção ou de escopos aninhados.
_Avoid_: sessão, bloco MDC

## Identificadores

**Correlation ID**:
Identifica um fluxo lógico que atravessa vários serviços. Cada serviço o recebe, o mantém e o repassa.
_Avoid_: request ID, trace ID, transaction ID

**Request ID**:
Identifica uma única requisição recebida por um serviço. Não é um Correlation ID.
_Avoid_: correlation ID

**Trace ID**:
Identifica um trace distribuído, sob responsabilidade do Micrometer Tracing. A biblioteca nunca o gera nem o sobrescreve.
_Avoid_: correlation ID

**Span ID**:
Identifica uma operação dentro de um trace, sob responsabilidade do Micrometer Tracing.

**Identificador de negócio**:
Valor do domínio da aplicação (por exemplo, `endToEndId` no Pix). A biblioteca não conhece nenhum; ele vem da configuração ou das annotations da aplicação.
_Avoid_: transaction ID (como sinônimo de Correlation ID)

## Propagação

**Propagação**:
Levar valores autorizados do contexto de execução para as chamadas de saída de um serviço. Na feature 2, só o Correlation ID.
_Avoid_: repasse, forwarding

**Serviço de borda**:
Serviço que recebe chamadas de fora da rede confiável e, por isso, não confia em identificadores recebidos.
_Avoid_: gateway (quando não for um)

**Serviço interno**:
Serviço que só recebe chamadas de outros serviços confiáveis e, por isso, mantém o Correlation ID recebido quando ele é válido.

## Segurança

**Política de campo**:
Regra que decide como um campo autorizado aparece em logs e propagação: `ALLOW`, `MASK`, `HMAC` ou `DROP`. Campo sem política não é extraído.
_Avoid_: hash, anonimização

**Campo de contexto**:
Identificador de negócio declarado na configuração, com um nome e uma política de campo, que a biblioteca extrai de um header ou do body da requisição e guarda no contexto de execução. Campo não declarado não é extraído.
_Avoid_: campo de log, tag, atributo MDC

**Valor protegido**:
O resultado de aplicar a política de campo a um valor validado: o próprio valor (`ALLOW`), a máscara (`MASK`) ou o código HMAC (`HMAC`). É o único valor de campo que o contexto de execução aceita; o valor original não fica guardado.
_Avoid_: valor sanitizado, valor anonimizado, hash
