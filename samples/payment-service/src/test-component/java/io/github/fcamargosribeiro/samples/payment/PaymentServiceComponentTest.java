package io.github.fcamargosribeiro.samples.payment;

import io.github.fcamargosribeiro.samples.account.AccountServiceApplication;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Os exemplos como o avaliador os usa: a chamada documentada no README e as linhas de log formatadas pelo padrão
 * dos próprios exemplos, lidas na saída do console (CA-24 da SPEC-001, CA-16 da SPEC-002).
 * <p>
 * O {@code account-service} sobe antes, numa porta efêmera, com a configuração dele; o {@code payment-service} o
 * chama pela URL informada na propriedade do exemplo. Os dois rodam na mesma JVM e dividem o Logback, por isso os
 * dois exemplos usam o mesmo formato de log.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ExtendWith(OutputCaptureExtension.class)
class PaymentServiceComponentTest {

    /** O mesmo caminho da chamada do README. */
    private static final String README_CALL = "/pix/payments/E00000000202612061200FAKE0000001";

    private static final Pattern LOGGED_CORRELATION_ID = Pattern.compile("correlationId=([^\\]\\s]+)");
    private static final Pattern LOGGED_TRACE_ID = Pattern.compile("traceId=([^\\]\\s]+)");

    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    private static ConfigurableApplicationContext accountService;

    @LocalServerPort
    private int port;

    @BeforeAll
    static void startAccountService() {
        accountService = new SpringApplicationBuilder(AccountServiceApplication.class)
                .properties("spring.config.name=" + AccountServiceApplication.CONFIG_NAME)
                .run("--server.port=0");
    }

    @AfterAll
    static void stopAccountService() {
        // Se o account-service não subiu, a falha do @BeforeAll já foi reportada; não somar um NPE a ela.
        if (accountService != null) {
            accountService.close();
        }
    }

    @DynamicPropertySource
    static void accountServiceUrl(DynamicPropertyRegistry registry) {
        registry.add("account-service.base-url", () -> "http://localhost:"
                + accountService.getEnvironment().getRequiredProperty("local.server.port"));
    }

    // CA-24 da SPEC-001
    @Test
    void givenSampleLogFormat_whenReadmeCallIsMade_thenEndpointLineShowsTheResponseCorrelationId(CapturedOutput output)
            throws Exception {
        // given / when
        HttpResponse<String> response = callReadmeEndpoint();

        // then
        assertThat(response.statusCode()).isEqualTo(200);
        String responseId = assertThat(response.headers().allValues("X-Correlation-Id")).singleElement().actual();
        assertThat(logged(LOGGED_CORRELATION_ID, singleLine(output, "Pix payment queried"))).isEqualTo(responseId);
    }

    // CA-16 da SPEC-002
    @Test
    void givenPaymentCallingAccountService_whenReadmeCallIsMade_thenBothEndpointLinesShowTheSameCorrelationAndTraceIds(
            CapturedOutput output) throws Exception {
        // given / when
        HttpResponse<String> response = callReadmeEndpoint();

        // then
        assertThat(response.statusCode()).isEqualTo(200);
        String responseId = assertThat(response.headers().allValues("X-Correlation-Id")).singleElement().actual();
        String paymentLine = singleLine(output, "Pix payment queried");
        String accountLine = singleLine(output, "Account queried");
        assertThat(logged(LOGGED_CORRELATION_ID, paymentLine)).isEqualTo(responseId);
        assertThat(logged(LOGGED_CORRELATION_ID, accountLine)).isEqualTo(responseId);
        assertThat(logged(LOGGED_TRACE_ID, accountLine)).isEqualTo(logged(LOGGED_TRACE_ID, paymentLine));
    }

    private HttpResponse<String> callReadmeEndpoint() throws Exception {
        HttpRequest readmeCall = HttpRequest.newBuilder(URI.create("http://localhost:" + port + README_CALL))
                .timeout(TIMEOUT).GET().build();
        try (HttpClient client = HttpClient.newHttpClient()) {
            return client.send(readmeCall, HttpResponse.BodyHandlers.ofString());
        }
    }

    /** A única linha da saída com a mensagem, para que a verificação não leia a linha de outra chamada. */
    private static String singleLine(CapturedOutput output, String message) {
        return assertThat(output.getOut().lines().filter(line -> line.contains(message))).singleElement().actual();
    }

    /** O valor do campo na linha formatada; falha se o campo não estiver lá ou estiver vazio. */
    private static String logged(Pattern field, String line) {
        Matcher matcher = field.matcher(line);
        assertThat(matcher.find()).as("%s in the formatted line: %s", field.pattern(), line).isTrue();
        return matcher.group(1);
    }
}
