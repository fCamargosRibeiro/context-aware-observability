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

- [x] As cinco perguntas respondidas com evidência (versões, comando de reprodução, observações por fábrica)
- [x] Ponto de extensão confirmado, ou a decisão devolvida ao mantenedor com as evidências
- [x] Lista das fábricas que o ticket 07 deve cobrir no CA-11

## Comments

### 2026-12-12: execução do spike

**Resultado: o ponto de extensão do R7 existe e funciona nas cinco fábricas.** Aguarda a revisão do mantenedor antes dos tickets 07 e 08.

**Ambiente e reprodução:** Spring Boot 4.1.3 (BOM), Java 25.0.2, Windows 11. Código em `.scratch/feature-3-propagacao-campos/spike/` (descartável, sem teste no projeto).

```
.\gradlew.bat -p .scratch/feature-3-propagacao-campos/spike run
```

**Montagem:** dois servidores locais. A origem A (`http://127.0.0.1:<porta A>`) responde `302` com `Location` para a origem B (`http://127.0.0.1:<porta B>/landing`, outra porta, portanto outra origem). Um `RestClientCustomizer` de teste instala um interceptor que grava `X-Spike-Field: valor-teste` e `X-Correlation-Id: id-teste`, como o starter fará. A fábrica é escolhida com `spring.http.clients.imperative.factory`. Cada linha abaixo é um contexto Spring novo, com um `RestClient` criado pelo builder auto-configurado.

**Mecanismo ensaiado (candidato do R7):** um `RestClientCustomizer` que troca a fábrica do builder por `ClientHttpRequestFactoryBuilder.build(HttpClientSettings.withRedirects(HttpRedirects.DONT_FOLLOW))`, usando os beans `ClientHttpRequestFactoryBuilder` e `HttpClientSettings` do Boot (com `detect()` e `defaults()` como alternativa, como o próprio `RestClientBuilderConfigurer`). O bytecode de `RestClientBuilderConfigurer.configure` confirma a ordem: ele monta a fábrica com `requestFactoryBuilder.build(clientSettings)` e só depois aplica os `RestClientCustomizer`. Por isso o customizador do starter vê e pode trocar a fábrica auto-configurada, preservando as demais configurações do Boot (timeouts, SSL, cookies), porque só `redirects` muda.

**Observações:**

| Fábrica | Sem o mecanismo | Com o mecanismo | Com o mecanismo e, depois, uma fábrica da aplicação que segue redirecionamentos |
|---|---|---|---|
| detectada (`HttpComponentsClientHttpRequestFactory`, com as quatro bibliotecas no classpath) | `204`; B recebeu `X-Spike-Field=[valor-teste]` e `X-Correlation-Id=[id-teste]` | `302` devolvido à aplicação; B não recebeu nada | `204`; B recebeu os dois headers |
| `jdk` (`JdkClientHttpRequestFactory`) | `204`; B recebeu os dois headers | `302`; B não recebeu nada | `204`; B recebeu os dois headers |
| `http-components` | `204`; B recebeu os dois headers | `302`; B não recebeu nada | `204`; B recebeu os dois headers |
| `jetty` | `204`; B recebeu os dois headers | `302`; B não recebeu nada | `204`; B recebeu os dois headers |
| `reactor` | `204`; B recebeu os dois headers | `302`; B não recebeu nada | `204`; B recebeu os dois headers |
| `simple` (`SimpleClientHttpsRequestFactory`) | `204`; B recebeu os dois headers | `302`; B não recebeu nada | `204`; B recebeu os dois headers |

**Respostas:**
1. **Ponto de extensão:** um `RestClientCustomizer` do starter que chama `builder.requestFactory(...)` com a fábrica montada pelo `ClientHttpRequestFactoryBuilder` e pelos `HttpClientSettings` do Boot, só com `HttpRedirects.DONT_FOLLOW`. Um customizador só alcança builders configurados pelo `RestClientBuilderConfigurer`, ou seja, o builder auto-configurado; um `RestClient.builder()` montado à mão não muda.
2. **Respeito à configuração:** as cinco fábricas (JDK, Apache HttpClient 5, Jetty, Reactor Netty e `HttpURLConnection`) devolveram o `302` à aplicação, e B não recebeu nenhuma requisição. Nenhuma ficou fora por indisponibilidade.
3. **Sem a configuração:** com o padrão do Boot 4.1.3, as cinco fábricas seguem o redirecionamento para outra origem e **reenviam a B os headers gravados pelo interceptor**, inclusive o de correlação. Sem o mecanismo, um campo chegaria a uma origem fora da allowlist em qualquer fábrica.
4. **Fábrica da aplicação depois do starter:** um `RestClientCustomizer` da aplicação com ordem posterior que define a própria fábrica (aqui, um `HttpClient` do JDK com `Redirect.NORMAL`) substitui a do starter, e B recebeu os headers. A garantia vale só para a fábrica que o starter configura, como o R7 e o ADR-0012 preveem. Observação: na primeira execução, a fábrica da aplicação usava o `HttpClient` padrão do JDK, que já não segue redirecionamentos (`Redirect.NEVER`), e o resultado (`302`) não provava nada; a fixture foi corrigida para seguir redirecionamentos.
5. **Fábrica do exemplo:** `ClientHttpRequestFactoryBuilder.detect()` escolhe `HttpComponentsClientHttpRequestFactoryBuilder` com as quatro bibliotecas no classpath e `JdkClientHttpRequestFactoryBuilder` sem Apache, Jetty e Reactor, que é o classpath do `payment-service` (só `spring-boot-http-client` aparece em `runtimeClasspath`).

**Para o ticket 07:**
- O CA-11 deve cobrir as cinco fábricas: `jdk`, `http-components`, `jetty`, `reactor` e `simple`. As três bibliotecas de cliente entram só na suíte de teste do starter.
- O customizador do starter roda depois do `RestClientBuilderConfigurer` montar a fábrica, o que o Boot já garante.
- **Ponto em aberto, não ensaiado: a ordem em relação aos customizadores da aplicação.** O spike só ensaiou a fábrica da aplicação **depois** da do starter. Se um customizador da aplicação rodar **antes** e definir uma fábrica própria (com proxy ou SSL próprios, por exemplo), o customizador do starter a substituiria pela fábrica do Boot com `DONT_FOLLOW`, desfazendo a configuração da aplicação. O ticket 07 precisa decidir e testar essa ordem: por exemplo, o customizador do starter com a maior precedência, para que uma fábrica da aplicação sempre venha depois e prevaleça, como o R7 descreve.
- O mecanismo também afeta o Correlation ID: com a propagação de campos ativa, nenhuma chamada do builder segue redirecionamento, como a spec já descreve.

**Limitações da fixture:**
- Um único redirecionamento (`302`, `GET`). Não ensaiei `307`/`308` com corpo nem redirecionamento para a mesma origem, porque o mecanismo desliga o seguimento como um todo.
- A primeira execução ficou presa ao fim, porque as threads não-daemon do cliente Jetty mantinham a JVM viva; o processo foi encerrado pelo PID e a fixture passou a terminar com `System.exit(0)`. Os resultados das duas execuções coincidem, exceto na coluna da fábrica da aplicação, corrigida como descrito na resposta 4.
