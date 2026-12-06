package io.github.fcamargosribeiro.observability.componenttest;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import io.github.fcamargosribeiro.observability.context.api.ContextActivationListener;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Enumeration;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

@SpringBootTest(classes = ComponentTestApplication.class)
@AutoConfigureMockMvc
class CorrelationIdComponentTest {

    private static final String UUID_V4 = "[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}";

    @Autowired
    private MockMvc mvc;

    private CapturedLogs logs;

    @BeforeEach
    void captureLogs() {
        logs = CapturedLogs.of(ProbeController.LOG);
    }

    @AfterEach
    void releaseLogs() {
        logs.close();
    }

    // CA-01
    @Test
    void givenDefaultConfigurationAndNoCorrelationHeader_whenRequestIsProcessed_thenGeneratedUuidIsSharedByContextLogsAndResponse()
            throws Exception {
        // given: configuração padrão e requisição sem header de correlação

        // when
        MvcResult result = mvc.perform(get("/probe")).andReturn();

        // then
        String responseHeader = result.getResponse().getHeader("X-Correlation-Id");
        String readByEndpoint = result.getResponse().getContentAsString();
        assertThat(responseHeader).matches(UUID_V4);
        assertThat(readByEndpoint).isEqualTo(responseHeader);
        assertThat(logs.mdcValues("correlationId")).containsExactly(responseHeader);
    }

    // Achado 7 da revisão de 2026-12-03: a Servlet API permite getHeaders devolver null quando o contêiner nega acesso
    @Test
    void givenContainerThatDeniesAccessToCorrelationHeader_whenRequestIsProcessed_thenGeneratedIdIsSharedByLogsAndResponse()
            throws Exception {
        // given
        var request = get("/probe").with(original -> {
            var denying = new MockHttpServletRequest(
                    original.getServletContext(), original.getMethod(), original.getRequestURI()) {
                @Override
                public Enumeration<String> getHeaders(String name) {
                    return "X-Correlation-Id".equalsIgnoreCase(name) ? null : super.getHeaders(name);
                }
            };
            return denying;
        });

        // when
        MvcResult result = mvc.perform(request).andReturn();

        // then
        String responseHeader = result.getResponse().getHeader("X-Correlation-Id");
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        assertThat(responseHeader).matches(UUID_V4);
        assertThat(logs.mdcValues("correlationId")).containsExactly(responseHeader);
    }

    // CA-07, propriedade trust-inbound omitida
    @ParameterizedTest(name = "{0}")
    @MethodSource("io.github.fcamargosribeiro.observability.componenttest.CorrelationIdComponentTest#receivedHeaders")
    void givenTrustInboundOmitted_whenHeaderArrives_thenReceivedValueIsIgnoredWithoutDiagnostic(
            String description, List<String> receivedValues) throws Exception {
        assertReceivedValuesAreIgnored(mvc, logs, receivedValues);
    }

    // CA-07, propriedade trust-inbound explicitamente false
    @Nested
    @TestPropertySource(properties = "context-aware.correlation.trust-inbound=false")
    class GivenTrustInboundExplicitlyFalse {

        @Autowired
        private MockMvc mvc;

        @ParameterizedTest(name = "{0}")
        @MethodSource("io.github.fcamargosribeiro.observability.componenttest.CorrelationIdComponentTest#receivedHeaders")
        void whenHeaderArrives_thenReceivedValueIsIgnoredWithoutDiagnostic(
                String description, List<String> receivedValues) throws Exception {
            assertReceivedValuesAreIgnored(mvc, logs, receivedValues);
        }
    }

    // CA-10
    @Nested
    @TestPropertySource(properties = "context-aware.correlation.return-in-response=false")
    class GivenReturnInResponseDisabled {

        @Autowired
        private MockMvc mvc;

        @Test
        void whenRequestIsProcessed_thenResponseHasNoHeaderAndLogsKeepCorrelationId() throws Exception {
            // given: devolução do ID na resposta desligada

            // when
            MvcResult result = mvc.perform(get("/probe")).andReturn();

            // then
            String readByEndpoint = result.getResponse().getContentAsString();
            assertThat(result.getResponse().containsHeader("X-Correlation-Id")).isFalse();
            assertThat(readByEndpoint).matches(UUID_V4);
            assertThat(logs.mdcValues("correlationId")).containsExactly(readByEndpoint);
        }
    }

    // Achado 4 da revisão de 2026-12-05: ContextActivationListener é público, e a aplicação pode declarar o seu
    @Nested
    @Import(GivenApplicationDeclaresItsOwnActivationListener.ApplicationListenerConfiguration.class)
    class GivenApplicationDeclaresItsOwnActivationListener {

        @Autowired
        private MockMvc mvc;

        @Test
        void whenRequestIsProcessed_thenContextStartsAndLogsAndResponseShareGeneratedId() throws Exception {
            // given: um bean ContextActivationListener da aplicação, além da projeção no MDC do starter

            // when
            MvcResult result = mvc.perform(get("/probe")).andReturn();

            // then
            String responseHeader = result.getResponse().getHeader("X-Correlation-Id");
            assertThat(responseHeader).matches(UUID_V4);
            assertThat(logs.mdcValues("correlationId")).containsExactly(responseHeader);
        }

        @TestConfiguration(proxyBeanMethods = false)
        static class ApplicationListenerConfiguration {

            @Bean
            ContextActivationListener applicationListener() {
                return activated -> () -> { };
            }
        }
    }

    @Nested
    @TestPropertySource(properties = "context-aware.correlation.trust-inbound=true")
    class GivenTrustInboundEnabled {

        @Autowired
        private MockMvc mvc;

        // CA-17 (seam 1)
        @Test
        void whenEndpointOpensNestedScopeB_thenEventsFollowTheActiveScopeABA() throws Exception {
            // given
            var request = get("/probe/nested").header("X-Correlation-Id", "A");

            // when
            mvc.perform(request).andReturn();

            // then
            assertThat(logs.mdcValues("correlationId")).containsExactly("A", "B", "A");
        }

        // CA-02
        @Test
        void whenValidCorrelationIdArrives_thenLogsAndResponseKeepItExactly() throws Exception {
            // given
            var request = get("/probe").header("X-Correlation-Id", "abc-123.X_9");

            // when
            MvcResult result = mvc.perform(request).andReturn();

            // then
            assertThat(result.getResponse().getHeaders("X-Correlation-Id")).containsExactly("abc-123.X_9");
            assertThat(result.getResponse().getContentAsString()).isEqualTo("abc-123.X_9");
            assertThat(logs.mdcValues("correlationId")).containsExactly("abc-123.X_9");
        }

        // CA-03 (seam 1)
        @ParameterizedTest(name = "{0}")
        @MethodSource("io.github.fcamargosribeiro.observability.componenttest.CorrelationIdComponentTest#invalidHeaderValues")
        void whenInvalidCorrelationIdArrives_thenNewIdIsUsedAndSingleDebugDiagnosticOmitsReceivedValue(
                String description, String received, String expectedReason) throws Exception {
            // given
            var request = get("/probe").header("X-Correlation-Id", received);

            // when
            MvcResult result;
            List<ILoggingEvent> starterEvents;
            try (CapturedLogs captured = CapturedLogs.atDebug(STARTER_LOGGERS)) {
                result = mvc.perform(request).andReturn();
                starterEvents = captured.eventsOutside(TEST_LOGGERS);
            }

            // then
            String newId = result.getResponse().getHeader("X-Correlation-Id");
            assertThat(newId).matches(UUID_V4);
            assertThat(logs.mdcValues("correlationId")).containsExactly(newId);
            assertThat(starterEvents).singleElement().satisfies(diagnostic -> {
                assertThat(diagnostic.getLevel()).isEqualTo(Level.DEBUG);
                assertThat(diagnostic.getFormattedMessage()).contains(expectedReason).doesNotContain(FORGED_MARKER);
                assertThat(diagnostic.getMDCPropertyMap()).containsEntry("correlationId", newId);
                assertThat(diagnostic.getMDCPropertyMap().values()).noneMatch(value -> value.contains(FORGED_MARKER));
            });
        }

        // CA-05
        @ParameterizedTest(name = "valor \"{0}\"")
        @ValueSource(strings = {"", "   "})
        void whenSingleEmptyOrBlankValueArrives_thenGeneratesIdWithoutDiagnostic(String received) throws Exception {
            // given
            var request = get("/probe").header("X-Correlation-Id", received);

            // when
            MvcResult result;
            List<ILoggingEvent> starterEvents;
            try (CapturedLogs captured = CapturedLogs.atDebug(STARTER_LOGGERS)) {
                result = mvc.perform(request).andReturn();
                starterEvents = captured.eventsOutside(TEST_LOGGERS);
            }

            // then
            String generated = result.getResponse().getHeader("X-Correlation-Id");
            assertThat(generated).matches(UUID_V4);
            assertThat(logs.mdcValues("correlationId")).containsExactly(generated);
            assertThat(starterEvents).isEmpty();
        }

        // CA-06
        @ParameterizedTest(name = "{0}")
        @MethodSource("io.github.fcamargosribeiro.observability.componenttest.CorrelationIdComponentTest#repeatedHeaderValues")
        void whenCorrelationHeaderArrivesTwice_thenNewIdAndSingleRepeatedDiagnosticWithoutReceivedValues(
                String description, String first, String second) throws Exception {
            // given
            var request = get("/probe").header("X-Correlation-Id", first).header("X-Correlation-Id", second);

            // when
            MvcResult result;
            List<ILoggingEvent> starterEvents;
            try (CapturedLogs captured = CapturedLogs.atDebug(STARTER_LOGGERS)) {
                result = mvc.perform(request).andReturn();
                starterEvents = captured.eventsOutside(TEST_LOGGERS);
            }

            // then
            String newId = result.getResponse().getHeader("X-Correlation-Id");
            assertThat(newId).matches(UUID_V4);
            assertThat(logs.mdcValues("correlationId")).containsExactly(newId);
            assertThat(starterEvents).singleElement().satisfies(diagnostic -> {
                assertThat(diagnostic.getLevel()).isEqualTo(Level.DEBUG);
                assertThat(diagnostic.getFormattedMessage()).contains("REPEATED").doesNotContain(FORGED_MARKER);
                assertThat(diagnostic.getMDCPropertyMap()).containsEntry("correlationId", newId);
                assertThat(diagnostic.getMDCPropertyMap().values()).noneMatch(value -> value.contains(FORGED_MARKER));
            });
        }

        // CA-06: um intermediário pode juntar linhas repetidas numa só, separada por vírgula (RFC 9110 §5.3)
        @Test
        void whenCorrelationHeaderArrivesAsSingleCommaSeparatedLine_thenNewIdAndSingleRepeatedDiagnosticWithoutReceivedValues()
                throws Exception {
            // given
            var request = get("/probe").header("X-Correlation-Id", FORGED_MARKER + "-a, " + FORGED_MARKER + "-b");

            // when
            MvcResult result;
            List<ILoggingEvent> starterEvents;
            try (CapturedLogs captured = CapturedLogs.atDebug(STARTER_LOGGERS)) {
                result = mvc.perform(request).andReturn();
                starterEvents = captured.eventsOutside(TEST_LOGGERS);
            }

            // then
            String newId = result.getResponse().getHeader("X-Correlation-Id");
            assertThat(newId).matches(UUID_V4);
            assertThat(logs.mdcValues("correlationId")).containsExactly(newId);
            assertThat(starterEvents).singleElement().satisfies(diagnostic -> {
                assertThat(diagnostic.getLevel()).isEqualTo(Level.DEBUG);
                assertThat(diagnostic.getFormattedMessage()).contains("REPEATED").doesNotContain(FORGED_MARKER);
                assertThat(diagnostic.getMDCPropertyMap()).containsEntry("correlationId", newId);
                assertThat(diagnostic.getMDCPropertyMap().values()).noneMatch(value -> value.contains(FORGED_MARKER));
            });
        }
    }

    static Stream<Arguments> repeatedHeaderValues() {
        return Stream.of(
                Arguments.of("valores distintos", FORGED_MARKER + "-a", FORGED_MARKER + "-b"),
                Arguments.of("valores iguais", FORGED_MARKER, FORGED_MARKER),
                Arguments.of("ambos vazios", "", ""));
    }

    private static final String STARTER_LOGGERS = "io.github.fcamargosribeiro.observability";
    private static final String TEST_LOGGERS = CorrelationIdComponentTest.class.getPackageName() + ".";
    private static final String FORGED_MARKER = "FORJADO";

    static Stream<Arguments> invalidHeaderValues() {
        return Stream.of(
                // Espaços nas pontas não entram aqui: o contêiner HTTP os remove antes do filtro (RF-06).
                Arguments.of("espaço interno", FORGED_MARKER + " 9", "INVALID_FORMAT"),
                Arguments.of("129 caracteres", FORGED_MARKER + "a".repeat(122), "TOO_LONG"),
                Arguments.of("caractere de controle", FORGED_MARKER + "\u0001", "CONTROL_CHARACTER"),
                Arguments.of("tabulação", FORGED_MARKER + "\tx", "CONTROL_CHARACTER"),
                Arguments.of("CR/LF", FORGED_MARKER + "\r\nX-Injected: 1", "CONTROL_CHARACTER"));
    }

    static Stream<Arguments> receivedHeaders() {
        return Stream.of(
                Arguments.of("valor válido", List.of("abc-123.X_9")),
                Arguments.of("valor inválido", List.of(" AbC-9 ")),
                Arguments.of("valor repetido", List.of("abc-123", "def-456")));
    }

    private static void assertReceivedValuesAreIgnored(MockMvc mvc, CapturedLogs logs, List<String> receivedValues)
            throws Exception {
        // given
        var request = get("/probe");
        receivedValues.forEach(value -> request.header("X-Correlation-Id", value));

        // when
        MvcResult result;
        try (CapturedLogs starterLogs = CapturedLogs.atDebug("io.github.fcamargosribeiro.observability")) {
            result = mvc.perform(request).andReturn();

            // then: nenhum evento do starter; só os do controller de teste, que está sob o mesmo pacote base
            assertThat(starterLogs.loggerNames())
                    .filteredOn(name -> !name.startsWith(CorrelationIdComponentTest.class.getPackageName() + "."))
                    .isEmpty();
        }
        String responseHeader = result.getResponse().getHeader("X-Correlation-Id");
        assertThat(responseHeader).matches(UUID_V4);
        assertThat(result.getResponse().getHeaders("X-Correlation-Id")).containsExactly(responseHeader);
        assertThat(logs.mdcValues("correlationId")).containsExactly(responseHeader);
    }
}
