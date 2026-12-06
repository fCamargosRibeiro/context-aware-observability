package io.github.fcamargosribeiro.samples.payment;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * O exemplo como o avaliador o usa (CA-24): a chamada documentada no README e a linha de log formatada pelo padrão
 * do próprio exemplo, lida na saída do console.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ExtendWith(OutputCaptureExtension.class)
class PaymentServiceComponentTest {

    /** O mesmo caminho da chamada do README. */
    private static final String README_CALL = "/pix/payments/E00000000202612061200FAKE0000001";

    private static final Pattern LOGGED_CORRELATION_ID = Pattern.compile("correlationId=([^\\]\\s]+)");

    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    @LocalServerPort
    private int port;

    // CA-24
    @Test
    void givenSampleLogFormat_whenReadmeCallIsMade_thenEndpointLineShowsTheResponseCorrelationId(CapturedOutput output)
            throws Exception {
        // given
        HttpRequest readmeCall = HttpRequest.newBuilder(URI.create("http://localhost:" + port + README_CALL))
                .timeout(TIMEOUT).GET().build();

        // when
        HttpResponse<String> response;
        try (HttpClient client = HttpClient.newHttpClient()) {
            response = client.send(readmeCall, HttpResponse.BodyHandlers.ofString());
        }

        // then
        assertThat(response.statusCode()).isEqualTo(200);
        String responseId = assertThat(response.headers().allValues("X-Correlation-Id")).singleElement().actual();
        String endpointLine = assertThat(output.getOut().lines().filter(line -> line.contains("Pix payment queried")))
                .singleElement().actual();
        Matcher logged = LOGGED_CORRELATION_ID.matcher(endpointLine);
        assertThat(logged.find()).as("correlationId in the formatted line: %s", endpointLine).isTrue();
        assertThat(logged.group(1)).isEqualTo(responseId);
    }
}
