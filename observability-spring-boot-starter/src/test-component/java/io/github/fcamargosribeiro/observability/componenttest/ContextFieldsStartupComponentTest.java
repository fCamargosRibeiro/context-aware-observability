package io.github.fcamargosribeiro.observability.componenttest;

import io.github.fcamargosribeiro.observability.autoconfigure.ContextAwarePropertiesAutoConfiguration;
import io.github.fcamargosribeiro.observability.autoconfigure.api.ContextAwareProperties;
import io.github.fcamargosribeiro.observability.integration.restclient.RestClientCorrelationAutoConfiguration;
import io.github.fcamargosribeiro.observability.integration.webmvc.WebMvcCorrelationAutoConfiguration;
import io.github.fcamargosribeiro.observability.mdc.MdcAutoConfiguration;
import io.github.fcamargosribeiro.observability.security.api.FieldPolicy;
import io.github.fcamargosribeiro.observability.security.api.FieldProtector;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.LazyInitializationBeanFactoryPostProcessor;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdvice;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.MapPropertySource;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Inicialização de um contexto servlet mínimo com os campos de contexto e a chave do HMAC da SPEC-003 (CAs 14 a 17).
 */
class ContextFieldsStartupComponentTest {

    private final WebApplicationContextRunner runner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ContextAwarePropertiesAutoConfiguration.class, MdcAutoConfiguration.class,
                    WebMvcCorrelationAutoConfiguration.class, RestClientCorrelationAutoConfiguration.class));

    // CA-14: política desconhecida; a mensagem nomeia a propriedade e lista as políticas aceitas
    @Test
    void givenUnknownPolicy_whenContextStarts_thenStartupFailsNamingThePropertyAndTheAcceptedPolicies() {
        // given
        var unknownPolicy = runner.withPropertyValues(
                "context-aware.fields.channel-id.header=X-Channel-Id",
                "context-aware.fields.channel-id.policy=HASH");

        // when / then
        unknownPolicy.run(context -> {
            assertThat(context).hasFailed();
            assertThat(messages(context.getStartupFailure()))
                    .contains("context-aware.fields.channel-id.policy")
                    .contains("ALLOW", "MASK", "HMAC", "DROP");
        });
    }

    // A política é convertida sem distinguir caixa, como o Boot faz com enumerações (spec, Further Notes)
    @Test
    void givenPolicyInLowercase_whenContextStarts_thenItStartsWithThePolicy() {
        // given
        var lowercase = runner.withPropertyValues(
                "context-aware.fields.channel-id.header=X-Channel-Id",
                "context-aware.fields.channel-id.policy=allow");

        // when / then
        lowercase.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(ContextAwareProperties.class).fields().get("channel-id").policy())
                    .isEqualTo(FieldPolicy.ALLOW);
        });
    }

    // CA-14: nome, política e header inválidos falham nomeando a propriedade
    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidFieldShapes")
    void givenInvalidFieldShape_whenContextStarts_thenStartupFailsNamingTheProperty(
            String description, Map<String, String> properties, String expectedProperty) {
        // given
        var invalid = withRawProperties(runner, properties);

        // when / then
        invalid.run(context -> {
            assertThat(context).hasFailed();
            assertThat(messages(context.getStartupFailure())).contains(expectedProperty);
        });
    }

    static Stream<Arguments> invalidFieldShapes() {
        return Stream.of(
                invalidName("endToEndId"),
                invalidName("1-campo"),
                invalidName("end_to_end"),
                Arguments.of("policy ausente", Map.of("context-aware.fields.channel-id.header", "X-Channel-Id"),
                        "context-aware.fields.channel-id.policy"),
                invalidHeader("header em branco", "   "),
                invalidHeader("header com espaço", "X Channel"),
                invalidHeader("authorization", "authorization"),
                invalidHeader("Proxy-Authorization", "Proxy-Authorization"),
                invalidHeader("COOKIE", "COOKIE"),
                invalidHeader("header de correlação padrão", "x-correlation-id"),
                Arguments.of("header de correlação configurado", Map.of(
                                "context-aware.correlation.header", "X-Fluxo",
                                "context-aware.fields.channel-id.header", "X-FLUXO",
                                "context-aware.fields.channel-id.policy", "ALLOW"),
                        "context-aware.fields.channel-id.header"),
                invalidHeader("traceparent", "traceparent"),
                invalidHeader("tracestate", "tracestate"),
                invalidHeader("baggage", "Baggage"));
    }

    // CA-14: uma entrada vazia no YAML (context-aware.fields.foo:) é uma política ausente (nota da revisão do ticket 03)
    @Test
    void givenEmptyFieldEntry_whenContextStarts_thenStartupFailsNamingThePolicyProperty() {
        // given: o que o YAML "context-aware.fields.foo:" produz no ambiente
        var emptyEntry = withRawProperties(runner, Map.of("context-aware.fields.foo", ""));

        // when / then
        emptyEntry.run(context -> {
            assertThat(context).hasFailed();
            assertThat(messages(context.getStartupFailure())).contains("context-aware.fields.foo.policy");
        });
    }

    // CA-14: a validação da forma vale também com inicialização preguiçosa
    @Test
    void givenLazyInitializationAndForbiddenHeader_whenContextStarts_thenStartupStillFails() {
        // given
        var lazy = runner.withInitializer(context -> context.addBeanFactoryPostProcessor(
                        new LazyInitializationBeanFactoryPostProcessor()))
                .withPropertyValues(
                        "context-aware.fields.session.header=Cookie",
                        "context-aware.fields.session.policy=HMAC");

        // when / then
        lazy.run(context -> {
            assertThat(context).hasFailed();
            assertThat(messages(context.getStartupFailure())).contains("context-aware.fields.session.header");
        });
    }

    // CA-14: dois campos podem ler o mesmo header
    @Test
    void givenTwoFieldsReadingTheSameHeader_whenContextStarts_thenItStarts() {
        // given
        var sameHeader = runner.withPropertyValues(
                "context-aware.fields.channel-id.header=X-Channel-Id",
                "context-aware.fields.channel-id.policy=ALLOW",
                "context-aware.fields.channel-mask.header=x-channel-id",
                "context-aware.fields.channel-mask.policy=MASK");

        // when / then
        sameHeader.run(context -> assertThat(context).hasNotFailed());
    }

    // CA-15: o nome de qualquer campo declarado, inclusive DROP, não pode ser outra chave do MDC
    @ParameterizedTest(name = "{0}")
    @MethodSource("mdcKeyCollisions")
    void givenFieldNamedLikeAnotherMdcKey_whenContextStarts_thenStartupFailsNamingBothProperties(
            String description, Map<String, String> properties, String fieldProperty, String otherProperty) {
        // given
        var colliding = withRawProperties(runner, properties);

        // when / then
        colliding.run(context -> {
            assertThat(context).hasFailed();
            assertThat(messages(context.getStartupFailure())).contains(fieldProperty).contains(otherProperty);
        });
    }

    static Stream<Arguments> mdcKeyCollisions() {
        return Stream.of(
                Arguments.of("mdc-key padrão", Map.of("context-aware.fields.correlationid.policy", "ALLOW"),
                        "context-aware.fields.correlationid", "context-aware.correlation.mdc-key"),
                Arguments.of("mdc-key configurada", Map.of(
                                "context-aware.correlation.mdc-key", "Fluxo-Id",
                                "context-aware.fields.fluxo-id.policy", "ALLOW"),
                        "context-aware.fields.fluxo-id", "context-aware.correlation.mdc-key"),
                Arguments.of("traceid", Map.of("context-aware.fields.traceid.policy", "ALLOW"),
                        "context-aware.fields.traceid", "traceId"),
                Arguments.of("spanid", Map.of("context-aware.fields.spanid.policy", "ALLOW"),
                        "context-aware.fields.spanid", "spanId"),
                Arguments.of("entrada de correlation.fields", Map.of(
                                "management.tracing.baggage.correlation.fields", "tenant, Canal-Id",
                                "context-aware.fields.canal-id.policy", "ALLOW"),
                        "context-aware.fields.canal-id", "management.tracing.baggage.correlation.fields"),
                Arguments.of("política DROP", Map.of("context-aware.fields.traceid.policy", "DROP"),
                        "context-aware.fields.traceid", "traceId"));
    }

    // CA-15: sem o Micrometer Tracing no classpath, a colisão com correlation.fields falha igual
    @Test
    void givenMicrometerTracingAbsentAndFieldInCorrelationFields_whenContextStarts_thenStartupFails() {
        // given
        var withoutTracing = withRawProperties(runner.withClassLoader(new FilteredClassLoader("io.micrometer.tracing")),
                Map.of("management.tracing.baggage.correlation.fields", "canal-id",
                        "context-aware.fields.canal-id.policy", "ALLOW"));

        // when / then
        withoutTracing.run(context -> {
            assertThat(context).hasFailed();
            assertThat(messages(context.getStartupFailure()))
                    .contains("context-aware.fields.canal-id")
                    .contains("management.tracing.baggage.correlation.fields");
        });
    }

    /** Chaves fictícias de teste, em Base64: 31 e 32 bytes decodificados. */
    private static final String KEY_31_BYTES = "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZQ==";
    private static final String KEY_32_BYTES = "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=";
    private static final String NOT_BASE64 = "chave-fora-do-base64!";

    private static final String HMAC_KEY = "context-aware.security.hmac.key";

    // CA-16: com um campo HMAC, a chave é exigida e validada, e a falha nunca traz a chave
    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidKeysWithHmacField")
    void givenHmacFieldAndInvalidKey_whenContextStarts_thenStartupFailsNamingTheKeyWithoutItsValue(
            String description, Map<String, String> keyProperty, String expectedReason) {
        // given
        var properties = new HashMap<>(keyProperty);
        properties.put("context-aware.fields.payer-document.policy", "HMAC");
        var invalid = withRawProperties(runner, properties);

        // when / then
        invalid.run(context -> {
            assertThat(context).hasFailed();
            String messages = messages(context.getStartupFailure());
            assertThat(messages).contains(HMAC_KEY).contains(expectedReason);
            keyProperty.values().forEach(key -> assertThat(messages).doesNotContain(key));
        });
    }

    static Stream<Arguments> invalidKeysWithHmacField() {
        return Stream.of(
                Arguments.of("chave ausente", Map.of(), "required"),
                Arguments.of("Base64 inválido", Map.of(HMAC_KEY, NOT_BASE64), "Base64"),
                Arguments.of("31 bytes", Map.of(HMAC_KEY, KEY_31_BYTES), "32 bytes"));
    }

    // CA-16: sem campo HMAC, uma chave inválida presente também falha, sem a chave na falha
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {NOT_BASE64, KEY_31_BYTES})
    void givenNoHmacFieldAndInvalidKey_whenContextStarts_thenStartupFailsWithoutTheKeyValue(String key) {
        // given
        var invalid = withRawProperties(runner, Map.of(HMAC_KEY, key));

        // when / then
        invalid.run(context -> {
            assertThat(context).hasFailed();
            assertThat(messages(context.getStartupFailure())).contains(HMAC_KEY).doesNotContain(key);
        });
    }

    // CA-16: sem campo HMAC e sem chave, a aplicação inicia
    @Test
    void givenNoHmacFieldAndNoKey_whenContextStarts_thenItStarts() {
        // given
        var noKey = runner.withPropertyValues(
                "context-aware.fields.channel-id.header=X-Channel-Id",
                "context-aware.fields.channel-id.policy=ALLOW");

        // when / then
        noKey.run(context -> assertThat(context).hasNotFailed());
    }

    // CA-16 e RF-13: uma chave de 32 bytes inicia, e o toString das propriedades não a mostra
    @Test
    void givenHmacFieldAndKeyWith32Bytes_whenContextStarts_thenItStartsAndThePropertiesHideTheKey() {
        // given
        var validKey = withRawProperties(runner, Map.of(
                "context-aware.fields.payer-document.policy", "HMAC",
                HMAC_KEY, KEY_32_BYTES));

        // when / then
        validKey.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(ContextAwareProperties.class).toString()).doesNotContain(KEY_32_BYTES);
        });
    }

    // RF-13 e RF-03: chave vazia ou só com espaços conta como ausente, como um placeholder ${HMAC_KEY:} sem a variável
    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {"", "   "})
    void givenHmacFieldAndBlankKey_whenContextStarts_thenStartupFailsAsRequired(String blankKey) {
        // given
        var blank = withRawProperties(runner, Map.of(
                "context-aware.fields.payer-document.policy", "HMAC",
                HMAC_KEY, blankKey));

        // when / then
        blank.run(context -> {
            assertThat(context).hasFailed();
            assertThat(messages(context.getStartupFailure())).contains(HMAC_KEY).contains("required");
        });
    }

    // RF-13 e RF-03: sem campo HMAC, uma chave vazia ou só com espaços é ausente, e a aplicação inicia
    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {"", "   "})
    void givenNoHmacFieldAndBlankKey_whenContextStarts_thenItStarts(String blankKey) {
        // given
        var blank = withRawProperties(runner, Map.of(HMAC_KEY, blankKey));

        // when / then
        blank.run(context -> assertThat(context).hasNotFailed());
    }

    // RF-13: espaços e quebra de linha nas pontas não fazem parte do Base64, como num segredo gravado com echo sem -n
    @ParameterizedTest(name = "{0}")
    @MethodSource("validKeysWithSurroundingWhitespace")
    void givenHmacFieldAndValidKeyWithSurroundingWhitespace_whenContextStarts_thenItStarts(
            String description, String key) {
        // given
        var padded = withRawProperties(runner, Map.of(
                "context-aware.fields.payer-document.policy", "HMAC",
                HMAC_KEY, key));

        // when / then
        padded.run(context -> assertThat(context).hasNotFailed());
    }

    static Stream<Arguments> validKeysWithSurroundingWhitespace() {
        return Stream.of(
                Arguments.of("quebra de linha no fim", KEY_32_BYTES + "\n"),
                Arguments.of("CRLF no fim", KEY_32_BYTES + "\r\n"),
                Arguments.of("espaços nas pontas", "  " + KEY_32_BYTES + "  "));
    }

    /** Os beans desta spec, pelo nome, além do filtro e da projeção da SPEC-001. */
    private static final List<String> SPEC_BEANS = List.of("contextAwareFieldPolicyConverter",
            "contextAwareFieldNameCollisionCheck", "contextAwareHmacKeyCheck", "contextAwareCorrelationFilter",
            "contextAwareMdcProjection", "contextAwareBodyFieldAdvice");

    // CA-17: com o starter ligado, cada bean da lista existe, para as verificações de ausência não passarem à toa
    @Test
    void givenStarterEnabled_whenContextStarts_thenItRegistersEverySpecBean() {
        // when / then
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBeanDefinitionNames()).containsAll(SPEC_BEANS);
        });
    }

    // CA-17 (advice): numa aplicação servlet sem o Spring MVC, o filtro existe e o advice não é registrado
    @Test
    void givenServletApplicationWithoutSpringMvc_whenContextStarts_thenFilterIsRegisteredWithoutTheBodyAdvice() {
        // given
        var withoutSpringMvc = runner.withClassLoader(new FilteredClassLoader(RequestBodyAdvice.class));

        // when / then
        withoutSpringMvc.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBeanDefinitionNames()).contains("contextAwareCorrelationFilter")
                    .doesNotContain("contextAwareBodyFieldAdvice");
        });
    }

    // CA-17: com o starter desligado, nenhum erro dos CAs 14 a 16 impede a inicialização
    @ParameterizedTest(name = "{0}")
    @MethodSource("everyInvalidConfiguration")
    void givenStarterDisabledAndInvalidConfiguration_whenContextStarts_thenItStartsWithoutTheSpecBeans(
            String description, Map<String, String> properties) {
        // given
        var withDisabled = new HashMap<>(properties);
        withDisabled.put("context-aware.enabled", "false");
        var disabled = withRawProperties(runner, withDisabled);

        // when / then
        disabled.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBeanDefinitionNames()).doesNotContainAnyElementsOf(SPEC_BEANS);
        });
    }

    // CA-17: nas grafias de falso aceitas pelo binder
    @ParameterizedTest(name = "context-aware.enabled={0}")
    @ValueSource(strings = {"FALSE", "off", "no", "0"})
    void givenStarterDisabledInAnotherSpellingAndInvalidConfiguration_whenContextStarts_thenItStarts(String value) {
        // given
        var disabled = withRawProperties(runner, Map.of(
                "context-aware.enabled", value,
                "context-aware.fields.channel-id.header", "Cookie",
                "context-aware.fields.channel-id.policy", "HASH",
                HMAC_KEY, KEY_31_BYTES));

        // when / then
        disabled.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBeanDefinitionNames()).doesNotContainAnyElementsOf(SPEC_BEANS);
        });
    }

    // CA-17: fora de uma aplicação web servlet, nenhum erro dos CAs 14 a 16 impede a inicialização
    @ParameterizedTest(name = "{0}")
    @MethodSource("everyInvalidConfiguration")
    void givenNonWebApplicationAndInvalidConfiguration_whenContextStarts_thenItStartsWithoutTheSpecBeans(
            String description, Map<String, String> properties) {
        // given
        var nonWeb = new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(ContextAwarePropertiesAutoConfiguration.class,
                        MdcAutoConfiguration.class, WebMvcCorrelationAutoConfiguration.class,
                        RestClientCorrelationAutoConfiguration.class))
                .withInitializer(context -> context.getEnvironment().getPropertySources()
                        .addFirst(new MapPropertySource("raw-test-properties", Map.copyOf(properties))));

        // when / then
        nonWeb.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBeanDefinitionNames()).doesNotContainAnyElementsOf(SPEC_BEANS);
        });
    }

    /** Uma aplicação com o próprio {@code FieldProtector}, injetado por tipo. */
    @Configuration(proxyBeanMethods = false)
    static class ApplicationFieldProtector {

        @Bean
        FieldProtector applicationProtector() {
            return FieldProtector.withoutHmacKey();
        }

        @Bean
        Object applicationProtectorConsumer(FieldProtector protector) {
            return protector;
        }
    }

    // O starter não registra um FieldProtector como bean: o da aplicação continua único para a injeção por tipo
    @Test
    void givenApplicationFieldProtectorInjectedByType_whenContextStarts_thenItStartsWithTheApplicationOne() {
        // given
        var withOwnProtector = runner.withUserConfiguration(ApplicationFieldProtector.class)
                .withPropertyValues("context-aware.fields.end-to-end-id.policy=ALLOW");

        // when / then
        withOwnProtector.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean("applicationProtectorConsumer"))
                    .isSameAs(context.getBean("applicationProtector"));
        });
    }

    /** Cada configuração inválida dos CAs 14 a 16, sem a propriedade que a torna inválida esperada. */
    static Stream<Arguments> everyInvalidConfiguration() {
        Stream<Arguments> unknownPolicy = Stream.of(Arguments.of("policy HASH", Map.of(
                "context-aware.fields.channel-id.header", "X-Channel-Id",
                "context-aware.fields.channel-id.policy", "HASH")));
        Stream<Arguments> invalidKeys = Stream.of(
                        Arguments.of("HMAC: chave ausente", Map.<String, String>of()),
                        Arguments.of("HMAC: Base64 inválido", Map.of(HMAC_KEY, NOT_BASE64)),
                        Arguments.of("HMAC: 31 bytes", Map.of(HMAC_KEY, KEY_31_BYTES)))
                .map(Arguments::get)
                .map(args -> Arguments.of(args[0], withHmacField(args[1])));
        Stream<Arguments> shapesAndCollisions = Stream.concat(invalidFieldShapes(), mdcKeyCollisions())
                .map(Arguments::get).map(args -> Arguments.of(args[0], args[1]));
        return Stream.of(unknownPolicy, invalidKeys, shapesAndCollisions).flatMap(arguments -> arguments);
    }

    /** As propriedades da chave mais um campo HMAC, que torna a chave exigida. */
    private static Map<String, String> withHmacField(Object keyProperties) {
        var properties = new HashMap<String, String>();
        ((Map<?, ?>) keyProperties).forEach((name, value) -> properties.put(name.toString(), value.toString()));
        properties.put("context-aware.fields.payer-document.policy", "HMAC");
        return properties;
    }

    private static Arguments invalidName(String name) {
        return Arguments.of("nome " + name, Map.of(
                        "context-aware.fields." + name + ".header", "X-Channel-Id",
                        "context-aware.fields." + name + ".policy", "ALLOW"),
                "context-aware.fields." + name);
    }

    private static Arguments invalidHeader(String description, String header) {
        return Arguments.of(description, Map.of(
                        "context-aware.fields.channel-id.header", header,
                        "context-aware.fields.channel-id.policy", "ALLOW"),
                "context-aware.fields.channel-id.header");
    }

    /** Sem passar por {@code withPropertyValues}, que apara espaços e quebraria o caso do header em branco. */
    private static WebApplicationContextRunner withRawProperties(WebApplicationContextRunner runner,
                                                                 Map<String, String> properties) {
        return runner.withInitializer(context -> context.getEnvironment().getPropertySources()
                .addFirst(new MapPropertySource("raw-test-properties", Map.copyOf(properties))));
    }

    /** As mensagens de toda a cadeia de causas, para procurar nelas o que a falha precisa (ou não pode) dizer. */
    private static String messages(Throwable failure) {
        List<String> messages = new ArrayList<>();
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            messages.add(String.valueOf(cause.getMessage()));
        }
        return String.join("\n", messages);
    }
}
