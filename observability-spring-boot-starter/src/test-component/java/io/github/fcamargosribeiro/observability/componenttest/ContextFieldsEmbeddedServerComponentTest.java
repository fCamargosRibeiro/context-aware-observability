package io.github.fcamargosribeiro.observability.componenttest;

import ch.qos.logback.classic.spi.ILoggingEvent;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.context.TestPropertySource;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Despacho {@code ERROR} com os campos da SPEC-003 no servidor embarcado real, que encaminha a requisição para a
 * página de erro, o que o MockMvc não reproduz (CA-12, RF-11).
 */
@SpringBootTest(classes = ComponentTestApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({ContextFieldsProbeConfiguration.class, ErrorPageLoggingConfiguration.class,
        ContextFieldsEmbeddedServerComponentTest.FailingProbeSecurity.class})
@TestPropertySource(properties = {
        "context-aware.fields.channel-id.header=X-Channel-Id",
        "context-aware.fields.channel-id.policy=ALLOW",
        "context-aware.fields.legacy-id.header=X-Legacy-Id",
        "context-aware.fields.legacy-id.policy=ALLOW",
        "context-aware.fields.end-to-end-id.policy=ALLOW",
        "context-aware.fields.pix-key.policy=MASK"
})
class ContextFieldsEmbeddedServerComponentTest {

    private static final String STARTER_LOGGERS = "io.github.fcamargosribeiro.observability";
    private static final String TEST_LOGGERS = ContextFieldsEmbeddedServerComponentTest.class.getPackageName() + ".";
    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    /**
     * Um campo de header inválido ({@code legacy-id}) e um componente com nome não declarado ({@code payerDocument})
     * geram um DEBUG cada na requisição original; o despacho {@code ERROR} não pode repeti-los.
     */
    private static final String BODY = """
            {"endToEndId": "E2E-1", "pixKey": "0b3c2f9e-6d1a-4c8e-9f2b-7a5d4e3c2b1a", "payerDocument": "12345678901"}""";

    private static final Map<String, String> PROTECTED_FIELDS = Map.of(
            "channel-id", "mobile",
            "end-to-end-id", "E2E-1",
            "pix-key", "***2b1a");

    @LocalServerPort
    private int port;

    private final HttpClient client = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();

    // CA-12: exceção não tratada depois da leitura do body
    @Test
    void givenUnhandledExceptionAfterBodyIsRead_whenContainerForwardsToErrorPage_thenErrorPageEventsCarryAllFields()
            throws Exception {
        // given
        HttpResponse<String> response;
        List<ILoggingEvent> starterEvents;
        try (CapturedLogs endpoint = CapturedLogs.of(ContextFieldsProbeController.LOG);
             CapturedLogs errorPage = CapturedLogs.of(ErrorPageLoggingConfiguration.LOG);
             CapturedLogs starter = CapturedLogs.atDebug(STARTER_LOGGERS)) {

            // when
            response = callFailingEndpoint(false);
            starterEvents = starter.eventsOutside(TEST_LOGGERS);

            // then: a página de erro traz o Correlation ID e todos os campos protegidos da requisição original
            assertThat(response.statusCode()).isEqualTo(500);
            String loggedId = assertThat(endpoint.mdcValues("correlationId")).singleElement().actual();
            assertThat(errorPage.events()).isNotEmpty().allSatisfy(event -> {
                assertThat(event.getMDCPropertyMap()).containsEntry("correlationId", loggedId);
                assertThat(event.getMDCPropertyMap()).containsAllEntriesOf(PROTECTED_FIELDS);
                assertThat(event.getMDCPropertyMap()).doesNotContainKey("legacy-id");
            });
        }
        // nenhum novo DEBUG de campo: só os dois da requisição original
        assertThat(starterEvents).extracting(ILoggingEvent::getFormattedMessage).satisfiesExactlyInAnyOrder(
                message -> assertThat(message).contains("legacy-id"),
                message -> assertThat(message).contains("payerDocument"));
    }

    // CA-12: com @ExceptionHandler, o evento dele traz os campos do body
    @Test
    void givenHandledExceptionAfterBodyIsRead_whenHandlerLogs_thenItsEventCarriesTheBodyFields() throws Exception {
        // given
        try (CapturedLogs handler = CapturedLogs.of(ContextFieldsProbeController.HANDLER_LOG)) {

            // when
            HttpResponse<String> response = callFailingEndpoint(true);

            // then
            assertThat(response.statusCode()).isEqualTo(409);
            assertThat(handler.events()).singleElement().satisfies(event ->
                    assertThat(event.getMDCPropertyMap()).containsAllEntriesOf(PROTECTED_FIELDS));
        }
    }

    private HttpResponse<String> callFailingEndpoint(boolean handled) throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(URI.create(
                        "http://localhost:" + port + "/probe/body-fields/fail?handled=" + handled))
                .timeout(TIMEOUT)
                .header("Content-Type", "application/json")
                .header("X-Channel-Id", "mobile")
                .header("X-Legacy-Id", "valor inválido")
                .POST(HttpRequest.BodyPublishers.ofString(BODY))
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    /**
     * No servidor real não há o {@code csrf()} do MockMvc: só o {@code POST} de prova deste teste fica sem CSRF, numa
     * cadeia à frente da cadeia da suíte, que continua valendo para o resto.
     */
    @TestConfiguration(proxyBeanMethods = false)
    static class FailingProbeSecurity {

        @Bean
        @Order(Ordered.HIGHEST_PRECEDENCE)
        SecurityFilterChain failingBodyProbeSecurity(HttpSecurity http) throws Exception {
            return http
                    .securityMatcher("/probe/body-fields/fail")
                    .csrf(AbstractHttpConfigurer::disable)
                    .authorizeHttpRequests(requests -> requests.anyRequest().permitAll())
                    .build();
        }
    }
}
