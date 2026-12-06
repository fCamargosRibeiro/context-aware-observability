package io.github.fcamargosribeiro.observability.componenttest;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Starter desabilitado (CA-13): a aplicação com {@code context-aware.enabled=false} responde, quanto à correlação,
 * como a mesma aplicação sem o starter. A execução de referência exclui as auto-configurações do starter, o efeito
 * de não tê-lo como dependência. As duas rodam em servidor embarcado e recebem a mesma chamada.
 */
class StarterDisabledComponentTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    private static final String WITHOUT_STARTER = "--spring.autoconfigure.exclude="
            + "io.github.fcamargosribeiro.observability.mdc.MdcAutoConfiguration,"
            + "io.github.fcamargosribeiro.observability.integration.webmvc.WebMvcCorrelationAutoConfiguration";

    private static final String STARTER_DISABLED = "--context-aware.enabled=false";

    private final HttpClient client = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();

    // CA-13
    @ParameterizedTest
    @ValueSource(strings = {"/probe", "/probe/own-correlation"})
    void givenSameCallToAppWithoutStarterAndWithStarterDisabled_whenBothServeIt_thenCorrelationIsEquivalent(String path)
            throws Exception {
        // given
        Observation reference = serve(WITHOUT_STARTER, path);

        // when
        Observation disabled = serve(STARTER_DISABLED, path);

        // then
        assertThat(disabled).isEqualTo(reference);
        if (path.equals("/probe")) {
            assertThat(disabled).isEqualTo(new Observation(200, List.of(), singletonNull()));
        } else {
            assertThat(disabled).isEqualTo(new Observation(200,
                    List.of(ProbeController.APP_DEFINED_ID), List.of(ProbeController.APP_DEFINED_ID)));
        }
    }

    /** O que se observa da correlação numa chamada: status, header de resposta e chave no evento do endpoint. */
    private record Observation(int status, List<String> correlationHeader, List<String> loggedCorrelationIds) {
    }

    private Observation serve(String configuration, String path) throws IOException, InterruptedException {
        try (ConfigurableApplicationContext app = new SpringApplicationBuilder(ComponentTestApplication.class)
                .run("--server.port=0", configuration);
             CapturedLogs endpointLogs = CapturedLogs.of(ProbeController.LOG)) {
            int port = app.getEnvironment().getRequiredProperty("local.server.port", Integer.class);
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                    .timeout(TIMEOUT)
                    .header("X-Correlation-Id", "client-id")
                    .GET()
                    .build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            return new Observation(response.statusCode(), response.headers().allValues("X-Correlation-Id"),
                    endpointLogs.mdcValues("correlationId"));
        }
    }

    private static List<String> singletonNull() {
        return Collections.singletonList(null);
    }
}
