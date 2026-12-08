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
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.core.env.MapPropertySource;

import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Inicialização de um contexto servlet mínimo com as auto-configurações do starter quando a chave do MDC também é
 * um campo de correlação do baggage do tracing (CA-19 da SPEC-002). A regra protege o Correlation ID nos logs da
 * entrada, por isso vale com a propagação ligada ou desligada.
 */
class MdcKeyCollisionStartupComponentTest {

    private static final String MDC_KEY_PROPERTY = "context-aware.correlation.mdc-key";
    private static final String CORRELATION_FIELDS = "management.tracing.baggage.correlation.fields";

    /** Pacote do Micrometer Tracing, removido do classpath numa das variantes. */
    private static final String MICROMETER_TRACING = "io.micrometer.tracing";

    private final WebApplicationContextRunner runner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(MdcAutoConfiguration.class,
                    WebMvcCorrelationAutoConfiguration.class, RestClientCorrelationAutoConfiguration.class));

    // CA-19
    @Test
    void givenDefaultMdcKeyInCorrelationFieldsAndPropagationDisabled_whenContextStarts_thenStartupFailsNamingBothProperties() {
        // given
        var colliding = runner.withPropertyValues("context-aware.propagation.enabled=false",
                CORRELATION_FIELDS + "=correlationId");

        // when / then
        colliding.run(context -> {
            assertThat(context).hasFailed();
            assertThat(NestedExceptionUtils.getMostSpecificCause(context.getStartupFailure()))
                    .hasMessageContaining(MDC_KEY_PROPERTY)
                    .hasMessageContaining(CORRELATION_FIELDS);
        });
    }

    // CA-19, com a propagação ligada e desligada
    @ParameterizedTest(name = "{0}, propagation.enabled={1}")
    @MethodSource("collisions")
    void givenMdcKeyListedInCorrelationFields_whenContextStarts_thenStartupFailsNamingBothProperties(
            String description, boolean propagationEnabled, String[] properties) {
        // given
        var colliding = runner.withPropertyValues(properties)
                .withPropertyValues("context-aware.propagation.enabled=" + propagationEnabled);

        // when / then
        colliding.run(context -> {
            assertThat(context).hasFailed();
            assertThat(NestedExceptionUtils.getMostSpecificCause(context.getStartupFailure()))
                    .hasMessageContaining(MDC_KEY_PROPERTY)
                    .hasMessageContaining(CORRELATION_FIELDS);
        });
    }

    // CA-19, valor indexado com espaços em volta, que o .properties preserva
    @Test
    void givenIndexedCorrelationFieldWithSurroundingSpaces_whenContextStarts_thenStartupFails() {
        // given
        var padded = runner.withInitializer(context -> context.getEnvironment().getPropertySources()
                .addFirst(new MapPropertySource("raw-test-property",
                        Map.of(CORRELATION_FIELDS + "[0]", " correlationId "))));

        // when / then
        padded.run(context -> {
            assertThat(context).hasFailed();
            assertThat(NestedExceptionUtils.getMostSpecificCause(context.getStartupFailure()))
                    .hasMessageContaining(MDC_KEY_PROPERTY)
                    .hasMessageContaining(CORRELATION_FIELDS);
        });
    }

    // CA-19, com inicialização preguiçosa: a falha continua na subida
    @Test
    void givenLazyInitializationAndMdcKeyInCorrelationFields_whenContextStarts_thenStartupStillFails() {
        // given: o mesmo pós-processador que spring.main.lazy-initialization=true registra no SpringApplication
        var lazy = runner.withInitializer(context -> context.addBeanFactoryPostProcessor(
                        new LazyInitializationBeanFactoryPostProcessor()))
                .withPropertyValues(CORRELATION_FIELDS + "=correlationId");

        // when / then
        lazy.run(context -> {
            assertThat(context).hasFailed();
            assertThat(NestedExceptionUtils.getMostSpecificCause(context.getStartupFailure()))
                    .hasMessageContaining(MDC_KEY_PROPERTY)
                    .hasMessageContaining(CORRELATION_FIELDS);
        });
    }

    // CA-19, sem o Micrometer Tracing ou sem o spring-boot-restclient no classpath
    @ParameterizedTest(name = "sem {0}")
    @ValueSource(strings = {MICROMETER_TRACING, "org.springframework.boot.restclient"})
    void givenOptionalModuleAbsentAndMdcKeyInCorrelationFields_whenContextStarts_thenStartupFails(String absent) {
        // given
        var withoutModule = runner.withClassLoader(new FilteredClassLoader(absent))
                .withPropertyValues(CORRELATION_FIELDS + "=correlationId");

        // when / then
        withoutModule.run(context -> {
            assertThat(context).hasFailed();
            assertThat(NestedExceptionUtils.getMostSpecificCause(context.getStartupFailure()))
                    .hasMessageContaining(MDC_KEY_PROPERTY)
                    .hasMessageContaining(CORRELATION_FIELDS);
        });
    }

    // CA-19, chave do MDC só em remote-fields, ou campo alheio em correlation.fields
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"management.tracing.baggage.remote-fields=correlationId",
            CORRELATION_FIELDS + "=tenant,correlationIdOrigin"})
    void givenMdcKeyNotInCorrelationFields_whenContextStarts_thenItStarts(String property) {
        // given
        var notColliding = runner.withPropertyValues(property);

        // when / then
        notColliding.run(context -> assertThat(context).hasNotFailed());
    }

    // CA-19, só a chave efetiva decide: com mdc-key configurada, o padrão em correlation.fields é um campo alheio
    @Test
    void givenConfiguredMdcKeyAndDefaultKeyInCorrelationFields_whenContextStarts_thenItStarts() {
        // given
        var configuredKey = runner.withPropertyValues(MDC_KEY_PROPERTY + "=fluxoId", CORRELATION_FIELDS + "=correlationId");

        // when / then
        configuredKey.run(context -> assertThat(context).hasNotFailed());
    }

    // CA-19, starter desligado
    @Test
    void givenStarterDisabledAndMdcKeyInCorrelationFields_whenContextStarts_thenItStarts() {
        // given
        var disabled = runner.withPropertyValues("context-aware.enabled=false", CORRELATION_FIELDS + "=correlationId");

        // when / then
        disabled.run(context -> assertThat(context).hasNotFailed());
    }

    // CA-19, aplicação que não é web servlet
    @Test
    void givenNonWebApplicationAndMdcKeyInCorrelationFields_whenContextStarts_thenItStarts() {
        // given
        var nonWeb = new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(MdcAutoConfiguration.class,
                        WebMvcCorrelationAutoConfiguration.class, RestClientCorrelationAutoConfiguration.class))
                .withPropertyValues(CORRELATION_FIELDS + "=correlationId");

        // when / then
        nonWeb.run(context -> assertThat(context).hasNotFailed());
    }

    static Stream<Arguments> collisions() {
        return Stream.of(true, false).flatMap(propagationEnabled -> Stream.of(
                Arguments.of("padrão omitido", propagationEnabled,
                        new String[] {CORRELATION_FIELDS + "=X-Other,correlationId"}),
                Arguments.of("padrão omitido, outra caixa", propagationEnabled,
                        new String[] {CORRELATION_FIELDS + "=CORRELATIONID"}),
                Arguments.of("chave configurada", propagationEnabled,
                        new String[] {MDC_KEY_PROPERTY + "=fluxoId", CORRELATION_FIELDS + "=tenant,fluxoId"}),
                Arguments.of("chave configurada, outra caixa", propagationEnabled,
                        new String[] {MDC_KEY_PROPERTY + "=fluxoId", CORRELATION_FIELDS + "=FluxoID"})));
    }
}
