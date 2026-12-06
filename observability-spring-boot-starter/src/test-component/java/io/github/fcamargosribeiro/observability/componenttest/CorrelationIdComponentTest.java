package io.github.fcamargosribeiro.observability.componenttest;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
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
