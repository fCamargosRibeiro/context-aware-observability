package io.github.fcamargosribeiro.observability.componenttest;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Rejeição pela cadeia real do Spring Security (CA-09): o cliente recebe o header de correlação da requisição também
 * no 401 e no 403, porque o filtro de correlação roda antes da segurança. No servidor embarcado, porque a resposta
 * simulada do MockMvc aceita headers depois do {@code sendError} e esconderia um header gravado depois da cadeia.
 */
@SpringBootTest(classes = ComponentTestApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = "context-aware.correlation.trust-inbound=true")
class SecurityRejectionComponentTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    @LocalServerPort
    private int port;

    private final HttpClient client = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();

    // CA-09, sem autenticação
    @Test
    void givenUnauthenticatedCall_whenSecurityRejectsIt_then401CarriesTheRequestCorrelationId() throws Exception {
        // given
        var request = securedRequest("/secured/user", "rejeitado-401");

        // when
        HttpResponse<String> response = client.send(request.build(), HttpResponse.BodyHandlers.ofString());

        // then
        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.headers().allValues("X-Correlation-Id")).containsExactly("rejeitado-401");
    }

    // CA-09, sem permissão
    @Test
    void givenAuthenticatedCallWithoutPermission_whenSecurityRejectsIt_then403CarriesTheRequestCorrelationId()
            throws Exception {
        // given
        var request = securedRequest("/secured/admin", "rejeitado-403").header(HttpHeaders.AUTHORIZATION, basic(
                ComponentTestSecurityConfiguration.USER, ComponentTestSecurityConfiguration.PASSWORD));

        // when
        HttpResponse<String> response = client.send(request.build(), HttpResponse.BodyHandlers.ofString());

        // then
        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(response.headers().allValues("X-Correlation-Id")).containsExactly("rejeitado-403");
    }

    private HttpRequest.Builder securedRequest(String path, String correlationId) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .timeout(TIMEOUT).GET()
                .header("X-Correlation-Id", correlationId);
    }

    private static String basic(String user, String password) {
        return "Basic " + Base64.getEncoder()
                .encodeToString((user + ":" + password).getBytes(StandardCharsets.UTF_8));
    }
}
