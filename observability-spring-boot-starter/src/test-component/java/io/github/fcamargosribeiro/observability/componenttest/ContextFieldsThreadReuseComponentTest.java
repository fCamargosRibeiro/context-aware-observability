package io.github.fcamargosribeiro.observability.componenttest;

import ch.qos.logback.classic.spi.ILoggingEvent;
import io.github.fcamargosribeiro.observability.context.api.ExecutionContext;
import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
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

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Reuso da thread do contêiner no servidor embarcado real, com 1 thread de atendimento: o que uma requisição deixa
 * na thread aparece na entrada da seguinte, antes do filtro de correlação. Cobre os despachos que o MockMvc não
 * reproduz: o {@code ERROR} da página de erro (CA-10) e o {@code ASYNC}, em que o filtro não roda (ADR-0010).
 */
@SpringBootTest(classes = ComponentTestApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({ContextFieldsProbeConfiguration.class, ContextFieldsThreadReuseComponentTest.ThreadEntryProbe.class})
@TestPropertySource(properties = {
        "server.tomcat.threads.max=1",
        "server.tomcat.threads.min-spare=1",
        "context-aware.fields.channel-id.header=X-Channel-Id",
        "context-aware.fields.channel-id.policy=ALLOW",
        "context-aware.fields.end-to-end-id.policy=ALLOW",
        "context-aware.fields.pix-key.policy=MASK"
})
class ContextFieldsThreadReuseComponentTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    /** As chaves do MDC que uma requisição grava: o Correlation ID e os campos declarados. */
    private static final String[] REQUEST_MDC_KEYS = {"correlationId", "channel-id", "end-to-end-id", "pix-key"};
    private static final String CLEAN_ENTRY = "request entered with correlation ID none and context fields {}";
    private static final String BODY = """
            {"endToEndId": "E2E-1", "pixKey": "0b3c2f9e-6d1a-4c8e-9f2b-7a5d4e3c2b1a"}""";

    @LocalServerPort
    private int port;

    private final HttpClient client = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();

    // CA-10 no contêiner real: o despacho ERROR reabre a requisição com os campos e precisa fechá-la de novo
    @Test
    void givenUnhandledExceptionAfterBodyIsRead_whenNextRequestReusesTheThread_thenItStartsWithoutTheRequestContext()
            throws Exception {
        // given
        assertThat(post("/probe/body-fields/fail?handled=false", BODY).statusCode()).isEqualTo(500);

        // when
        ILoggingEvent entry = entryOfRequestWithoutFields();

        // then: na entrada, antes do filtro de correlação, a thread não traz contexto nem MDC da anterior
        assertThat(entry.getFormattedMessage()).isEqualTo(CLEAN_ENTRY);
        assertThat(entry.getMDCPropertyMap()).doesNotContainKeys(REQUEST_MDC_KEYS);
    }

    // ADR-0010: no despacho ASYNC, sem o escopo do filtro em volta, o advice não pode abrir um escopo que ninguém fecha
    @Test
    void givenAsyncDispatchToBodyEndpoint_whenNextRequestReusesTheThread_thenItStartsWithoutTheRequestContext()
            throws Exception {
        // given
        assertThat(post("/probe/body-fields/async-dispatch", BODY).statusCode()).isEqualTo(200);

        // when
        ILoggingEvent entry = entryOfRequestWithoutFields();

        // then: na entrada, antes do filtro de correlação, a thread não traz contexto nem MDC da anterior
        assertThat(entry.getFormattedMessage()).isEqualTo(CLEAN_ENTRY);
        assertThat(entry.getMDCPropertyMap()).doesNotContainKeys(REQUEST_MDC_KEYS);
    }

    /** Faz uma requisição sem campos e devolve o evento que o filtro de teste registrou na entrada dela. */
    private ILoggingEvent entryOfRequestWithoutFields() throws Exception {
        try (CapturedLogs entry = CapturedLogs.of(ThreadEntryProbe.LOG)) {
            assertThat(post("/probe/body-fields", "{}").statusCode()).isEqualTo(200);
            return assertThat(entry.events()).singleElement().actual();
        }
    }

    private HttpResponse<String> post(String path, String body) throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .timeout(TIMEOUT)
                .header("Content-Type", "application/json")
                .header("X-Channel-Id", "mobile")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    /**
     * Um filtro à frente de todos, inclusive do de correlação, que registra o contexto da thread na entrada de cada
     * requisição. Os {@code POST} de prova desta classe ficam sem CSRF, numa cadeia à frente da cadeia da suíte.
     */
    @TestConfiguration(proxyBeanMethods = false)
    static class ThreadEntryProbe {

        static final Logger LOG = LoggerFactory.getLogger(ThreadEntryProbe.class);

        @Bean
        FilterRegistrationBean<Filter> threadEntryProbeFilter() {
            Filter filter = (request, response, chain) -> {
                if (request instanceof HttpServletRequest http && http.getRequestURI().equals("/probe/body-fields")) {
                    ExecutionContext current = ExecutionContext.current();
                    LOG.info("request entered with correlation ID {} and context fields {}",
                            current.correlationId().orElse("none"), current.fields());
                }
                chain.doFilter(request, response);
            };
            var registration = new FilterRegistrationBean<>(filter);
            registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
            return registration;
        }

        @Bean
        @Order(Ordered.HIGHEST_PRECEDENCE)
        SecurityFilterChain threadReuseProbeSecurity(HttpSecurity http) throws Exception {
            return http
                    .securityMatcher("/probe/body-fields", "/probe/body-fields/fail",
                            "/probe/body-fields/async-dispatch")
                    .csrf(AbstractHttpConfigurer::disable)
                    .authorizeHttpRequests(requests -> requests.anyRequest().permitAll())
                    .build();
        }
    }
}
