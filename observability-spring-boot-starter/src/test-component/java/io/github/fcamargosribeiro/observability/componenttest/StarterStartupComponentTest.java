package io.github.fcamargosribeiro.observability.componenttest;

import io.github.fcamargosribeiro.observability.autoconfigure.api.ContextAwareProperties;
import io.github.fcamargosribeiro.observability.integration.webmvc.WebMvcCorrelationAutoConfiguration;
import io.github.fcamargosribeiro.observability.mdc.MdcAutoConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.MapPropertySource;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Inicialização de um contexto servlet mínimo com a auto-configuração do starter (CA-20).
 */
class StarterStartupComponentTest {

    private static final String STARTER_PACKAGE = "io.github.fcamargosribeiro.observability.";

    private final WebApplicationContextRunner runner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(MdcAutoConfiguration.class, WebMvcCorrelationAutoConfiguration.class));

    // CA-20, starter desabilitado com as demais propriedades omitidas
    @Test
    void givenStarterDisabled_whenContextStarts_thenNoStarterBeanIsRegistered() {
        // given
        var disabled = runner.withPropertyValues("context-aware.enabled=false");

        // when / then
        disabled.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(starterBeans(context)).isEmpty();
        });
    }

    // CA-20, configuração inválida com o starter habilitado
    @ParameterizedTest(name = "{0}=''{1}''")
    @MethodSource("invalidConfigurations")
    void givenInvalidConfiguration_whenContextStarts_thenStartupFailsNamingTheFullProperty(String property, String value) {
        // given
        var invalid = withRawProperty(runner, property, value);

        // when / then
        invalid.run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).rootCause().hasMessageContaining(property);
        });
    }

    // CA-20, starter desabilitado com cada configuração inválida
    @ParameterizedTest(name = "{0}=''{1}''")
    @MethodSource("invalidConfigurations")
    void givenStarterDisabledAndInvalidConfiguration_whenContextStarts_thenItStartsWithoutStarterBeans(
            String property, String value) {
        // given
        var disabledAndInvalid = withRawProperty(runner.withPropertyValues("context-aware.enabled=false"), property, value);

        // when / then
        disabledAndInvalid.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(starterBeans(context)).isEmpty();
        });
    }

    // CA-20, enabled com outra grafia de verdadeiro aceita pelo binder do Spring
    @ParameterizedTest(name = "context-aware.enabled={0}")
    @MethodSource("trueSpellings")
    void givenEnabledSpelledAsBinderTrue_whenContextStarts_thenStarterBeansAreRegistered(String value) {
        // given
        var enabled = runner.withPropertyValues("context-aware.enabled=" + value);

        // when / then
        enabled.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(starterBeans(context)).contains("contextAwareMdcProjection", "contextAwareCorrelationFilter");
        });
    }

    // CA-20, enabled com outra grafia de falso aceita pelo binder do Spring
    @ParameterizedTest(name = "context-aware.enabled={0}")
    @MethodSource("falseSpellings")
    void givenDisabledSpelledAsBinderFalse_whenContextStarts_thenNoStarterBeanIsRegistered(String value) {
        // given
        var disabled = runner.withPropertyValues("context-aware.enabled=" + value);

        // when / then
        disabled.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(starterBeans(context)).isEmpty();
        });
    }

    // A auto-configuração só vale para aplicações web servlet (spec, Implementation Decisions)
    @ParameterizedTest(name = "{0}=''{1}''")
    @MethodSource("invalidConfigurations")
    void givenNonWebApplicationWithInvalidConfiguration_whenContextStarts_thenItStartsWithoutStarterBeans(
            String property, String value) {
        // given
        var nonWeb = new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(MdcAutoConfiguration.class, WebMvcCorrelationAutoConfiguration.class))
                .withInitializer(context -> context.getEnvironment().getPropertySources()
                        .addFirst(new MapPropertySource("raw-test-property", Map.of(property, value))));

        // when / then
        nonWeb.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(starterBeans(context)).isEmpty();
        });
    }

    static Stream<String> trueSpellings() {
        return Stream.of("TRUE", "on", "yes", "1");
    }

    static Stream<String> falseSpellings() {
        return Stream.of("FALSE", "off", "no", "0");
    }

    // CA-20, propriedades omitidas
    @Test
    void givenPropertiesOmitted_whenContextStarts_thenItUsesTheDefaults() {
        // given: nenhuma propriedade context-aware.*

        // when / then
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(ContextAwareProperties.class).correlation())
                    .isEqualTo(new ContextAwareProperties.Correlation("X-Correlation-Id", "correlationId", true, false));
            assertThat(starterBeans(context)).contains("contextAwareMdcProjection", "contextAwareCorrelationFilter");
        });
    }

    static Stream<Arguments> invalidConfigurations() {
        return Stream.of(
                Arguments.of("context-aware.correlation.header", ""),
                Arguments.of("context-aware.correlation.header", "   "),
                Arguments.of("context-aware.correlation.mdc-key", ""),
                Arguments.of("context-aware.correlation.mdc-key", "   "),
                Arguments.of("context-aware.correlation.mdc-key", "traceId"),
                Arguments.of("context-aware.correlation.mdc-key", "spanId"),
                Arguments.of("context-aware.correlation.header", " X-Correlation-Id"),
                Arguments.of("context-aware.correlation.header", "X Correlation Id"),
                Arguments.of("context-aware.correlation.header", "X-Correlation-Id:"),
                Arguments.of("context-aware.correlation.header", "X-Correlation-Id\r\nX-Injected"),
                Arguments.of("context-aware.correlation.mdc-key", "traceId "),
                Arguments.of("context-aware.correlation.mdc-key", " correlationId"),
                Arguments.of("context-aware.correlation.mdc-key", "correlation\nId"));
    }

    /** Sem passar por {@code withPropertyValues}, que apara espaços e quebraria os casos de espaço nas pontas. */
    private static WebApplicationContextRunner withRawProperty(WebApplicationContextRunner runner, String property,
                                                               String value) {
        return runner.withInitializer(context -> context.getEnvironment().getPropertySources()
                .addFirst(new MapPropertySource("raw-test-property", Map.of(property, value))));
    }

    /** Beans cujo tipo é do starter ou do core, ou registros de filtro que envolvem um filtro deles. */
    private static List<String> starterBeans(ApplicationContext context) {
        return Arrays.stream(context.getBeanDefinitionNames())
                .filter(name -> isStarterType(context.getType(name)) || wrapsStarterFilter(context, name))
                .toList();
    }

    private static boolean isStarterType(Class<?> type) {
        return type != null && type.getName().startsWith(STARTER_PACKAGE);
    }

    private static boolean wrapsStarterFilter(ApplicationContext context, String name) {
        return context.getBean(name) instanceof FilterRegistrationBean<?> registration
                && isStarterType(registration.getFilter().getClass());
    }
}
