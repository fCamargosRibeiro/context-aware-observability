# 01: Tracer bullet: Correlation ID gerado em toda requisição

**Spec:** SPEC-001 · **CAs:** CA-01, CA-07, CA-10, CA-19, CA-21 · **RF/RNF:** RF-01, RF-02, RF-07, RF-08, RF-09, RNF-01, RNF-03, RNF-04

**What to build:** Ao adicionar o starter a uma aplicação Spring MVC com a configuração padrão, cada requisição recebe um Correlation ID novo (UUID v4 canônico minúsculo). Esse ID está no contexto de execução, legível pelo `api` do core, aparece em cada evento de log na chave `correlationId` e volta ao cliente no header `X-Correlation-Id`. Com a confiança desligada (padrão), qualquer header recebido é ignorado, sem diagnóstico. Com `return-in-response=false`, a resposta sai sem o header e os logs mantêm o ID.

Esta fatia também cria o esqueleto necessário para ela funcionar de ponta a ponta:
- os módulos `observability-core` e `observability-spring-boot-starter` com Gradle Kotlin DSL e Wrapper, Java 25 e Spring Boot 4.1.x;
- a suíte `test-component` do starter, ligada ao `check`;
- a suíte de arquitetura (ArchUnit).

O `samples/payment-service` não entra aqui (ticket 07).

**Blocked by:** None (can start immediately)

**Status:** ready-for-agent

- [ ] CA-01: sem header, o endpoint lê pelo `api` do core um UUID v4 canônico minúsculo; cada evento traz o ID em `correlationId`; a resposta traz o mesmo ID em `X-Correlation-Id`
- [ ] CA-07: com `trust-inbound` omitido ou `false`, um header válido, inválido ou repetido é ignorado: UUID novo na resposta e nos eventos, sem diagnóstico do starter
- [ ] CA-10: com `return-in-response=false`, a resposta não traz o header e os eventos mantêm o `correlationId`
- [ ] CA-19: dentro de um escopo, o `api` do core devolve o Correlation ID; fora de qualquer escopo, não devolve nenhum
- [ ] CA-21: o ArchUnit garante que o core não depende de `org.springframework..`, `org.slf4j..`, `jakarta.servlet..` nem `java.net.http..`, que não há ciclos entre componentes e que as classes internas só são acessadas pelo próprio componente
- [ ] `.\gradlew.bat check` executado com sucesso, com o comando e o resultado registrados abaixo

## Evidências

_(preencher na implementação: comandos, resultados e testes por CA)_

## Comments
