# 01: Spike: redirecionamento no `RestClient` do Boot 4.1.3

**Spec:** SPEC-004 · **RF:** RF-07 · **Decisões:** S4.13, R3, R7 · **ADR:** ADR-0012

**What to build:** Um experimento descartável que confirma, no Spring Boot 4.1.3, o ponto de extensão do mecanismo decidido no R7: com a propagação de campos ativa, o starter configura o `RestClient.Builder` auto-configurado para não seguir redirecionamentos, e um 3xx volta para a aplicação. O código fica em `.scratch/`, como os spikes da feature 2, e não deixa teste no projeto.

**Como observar:** um `RestClient` criado pelo builder auto-configurado chama um servidor HTTP local (origem A) que responde 3xx para uma segunda origem local (B). Um interceptor de teste grava um header fictício, como o starter fará com os campos. Em B, registrar se a requisição chegou e com quais headers. Usar só valores de teste.

**Perguntas a responder:**
1. Como o starter aplica "não seguir redirecionamento" ao builder auto-configurado, sem mudar um builder montado à mão (por exemplo, um `RestClientCustomizer` que define as configurações da fábrica, ou outro ponto do Boot 4.1.3)?
2. Cada fábrica de requisição disponível no Boot 4.1.3 (JDK `HttpClient`, Apache HttpClient 5, Jetty, Reactor Netty, `HttpURLConnection`) respeita essa configuração? Registrar quais foram ensaiadas e quais ficaram fora por não estarem disponíveis.
3. Sem a configuração, cada fábrica segue o redirecionamento para outra origem? Reenvia a B o header gravado pelo interceptor?
4. O que acontece quando a aplicação define a própria fábrica com `builder.requestFactory(...)` depois da customização do starter?
5. Qual fábrica o `payment-service` usa por padrão?

**Saída:** registrar abaixo as versões efetivas, as propriedades, o comando de reprodução e, por pergunta, o que foi observado. Se não houver ponto de extensão que cumpra o R7, a decisão volta ao mantenedor antes dos tickets 07 e 08, e a spec só muda com a autorização dele. Uma limitação reproduzida também é resultado do spike.

**Blocked by:** None (can start immediately)

**Status:** ready-for-agent

- [ ] As cinco perguntas respondidas com evidência (versões, comando de reprodução, observações por fábrica)
- [ ] Ponto de extensão confirmado, ou a decisão devolvida ao mantenedor com as evidências
- [ ] Lista das fábricas que o ticket 07 deve cobrir no CA-11

## Comments
