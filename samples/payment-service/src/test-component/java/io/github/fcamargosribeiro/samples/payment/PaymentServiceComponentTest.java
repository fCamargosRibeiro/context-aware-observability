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
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;

import java.io.IOException;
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
// Chave fictícia de teste: o Base64 de "0123456789abcdef0123456789abcdef", 32 bytes. O exemplo não sobe sem chave.
@TestPropertySource(properties = "context-aware.security.hmac.key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=")
class PaymentServiceComponentTest {

    /** O mesmo caminho da chamada do README. */
    private static final String README_CALL = "/pix/payments/E00000000202612061200FAKE0000001";

    /** O {@code POST} do README: documento e chave Pix fictícios. */
    private static final String README_POST = "/pix/payments";
    private static final String PAYER_DOCUMENT = "12345678901";
    private static final String PIX_KEY = "0b3c2f9e-6d1a-4c8e-9f2b-7a5d4e3c2b1a";
    private static final String README_POST_BODY = """
            {"endToEndId": "E00000000202612061200FAKE0000002", "payerDocument": "%s", "pixKey": "%s",
             "amount": 150.00}""".formatted(PAYER_DOCUMENT, PIX_KEY);

    /**
     * Código de referência de {@code payer-document}, calculado fora da biblioteca:
     * {@code printf '%s' 12345678901 | openssl dgst -sha256 -hmac 0123456789abcdef0123456789abcdef}, primeiros 16
     * bytes em hexadecimal.
     */
    private static final String PAYER_DOCUMENT_CODE = "09a2fc99613b0664f447bf48aeb37f33";

    private static final Pattern LOGGED_CHANNEL_ID = Pattern.compile("channel-id=([^\\]\\s]+)");
    private static final Pattern LOGGED_END_TO_END_ID = Pattern.compile("end-to-end-id=([^\\]\\s]+)");
    private static final Pattern LOGGED_PIX_KEY = Pattern.compile("pix-key=([^\\]\\s]+)");
    private static final Pattern LOGGED_PAYER_DOCUMENT = Pattern.compile("payer-document=([^\\]\\s]+)");
    private static final Pattern LOGGED_CORRELATION_ID = Pattern.compile("correlationId=([^\\]\\s]+)");
    private static final Pattern LOGGED_TRACE_ID = Pattern.compile("traceId=([^\\]\\s]+)");

    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    private static ConfigurableApplicationContext accountService;

    @LocalServerPort
    private int port;

    /**
     * O Logback fica com o formato de quem sobe primeiro na JVM, o {@code account-service}. Ele sobe com o formato do
     * {@code payment-service}, que traz também os campos de contexto, para as linhas do endpoint saírem como na
     * execução do exemplo.
     */
    @BeforeAll
    static void startAccountService() throws IOException {
        String paymentLogPattern = PropertiesLoaderUtils.loadProperties(new ClassPathResource("application.properties"))
                .getProperty("logging.pattern.console");
        accountService = new SpringApplicationBuilder(AccountServiceApplication.class)
                .properties("spring.config.name=" + AccountServiceApplication.CONFIG_NAME)
                .run("--server.port=0", "--logging.pattern.console=" + paymentLogPattern);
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

    // CA-22 da SPEC-003
    @Test
    void givenSampleFieldConfiguration_whenReadmePostIsMade_thenEndpointLineShowsOnlyProtectedFieldValues(
            CapturedOutput output) throws Exception {
        // given
        HttpRequest readmePost = HttpRequest.newBuilder(URI.create("http://localhost:" + port + README_POST))
                .timeout(TIMEOUT)
                .header("Content-Type", "application/json")
                .header("X-Channel-Id", "mobile")
                .POST(HttpRequest.BodyPublishers.ofString(README_POST_BODY))
                .build();

        // when
        HttpResponse<String> response;
        try (HttpClient client = HttpClient.newHttpClient()) {
            response = client.send(readmePost, HttpResponse.BodyHandlers.ofString());
        }

        // then: a linha do endpoint traz os quatro campos, cada um com a sua política
        assertThat(response.statusCode()).isEqualTo(202);
        String endpointLine = singleLine(output, "Pix payment requested");
        assertThat(logged(LOGGED_CHANNEL_ID, endpointLine)).isEqualTo("mobile");
        assertThat(logged(LOGGED_END_TO_END_ID, endpointLine)).isEqualTo("E00000000202612061200FAKE0000002");
        assertThat(logged(LOGGED_PIX_KEY, endpointLine)).isEqualTo("***2b1a");
        assertThat(logged(LOGGED_PAYER_DOCUMENT, endpointLine)).isEqualTo(PAYER_DOCUMENT_CODE);
        // nenhuma linha da saída traz o documento nem a chave Pix em claro
        assertThat(output.getOut().lines()).noneMatch(line ->
                line.contains(PAYER_DOCUMENT) || line.contains(PIX_KEY) || line.contains("0b3c2f9e"));
        assertThat(response.body()).doesNotContain(PAYER_DOCUMENT, PIX_KEY);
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
