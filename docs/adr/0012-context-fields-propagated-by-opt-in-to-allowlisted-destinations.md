---
status: accepted
---

# Campos de contexto são propagados por opt-in e só para destinos de uma allowlist

Um campo de contexto só segue nas chamadas de saída quando duas decisões explícitas existem na configuração:

- o campo tem um header de saída no registro central (`context-aware.fields.<nome>.outbound-header`);
- a origem da chamada (esquema, host e porta) está na allowlist global `context-aware.propagation.field-destinations`, vazia por padrão.

O valor enviado é o valor protegido que está no contexto de execução (ADR-0011): o valor em claro de um campo `ALLOW` ou o código de um campo `HMAC`. Um campo `MASK` não pode ter header de saída. O interceptor único do `RestClient` (ADR-0002) grava os headers, preserva um header que a aplicação já tenha definido na chamada, como no ADR-0009, e nunca remove nada. A decisão do que propagar fica no componente `propagation` do core, sem Spring. Um campo nunca chega a uma origem fora da allowlist, nem por redirecionamento: com a propagação de campos ativa (a propagação ligada, pelo menos um header de saída e a allowlist com pelo menos uma origem), o starter configura o `RestClient.Builder` auto-configurado para não seguir redirecionamentos, e um 3xx volta para a aplicação. A garantia cobre as fábricas de requisição que o starter configura; com uma fábrica definida pela aplicação, o redirecionamento é responsabilidade dela.

O Correlation ID não muda: continua indo a todos os destinos (ADR-0008).

**Por quê:** um identificador de negócio enviado a outro serviço, e sobretudo a um parceiro, é uma decisão de compartilhamento de dados, e o discovery pede "allowlist do que é propagado, de preferência por destino. Nada de propagar tudo." O Correlation ID é um identificador técnico, gerado pelo próprio fluxo, que serve justamente para correlacionar com parceiros. Pelo driver "segurança por padrão", sem configuração nenhum campo sai.

**Considered Options:**

- **Propagar todos os campos extraídos, com `DROP` para excluir:** rejeitada. Mistura a decisão de logar com a de enviar, e um campo novo passaria a sair sem decisão.
- **Uma lista separada de campos propagados:** rejeitada. Espalha a decisão sobre um campo por dois lugares da configuração.
- **Propagar o valor original, relido da fonte, ou uma política de saída diferente da de log:** rejeitada. Reabre um caminho em que o valor bruto sai do serviço, que o ADR-0011 fechou.
- **Allowlist por campo:** rejeitada por ora. A configuração cresceria com a quantidade de campos, e o caso comum (os serviços internos) se repetiria em todos. Pode ser acrescentada depois sem quebrar a global.
- **Curingas de subdomínio, só o host ou prefixo de URL:** rejeitadas. Um curinga autoriza serviços que ainda não existem; só o host deixa sair em `http` o que foi autorizado em `https`; casar caminhos é frágil e destino é uma decisão sobre o serviço, não sobre a rota.
- **Desligar o redirecionamento só nas chamadas que levam campos:** rejeitada. Em fábricas como a do JDK, a regra de redirecionamento é do cliente inteiro, e cada fábrica a expõe de um jeito; a garantia dependeria da fábrica.
- **Recusar na inicialização uma configuração que segue redirecionamentos:** rejeitada. Joga o trabalho a cada usuário, e a inicialização não enxerga uma fábrica configurada no código.
- **Documentar o redirecionamento como limitação:** rejeitada. Um campo chegaria a um destino que ninguém autorizou.
- **Allowlist também para o Correlation ID:** rejeitada. Mudaria o comportamento das features 1 e 2 sem caso concreto, e contraria o motivo do ADR-0008.

**Consequências:**

- Propagar um campo exige dois passos na configuração. Com a allowlist vazia, um campo com header de saída não sai para nenhum destino, sem aviso.
- O serviço chamado recebe o valor com um campo de header da SPEC-003 e deve declará-lo com `ALLOW`, porque ele já chega protegido. Reaplicar `HMAC` quebraria a correlação.
- **Risco aceito:** o serviço chamado não distingue um valor protegido de um valor em claro. O seu campo `ALLOW` aceita o que chegar no header, de qualquer chamador: quem chamar o serviço direto com o dado em claro o leva ao log. A biblioteca não cria uma política de recebimento nem marca os headers propagados. O README alerta e recomenda aceitar o header só de chamadas da rede interna.
- Um header de saída não pode ser uma credencial, o header de correlação, um header de tracing ou um header de controle da conexão e do corpo (como `Host`, `Content-Length` e `Content-Type`), não pode se repetir entre campos e não pode constar no baggage do tracing com a propagação ligada.
- Com a propagação de campos ativa, as chamadas do builder auto-configurado deixam de seguir redirecionamentos para qualquer destino, inclusive fora da allowlist; a aplicação passa a tratar o 3xx. O spike da SPEC-004 confirma o ponto de extensão no Boot 4.1.3 antes da implementação; se não houver um, esta decisão é revista.
- O código HMAC só é o mesmo entre serviços que o calculam com a mesma chave; um serviço que só recebe o código, com `ALLOW`, não precisa da chave.
