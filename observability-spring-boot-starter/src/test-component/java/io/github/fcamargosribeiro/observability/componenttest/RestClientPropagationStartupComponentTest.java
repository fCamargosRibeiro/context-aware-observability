package io.github.fcamargosribeiro.observability.componenttest;

import io.github.fcamargosribeiro.observability.integration.restclient.RestClientCorrelationAutoConfiguration;
import io.github.fcamargosribeiro.observability.integration.webmvc.WebMvcCorrelationAutoConfiguration;
import io.github.fcamargosribeiro.observability.mdc.MdcAutoConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.LazyInitializationBeanFactoryPostProcessor;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.restclient.RestClientCustomizer;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.core.env.MapPropertySource;

import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Inicialização de um contexto servlet mínimo com as auto-configurações do starter, incluída a da propagação de
 * saída (SPEC-002): colisão com os campos de baggage do tracing (CA-11) e condições de classpath (CA-13).
 */
class RestClientPropagationStartupComponentTest {

    private static final String HEADER_PROPERTY = "context-aware.correlation.header";
    private static final String REMOTE_FIELDS = "management.tracing.baggage.remote-fields";
    private static final String CORRELATION_FIELDS = "management.tracing.baggage.correlation.fields";

    /** Nome do bean do customizador do starter; com {@code COLLISION_CHECK}, os dois beans da propagação. */
    private static final String PROPAGATION_CUSTOMIZER = "contextAwareCorrelationRestClientCustomizer";

    /** Nome do bean que verifica a colisão com o baggage na inicialização. */
    private static final String COLLISION_CHECK = "contextAwareBaggageCollisionCheck";

    /** Pacote do Micrometer Tracing, removido do classpath nas variantes do CA-13. */
    private static final String MICROMETER_TRACING = "io.micrometer.tracing";

    private final WebApplicationContextRunner runner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(MdcAutoConfiguration.class,
                    WebMvcCorrelationAutoConfiguration.class, RestClientCorrelationAutoConfiguration.class));

    // CA-11
    @ParameterizedTest(name = "{0}")
    @MethodSource("collisions")
    void givenHeaderNameListedAsBaggageField_whenContextStarts_thenStartupFailsNamingBothProperties(
            String description, String conflictingProperty, String[] properties) {
        // given
        var colliding = runner.withPropertyValues(properties);

        // when / then
        colliding.run(context -> {
            assertThat(context).hasFailed();
            assertThat(NestedExceptionUtils.getMostSpecificCause(context.getStartupFailure()))
                    .hasMessageContaining(HEADER_PROPERTY)
                    .hasMessageContaining(conflictingProperty);
        });
    }

    // CA-11, com inicialização preguiçosa: a falha continua na subida, antes de qualquer RestClient.Builder
    @Test
    void givenLazyInitializationAndHeaderInRemoteFields_whenContextStarts_thenStartupStillFails() {
        // given: o mesmo pós-processador que spring.main.lazy-initialization=true registra no SpringApplication
        var lazy = runner.withInitializer(context -> context.addBeanFactoryPostProcessor(
                        new LazyInitializationBeanFactoryPostProcessor()))
                .withPropertyValues(REMOTE_FIELDS + "=X-Correlation-Id");

        // when / then
        lazy.run(context -> {
            assertThat(context).hasFailed();
            assertThat(NestedExceptionUtils.getMostSpecificCause(context.getStartupFailure()))
                    .hasMessageContaining(HEADER_PROPERTY)
                    .hasMessageContaining(REMOTE_FIELDS);
        });
    }

    // CA-11, valor indexado com espaços em volta, que o .properties preserva
    @Test
    void givenIndexedBaggageFieldWithSurroundingSpaces_whenContextStarts_thenStartupFails() {
        // given
        var padded = runner.withInitializer(context -> context.getEnvironment().getPropertySources()
                .addFirst(new MapPropertySource("raw-test-property",
                        Map.of(REMOTE_FIELDS + "[0]", " X-Correlation-Id "))));

        // when / then
        padded.run(context -> {
            assertThat(context).hasFailed();
            assertThat(NestedExceptionUtils.getMostSpecificCause(context.getStartupFailure()))
                    .hasMessageContaining(HEADER_PROPERTY)
                    .hasMessageContaining(REMOTE_FIELDS);
        });
    }

    // CA-11, campos alheios
    @Test
    void givenOnlyUnrelatedBaggageFields_whenContextStarts_thenItStartsWithThePropagationCustomizer() {
        // given
        var unrelated = runner.withPropertyValues(REMOTE_FIELDS + "=X-Other,tenant", CORRELATION_FIELDS + "=X-Other");

        // when / then
        unrelated.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasBean(PROPAGATION_CUSTOMIZER);
        });
    }

    // CA-13, sem o Micrometer Tracing no classpath
    @Test
    void givenMicrometerTracingAbsent_whenContextStartsWithoutCollision_thenThePropagationCustomizerIsRegistered() {
        // given
        var withoutTracing = runner.withClassLoader(new FilteredClassLoader(MICROMETER_TRACING));

        // when / then
        withoutTracing.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasBean(PROPAGATION_CUSTOMIZER);
        });
    }

    // CA-13, sem o Micrometer Tracing no classpath e com colisão
    @Test
    void givenMicrometerTracingAbsentAndHeaderInRemoteFields_whenContextStarts_thenStartupFailsWithTheSameMessage() {
        // given
        var withoutTracing = runner.withClassLoader(new FilteredClassLoader(MICROMETER_TRACING))
                .withPropertyValues(REMOTE_FIELDS + "=X-Correlation-Id");

        // when / then
        withoutTracing.run(context -> {
            assertThat(context).hasFailed();
            assertThat(NestedExceptionUtils.getMostSpecificCause(context.getStartupFailure()))
                    .hasMessageContaining(HEADER_PROPERTY)
                    .hasMessageContaining(REMOTE_FIELDS);
        });
    }

    // CA-13, sem o spring-boot-restclient no classpath, com e sem colisão
    @ParameterizedTest(name = "remote-fields={0}")
    @ValueSource(strings = {"X-Other", "X-Correlation-Id"})
    void givenRestClientModuleAbsent_whenContextStarts_thenItStartsWithoutPropagationBeans(String remoteFields) {
        // given
        var withoutRestClient = runner.withClassLoader(new FilteredClassLoader(RestClientCustomizer.class))
                .withPropertyValues(REMOTE_FIELDS + "=" + remoteFields);

        // when / then
        withoutRestClient.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean(PROPAGATION_CUSTOMIZER);
            assertThat(context).hasBean("contextAwareCorrelationFilter");
        });
    }

    // CA-13, aplicação que não é web servlet, com e sem colisão
    @ParameterizedTest(name = "remote-fields={0}")
    @ValueSource(strings = {"X-Other", "X-Correlation-Id"})
    void givenNonWebApplication_whenContextStarts_thenItStartsWithoutPropagationBeans(String remoteFields) {
        // given
        var nonWeb = new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(MdcAutoConfiguration.class,
                        WebMvcCorrelationAutoConfiguration.class, RestClientCorrelationAutoConfiguration.class))
                .withPropertyValues(REMOTE_FIELDS + "=" + remoteFields);

        // when / then
        nonWeb.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean(PROPAGATION_CUSTOMIZER);
        });
    }

    // CA-12, propagação desligada com cada colisão do CA-11
    @ParameterizedTest(name = "{0}")
    @MethodSource("collisions")
    void givenPropagationDisabledAndHeaderListedAsBaggageField_whenContextStarts_thenItStartsWithoutPropagationBeans(
            String description, String conflictingProperty, String[] properties) {
        // given
        var disabled = runner.withPropertyValues(properties).withPropertyValues("context-aware.propagation.enabled=false");

        // when / then
        disabled.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean(PROPAGATION_CUSTOMIZER).doesNotHaveBean(COLLISION_CHECK);
            assertThat(context).hasBean("contextAwareCorrelationFilter");
        });
    }

    // CA-12, starter inteiro desligado, com as grafias de falso aceitas pelo binder
    @ParameterizedTest(name = "context-aware.enabled={0}")
    @ValueSource(strings = {"false", "FALSE", "0", "no", "off"})
    void givenStarterDisabled_whenContextStartsWithPropagationEnabledAndACollision_thenNoPropagationBeanIsRegistered(
            String disabled) {
        // given
        var starterDisabled = runner.withPropertyValues("context-aware.enabled=" + disabled,
                "context-aware.propagation.enabled=true", REMOTE_FIELDS + "=X-Correlation-Id");

        // when / then
        starterDisabled.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean(PROPAGATION_CUSTOMIZER).doesNotHaveBean(COLLISION_CHECK);
        });
    }

    static Stream<Arguments> collisions() {
        return Stream.of(
                Arguments.of("padrão omitido em remote-fields", REMOTE_FIELDS,
                        new String[] {REMOTE_FIELDS + "=X-Other,X-Correlation-Id"}),
                Arguments.of("padrão omitido em remote-fields, outra caixa", REMOTE_FIELDS,
                        new String[] {REMOTE_FIELDS + "=X-Other,x-correlation-id"}),
                Arguments.of("padrão omitido em correlation.fields", CORRELATION_FIELDS,
                        new String[] {CORRELATION_FIELDS + "=X-Correlation-Id"}),
                Arguments.of("padrão omitido em correlation.fields, outra caixa", CORRELATION_FIELDS,
                        new String[] {CORRELATION_FIELDS + "=X-CORRELATION-ID"}),
                Arguments.of("header configurado em remote-fields", REMOTE_FIELDS,
                        new String[] {HEADER_PROPERTY + "=X-Fluxo", REMOTE_FIELDS + "=X-Other,X-Fluxo"}),
                Arguments.of("header configurado em remote-fields, outra caixa", REMOTE_FIELDS,
                        new String[] {HEADER_PROPERTY + "=X-Fluxo", REMOTE_FIELDS + "=x-fluxo"}),
                Arguments.of("header configurado em correlation.fields, outra caixa", CORRELATION_FIELDS,
                        new String[] {HEADER_PROPERTY + "=X-Fluxo", CORRELATION_FIELDS + "=X-Other,x-FLUXO"}));
    }
}
