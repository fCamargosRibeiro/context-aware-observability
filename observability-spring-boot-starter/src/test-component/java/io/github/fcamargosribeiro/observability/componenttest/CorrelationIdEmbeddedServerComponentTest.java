package io.github.fcamargosribeiro.observability.componenttest;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Borda HTTP com o servidor embarcado real: o que o contêiner entrega ao cliente e o que se registra no caminho de
 * erro, que o MockMvc não reproduz.
 */
@SpringBootTest(classes = ComponentTestApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(ErrorPageLoggingConfiguration.class)
class CorrelationIdEmbeddedServerComponentTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    @LocalServerPort
    private int port;

    private final HttpClient client = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();

    private CapturedLogs endpointLogs;
    private CapturedLogs errorPageLogs;

    @BeforeEach
    void captureLogs() {
        endpointLogs = CapturedLogs.of(ProbeController.LOG);
        errorPageLogs = CapturedLogs.of(ErrorPageLoggingConfiguration.LOG);
    }

    @AfterEach
    void releaseLogs() {
        endpointLogs.close();
        errorPageLogs.close();
    }

    // CA-22
    @Test
    void givenEndpointThatLogsAndThrowsUnhandledException_whenClientCalls_thenFinal500CarriesTheLoggedId()
            throws Exception {
        // given: endpoint que registra um evento e lança exceção não tratada

        // when
        HttpResponse<String> response = callFailingEndpoint(port, "/probe/fail", null);

        // then
        assertThat(response.statusCode()).isEqualTo(500);
        assertThat(response.headers().allValues("X-Correlation-Id")).containsExactly(loggedId());
    }

    // CA-22, headers limpos antes da exceção
    @Test
    void givenEndpointThatResetsResponseBeforeUnhandledException_whenClientCalls_thenFinal500StillCarriesTheLoggedId()
            throws Exception {
        // given: endpoint que registra um evento, chama response.reset() e lança exceção não tratada

        // when
        HttpResponse<String> response = callFailingEndpoint(port, "/probe/fail-after-reset", null);

        // then
        assertThat(response.statusCode()).isEqualTo(500);
        assertThat(response.headers().allValues("X-Correlation-Id")).containsExactly(loggedId());
    }

    // CA-25, confiança desligada (padrão)
    @Test
    void givenUnhandledException_whenContainerForwardsToErrorPage_thenErrorPageEventsCarryTheRequestId()
            throws Exception {
        // given: confiança desligada, então o header recebido é descartado e um UUID é gerado

        // when
        HttpResponse<String> response = callFailingEndpoint(port, "/probe/fail", "ignored-by-edge");

        // then
        assertErrorPageEventsShareTheRequestId(response);
    }

    // CA-25, confiança ligada
    @Nested
    @TestPropertySource(properties = "context-aware.correlation.trust-inbound=true")
    class GivenTrustInboundEnabled {

        @LocalServerPort
        private int port;

        @Test
        void whenContainerForwardsToErrorPage_thenErrorPageEventsCarryTheReceivedId() throws Exception {
            // given: confiança ligada, então o header recebido "A" vira o Correlation ID

            // when
            HttpResponse<String> response = callFailingEndpoint(port, "/probe/fail", "A");

            // then
            assertErrorPageEventsShareTheRequestId(response);
            assertThat(response.headers().allValues("X-Correlation-Id")).containsExactly("A");
        }
    }

    private void assertErrorPageEventsShareTheRequestId(HttpResponse<String> response) {
        assertThat(response.statusCode()).isEqualTo(500);
        String loggedId = loggedId();
        assertThat(errorPageLogs.mdcValues("correlationId")).isNotEmpty().containsOnly(loggedId);
        assertThat(response.headers().allValues("X-Correlation-Id")).containsExactly(loggedId);
    }

    /** Falha com mensagem do AssertJ se o endpoint não registrou exatamente um evento com o ID. */
    private String loggedId() {
        return assertThat(endpointLogs.mdcValues("correlationId")).singleElement().isNotNull().actual();
    }

    private HttpResponse<String> callFailingEndpoint(int port, String path, String correlationHeader)
            throws IOException, InterruptedException {
        var builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .timeout(TIMEOUT).GET();
        if (correlationHeader != null) {
            builder.header("X-Correlation-Id", correlationHeader);
        }
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }
}
