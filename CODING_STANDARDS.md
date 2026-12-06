# Coding Standards

> Lido pela skill `code-review` (eixo Standards). Uma regra documentada aqui vale mais que o baseline de code smells da revisão.
> Pacote base: `io.github.fcamargosribeiro.observability`.

## 1. Stack

- Java 25 e Spring Boot 4.1.x (ADR-0007), Gradle Kotlin DSL com Gradle Wrapper.
- JUnit Jupiter 6, com versão gerenciada pelo BOM do Spring Boot 4.1.x. Use AssertJ ou asserts do JUnit, Mockito só quando necessário e ArchUnit para a arquitetura.
- Lombok só com benefício concreto. SLF4J para logging.
- Dependência nova exige justificativa e verificação de compatibilidade de versão.
- Código, nomes de teste, pacotes e contratos públicos em inglês.

## 2. Arquitetura: package by component (Simon Brown)

Um **componente** agrupa funcionalidades relacionadas atrás de uma interface pública pequena. Os componentes do projeto estão em `docs/architecture.md`.

### Regras

- **Um componente = um pacote.** O nome do pacote é o nome do componente no diagrama, e ambos seguem o `GLOSSARY.md`.
- **Só o subpacote `api` é público.** Ele contém a interface `<Feature>Component` e os tipos de entrada e saída. Todo o resto é package-private.
- **Nenhum acesso a classes internas de outro componente.** Um componente usa outro apenas pelo `api` dele.
- **Regra de negócio e acesso a dados ficam dentro do componente.** Controllers, consumers e clientes externos ficam fora e usam o `api`.
- **Classes que o Spring exige públicas** (configuração, beans) podem ser públicas, mas não fazem parte da API suportada.
- **Não crie componente, módulo Gradle ou abstração por antecipação.** Toda fronteira nova precisa de um motivo em `docs/architecture.md` ou num ADR.
- **Mudanças incompatíveis no `api`** exigem aprovação e um ADR. Para parâmetros novos, prefira opcional com fallback para o comportamento atual.

### Estrutura de referência

```text
io/github/fcamargosribeiro/observability/<component>/
  api/
    <Feature>Component.java      // interface pública = seam dos testes
    <Feature>Request.java
    <Feature>Response.java
  <Feature>ComponentImpl.java    // package-private
  <Feature>Service.java          // package-private
  <Feature>Repository.java       // package-private, se houver persistência
```

### Checagem automática (ArchUnit)

Mantenha um teste de arquitetura na suíte unitária e acrescente uma regra para cada componente. A dependência é `testImplementation("com.tngtech.archunit:archunit-junit6:1.5.0")`.

```java
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

@AnalyzeClasses(packages = "io.github.fcamargosribeiro.observability")
class ArchitectureTest {

    @ArchTest
    static final ArchRule noCyclesBetweenComponents =
            slices().matching("io.github.fcamargosribeiro.observability.(*)..").should().beFreeOfCycles();

    @ArchTest
    static final ArchRule correlationInternalsAreEncapsulated =
            classes().that().resideInAPackage("io.github.fcamargosribeiro.observability.correlation..")
                    .and().resideOutsideOfPackage("io.github.fcamargosribeiro.observability.correlation.api..")
                    .should().onlyBeAccessed().byClassesThat()
                    .resideInAPackage("io.github.fcamargosribeiro.observability.correlation..");
}
```

## 3. Testes

### Suítes

| Suíte | Diretório | O que testa |
|---|---|---|
| Unit | `src/test/` | Comportamento pelo `api` do componente, sem Spring. Classes internas só quando um algoritmo ou uma regra justificar |
| Integration | `src/test-integration/` | Endpoints, clientes HTTP, banco. Prefira slices (`@WebMvcTest`, `@RestClientTest`…) a `@SpringBootTest` |
| Component | `src/test-component/` | Fluxos completos de um componente (no sentido de arquitetura, não de UI), com as fronteiras reais ou simuladas |
| Shared | `src/test-commons/` | Fixtures e providers reutilizáveis |

Os source sets são configurados no Gradle e ligados à task `check`.

### Nomes e estrutura

- Método: `given<Context>_when<Action>_then<Outcome>`, por exemplo `givenMissingHeader_whenRequestArrives_thenGeneratesCorrelationId`.
  - Exceção: dentro de uma classe `@Nested` chamada `Given<Context>`, o método fica `when<Action>_then<Outcome>`, porque o contexto já está no nome da classe. O relatório do JUnit mostra `Given<Context> > when<Action>_then<Outcome>`. Aprovada pelo mantenedor em 2026-12-05.
- Classe: `<Subject>Test`, `<Subject>IntegrationTest`, `<Subject>ComponentTest`.
- Corpo com blocos `// given`, `// when`, `// then`.

### Regras

- Teste o comportamento pela interface pública, não detalhes internos.
- Mockito só nas fronteiras do componente, com `@ExtendWith(MockitoExtension.class)`.
- Prefira asserts de valor e de comportamento. Use `assertThrows` para erros.
- **Proibido:**
  - `lenient()`;
  - stubs não usados;
  - estado mutável compartilhado entre testes;
  - `assertNotNull` como única verificação;
  - `Thread.sleep` para esperar.
- Evite `ArgumentCaptor`, salvo justificativa.
- Concorrência: testes determinísticos com `CountDownLatch` ou `CyclicBarrier` e timeouts.
- Cubra, quando aplicável: caminho feliz, erros, fallback, fluxo antigo e fluxo novo.
- **Nunca enfraqueça um teste para fazê-lo passar.**

## 4. Erros, logs e segurança

- Sem exceções engolidas. Mensagens de erro sem dados sensíveis.
- Logs sem duplicação e sem tokens, senhas, cookies, `Authorization` ou dados pessoais.
- Sem identificadores de alta cardinalidade como tags de métricas.
- Valide toda entrada externa: tamanho, formato e caracteres de controle.

## 5. Documentação

Atualize `README.md` e `docs/architecture.md` quando a mudança alterar contrato, configuração, fluxo ou componente.

## 6. Regras do projeto (context-aware-observability)

> Guardrails que valem para todas as features. O comportamento de cada feature fica na spec.

### Arquitetura

- O core da biblioteca não depende de Spring, MDC nem transporte. As integrações (Spring MVC, RestClient, SLF4J MDC) ficam em adaptadores.
- O Micrometer cuida do tracing. O Correlation ID de saída vem do contexto de execução por um único interceptor no `RestClient.Builder` auto-configurado, com ou sem tracer (ADR-0002). Com a propagação habilitada, falhar na inicialização se o header configurado constar em `management.tracing.baggage.remote-fields` ou `management.tracing.baggage.correlation.fields`, comparando os nomes sem distinguir caixa.
- O armazenamento do contexto deve poder ser registrado como `ThreadLocalAccessor` do Micrometer Context Propagation.
- **Agnóstica de domínio (ADR-0006):** nenhuma chave de domínio (`endToEndId`, `transactionId`, chave Pix…) no código da biblioteca. Domínio só em `samples/`.

### Identificadores

- `correlationId`, `requestId`, `traceId`, `spanId` e identificadores de negócio são coisas diferentes. Nunca usar como sinônimos.
- Não substituir o `traceId` por um UUID próprio nem sobrescrever o contexto de tracing.
- ID recebido só é aceito se casar com o formato permitido (padrão: UUID ou `[A-Za-z0-9._-]{1,128}`), sem caracteres de controle ou quebras de linha, e se a configuração confiar em IDs externos. Senão, gerar um UUID (ADR-0005).

### Contexto e MDC

- O contexto de execução é a fonte de verdade. O MDC é só o adaptador de logging.
- Preservar e restaurar o contexto anterior ao sair de um escopo, inclusive com exceção e em escopos aninhados.
- Alterar só as chaves próprias da biblioteca, para coexistir com outros instrumentadores.

### Threads e execução assíncrona

- Não assumir que `ThreadLocal` acompanha troca de thread, Reactor ou execução assíncrona.
- Não usar `InheritableThreadLocal` como solução genérica para pools.
- Testar isolamento entre requisições, reutilização de threads e limpeza.
- Async, Kafka e WebFlux só quando especificados.

### Extração de contexto de negócio

- Extrair só os campos autorizados por allowlist. Nunca varrer payloads, headers ou objetos inteiros.
- MVP (ADR-0003): headers por YAML e `@ContextField` em componentes de record, lidos no `RequestBodyAdvice.afterBodyRead`. **Proibido:** descoberta por convenção de nomes e JsonPath sobre o body.
- SpEL (fase 2) só a partir de configuração confiável, com avaliação restrita.
- Limitar tamanho, quantidade, profundidade e caracteres de controle.

### Dados sensíveis

- Nunca registrar credenciais, tokens, `Authorization`, cookies, chaves Pix ou dados pessoais sem uma política explícita na spec.
- `FieldPolicy`: `ALLOW`, `MASK`, `HMAC`, `DROP`. **Não existe `HASH`** (ADR-0004). A chave do HMAC vem da aplicação e nunca fica em arquivo versionado.

### Propagação

- Propagar somente valores autorizados pelos headers permitidos. Com a propagação habilitada, o Correlation ID pode seguir para qualquer destino, inclusive terceiros, pelo `RestClient` criado com o `RestClient.Builder` auto-configurado. A aplicação que define o header de saída tem precedência, e o destinatário deve receber um único valor nesse header.
- Propagar identificadores de negócio somente quando autorizados pela política de campo e para destinos permitidos.

### Falhas, logs e métricas

- Preservar a semântica HTTP e o comportamento de negócio da aplicação que usa o starter.
- Falhas de extração, configuração inválida e erros de propagação têm o tratamento definido na spec.
- Sem exceções silenciosas, sem logs duplicados e sem conteúdo sensível em mensagens de diagnóstico.
- Sem IDs de alta cardinalidade como tags de métricas.
- Não anunciar ganho ou overhead sem medição reproduzível.

### Testes específicos do projeto

- **Verificar pelo log, não pelo MDC.** Capture os eventos com um `ListAppender` do Logback e verifique o valor de contexto em cada linha de log. `MDC.get(...)` direto só em testes do adaptador `mdc`.
- **Prova de não vazamento:** execute duas requisições em sequência num executor de **uma thread** e verifique que a segunda não herdou nenhum valor da primeira.
- **Coexistência:** com Micrometer Tracing ativo, `traceId` e `spanId` continuam presentes depois que o escopo da biblioteca fecha.
- **Exceção e escopos aninhados:** o contexto externo é restaurado em ambos os casos.
