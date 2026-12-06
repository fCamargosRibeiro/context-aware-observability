package io.github.fcamargosribeiro.observability.componenttest;

import ch.qos.logback.classic.spi.ILoggingEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Coexistência com o Micrometer Tracing (CA-16): o filtro de correlação roda dentro do span HTTP e não remove o
 * {@code traceId} nem o {@code spanId} do MDC, nem dentro nem depois dele.
 * <p>
 * No endpoint, só o {@code traceId} é comparado: componentes entre o filtro e o endpoint podem abrir spans filhos
 * (com o Spring Security da aplicação de teste e a observação dele ativa, o endpoint vê o {@code spanId} do span da
 * segurança). Depois do filtro, ainda sob o span HTTP, os dois identificadores são os lidos antes dele.
 */
@SpringBootTest(classes = ComponentTestApplication.class)
@AutoConfigureMockMvc
@Import(ObservationProbeConfiguration.class)
@TestPropertySource(properties = {
        "context-aware.correlation.trust-inbound=true",
        "management.tracing.sampling.probability=1.0"})
class TracingCoexistenceComponentTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObservationProbeConfiguration.ObservedSpan observedSpan;

    private CapturedLogs endpointLogs;
    private CapturedLogs afterFilterLogs;

    @BeforeEach
    void captureLogs() {
        endpointLogs = CapturedLogs.of(ProbeController.LOG);
        afterFilterLogs = CapturedLogs.of(ObservationProbeConfiguration.LOG);
    }

    @AfterEach
    void releaseLogs() {
        endpointLogs.close();
        afterFilterLogs.close();
    }

    // CA-16, configuração padrão (observação do Spring Security ativa)
    @Test
    void givenActiveTracingAndTrustedHeader_whenRequestCrossesTheFilter_thenTracingIdsStayInsideAndAfterIt()
            throws Exception {
        // given
        var request = get("/probe").header("X-Correlation-Id", "fluxo-A");

        // when
        mvc.perform(request).andReturn();

        // then
        assertTracingIdsSurviveTheFilter(observedSpan);
    }

    // CA-16, observação do Spring Security desligada
    /**
     * Sem spans da segurança entre o filtro e o endpoint, o {@code traceId} do endpoint depende só do starter: é esta
     * variante que detecta um {@code MDC.clear()} na ativação do escopo, que o span da segurança mascararia.
     */
    @Nested
    @TestPropertySource(properties = "management.observations.enable.spring.security=false")
    class GivenSecurityObservationDisabled {

        @Autowired
        private MockMvc mvc;

        @Autowired
        private ObservationProbeConfiguration.ObservedSpan observedSpan;

        @Test
        void whenRequestCrossesTheFilter_thenTracingIdsStayInsideAndAfterIt() throws Exception {
            // given
            var request = get("/probe").header("X-Correlation-Id", "fluxo-A");

            // when
            mvc.perform(request).andReturn();

            // then
            assertTracingIdsSurviveTheFilter(observedSpan);
        }
    }

    private void assertTracingIdsSurviveTheFilter(ObservationProbeConfiguration.ObservedSpan observedSpan) {
        String traceId = observedSpan.traceId();
        String spanId = observedSpan.spanId();
        assertThat(traceId).as("traceId read from the HTTP span before the filter").isNotBlank();
        assertThat(spanId).as("spanId read from the HTTP span before the filter").isNotBlank();
        Map<String, String> endpointMdc = singleEvent(endpointLogs).getMDCPropertyMap();
        assertThat(endpointMdc)
                .containsEntry("correlationId", "fluxo-A")
                .containsEntry("traceId", traceId);
        Map<String, String> afterFilterMdc = singleEvent(afterFilterLogs).getMDCPropertyMap();
        assertThat(afterFilterMdc)
                .containsEntry("traceId", traceId)
                .containsEntry("spanId", spanId);
    }

    private static ILoggingEvent singleEvent(CapturedLogs logs) {
        return assertThat(logs.events()).singleElement().actual();
    }
}
