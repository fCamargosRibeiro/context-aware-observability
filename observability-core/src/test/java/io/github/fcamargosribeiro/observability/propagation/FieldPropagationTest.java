package io.github.fcamargosribeiro.observability.propagation;

import io.github.fcamargosribeiro.observability.context.api.ExecutionContext;
import io.github.fcamargosribeiro.observability.propagation.api.DestinationParsing;
import io.github.fcamargosribeiro.observability.propagation.api.DestinationRejectionReason;
import io.github.fcamargosribeiro.observability.propagation.api.FieldPropagation;
import io.github.fcamargosribeiro.observability.propagation.api.PropagationDestination;
import io.github.fcamargosribeiro.observability.security.api.FieldPolicy;
import io.github.fcamargosribeiro.observability.security.api.FieldProtection;
import io.github.fcamargosribeiro.observability.security.api.FieldProtector;
import io.github.fcamargosribeiro.observability.security.api.ProtectedValue;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FieldPropagationTest {

    /**
     * Chave fictícia de teste, com 32 bytes. O código de referência de {@code 12345678901} foi calculado com
     * {@code openssl dgst -sha256 -hmac 0123456789abcdef0123456789abcdef} (16 primeiros bytes).
     */
    private static final byte[] TEST_KEY = "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.US_ASCII);

    private static final String DOCUMENT_REFERENCE_CODE = "09a2fc99613b0664f447bf48aeb37f33";

    private final FieldProtector protector = FieldProtector.withHmacKey(TEST_KEY);

    // CA-01: só os campos com header de saída, com o valor protegido, numa origem da allowlist
    @Test
    void givenFieldsWithOutboundHeaders_whenHeadersAreRequestedForAnAllowlistedOrigin_thenReturnsOnlyThoseFieldsWithProtectedValues() {
        // given
        FieldPropagation propagation = FieldPropagation.of(
                Map.of("order-id", "X-Order-Id", "customer-document", "X-Customer-Document"),
                List.of(destination("http://localhost:8081")));
        ExecutionContext context = ExecutionContext.empty()
                .withField("order-id", protect(FieldPolicy.ALLOW, "ORD-42"))
                .withField("customer-document", protect(FieldPolicy.HMAC, "12345678901"))
                .withField("region", protect(FieldPolicy.ALLOW, "south"));

        // when
        Map<String, String> headers = propagation.headersFor(context, URI.create("http://localhost:8081/accounts/7"));

        // then
        assertThat(headers).containsExactlyInAnyOrderEntriesOf(
                Map.of("X-Order-Id", "ORD-42", "X-Customer-Document", DOCUMENT_REFERENCE_CODE));
    }

    // CA-01: uma origem fora da allowlist não recebe nenhum campo
    @Test
    void givenFieldsWithOutboundHeaders_whenHeadersAreRequestedForAnotherOrigin_thenReturnsNone() {
        // given
        FieldPropagation propagation = FieldPropagation.of(Map.of("order-id", "X-Order-Id"),
                List.of(destination("http://localhost:8081")));
        ExecutionContext context = ExecutionContext.empty().withField("order-id", protect(FieldPolicy.ALLOW, "ORD-42"));

        // when
        Map<String, String> headers = propagation.headersFor(context, URI.create("http://partner.example:8081/orders"));

        // then
        assertThat(headers).isEmpty();
    }

    // CA-01: um campo com header de saída ausente no contexto não aparece
    @Test
    void givenFieldWithOutboundHeaderAbsentFromContext_whenHeadersAreRequested_thenItIsLeftOut() {
        // given
        FieldPropagation propagation = FieldPropagation.of(
                Map.of("order-id", "X-Order-Id", "customer-document", "X-Customer-Document"),
                List.of(destination("http://localhost:8081")));
        ExecutionContext context = ExecutionContext.empty().withField("order-id", protect(FieldPolicy.ALLOW, "ORD-42"));

        // when
        Map<String, String> headers = propagation.headersFor(context, URI.create("http://localhost:8081/accounts/7"));

        // then
        assertThat(headers).containsExactlyEntriesOf(Map.of("X-Order-Id", "ORD-42"));
    }

    // CA-01: com a allowlist vazia, nenhum destino recebe campos
    @Test
    void givenEmptyAllowlist_whenHeadersAreRequested_thenReturnsNone() {
        // given
        FieldPropagation propagation = FieldPropagation.of(Map.of("order-id", "X-Order-Id"), List.of());
        ExecutionContext context = ExecutionContext.empty().withField("order-id", protect(FieldPolicy.ALLOW, "ORD-42"));

        // when
        Map<String, String> headers = propagation.headersFor(context, URI.create("http://localhost:8081/accounts/7"));

        // then
        assertThat(headers).isEmpty();
    }

    // RF-09: dois campos não podem usar o mesmo header de saída, sem distinguir caixa; o core recusa sozinho, sem depender
    // da validação do starter
    @ParameterizedTest(name = "{0} e {1} são recusados")
    @CsvSource({"X-Order-Id, X-Order-Id", "X-Order-Id, x-order-id"})
    void givenTwoFieldsWithTheSameOutboundHeader_whenPropagationIsCreated_thenItIsRejected(String firstHeader,
            String secondHeader) {
        // given
        Map<String, String> outboundHeaders = Map.of("order-id", firstHeader, "customer-document", secondHeader);

        // when / then
        assertThatThrownBy(() -> FieldPropagation.of(outboundHeaders, List.of(destination("http://localhost:8081"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("same outbound header");
    }

    // RF-01: um nome de campo fora do kebab-case minúsculo nunca casaria com o contexto e é recusado
    @Test
    void givenFieldNameOutsideKebabCase_whenPropagationIsCreated_thenItIsRejected() {
        // given
        Map<String, String> outboundHeaders = Map.of("orderId", "X-Order-Id");

        // when / then
        assertThatThrownBy(() -> FieldPropagation.of(outboundHeaders, List.of(destination("http://localhost:8081"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("kebab-case");
    }

    // Convenção do api do core: argumento nulo falha com a exceção que nomeia o argumento
    @Test
    void givenNullArguments_whenPropagationIsUsed_thenFailsNamingTheArgument() {
        // given
        FieldPropagation propagation = FieldPropagation.of(Map.of("order-id", "X-Order-Id"), List.of());
        Map<String, String> headerWithNullValue = new HashMap<>();
        headerWithNullValue.put("order-id", null);

        // when / then
        assertThatThrownBy(() -> FieldPropagation.of(null, List.of())).hasMessage("outboundHeaders");
        assertThatThrownBy(() -> FieldPropagation.of(Map.of(), null)).hasMessage("destinations");
        assertThatThrownBy(() -> FieldPropagation.of(headerWithNullValue, List.of())).hasMessage("outbound header of order-id");
        assertThatThrownBy(() -> propagation.headersFor(null, URI.create("http://localhost:8081/a"))).hasMessage("context");
        assertThatThrownBy(() -> propagation.headersFor(ExecutionContext.empty(), null)).hasMessage("target");
    }

    // CA-02: casam a caixa do host, a porta padrão omitida ou explícita, a chamada com caminho, query e fragmento e o
    // IPv6 literal com outra caixa
    @ParameterizedTest(name = "{0} casa com {1}")
    @CsvSource({
            "http://LocalHost:8081,         http://localhost:8081/a",
            "http://localhost:8081,         http://LOCALHOST:8081/a",
            "http://localhost,              http://localhost:80/a",
            "http://localhost:80,           http://localhost/a",
            "https://api.example,           https://api.example:443/a",
            "https://api.example:443,       https://api.example/a",
            "http://localhost:8081,         http://localhost:8081/accounts/7?expand=all#top",
            "http://[::1]:8080,             http://[::1]:8080/a",
            "http://[FE80::1]:8080,         http://[fe80::1]:8080/a"
    })
    void givenAllowlistedOrigin_whenTargetHasTheSameOriginWrittenDifferently_thenFieldsArePropagated(String entry,
            String target) {
        // given
        FieldPropagation propagation = FieldPropagation.of(Map.of("order-id", "X-Order-Id"), List.of(destination(entry)));
        ExecutionContext context = ExecutionContext.empty().withField("order-id", protect(FieldPolicy.ALLOW, "ORD-42"));

        // when
        Map<String, String> headers = propagation.headersFor(context, URI.create(target));

        // then
        assertThat(headers).containsExactlyEntriesOf(Map.of("X-Order-Id", "ORD-42"));
    }

    // CA-02: não casam outro esquema, outra porta, IP contra nome de host, subdomínio, ponto final no host e um host que
    // o java.net.URI não reconhece
    @ParameterizedTest(name = "{0} não casa com {1}")
    @CsvSource({
            "https://localhost:8081,        http://localhost:8081/a",
            "http://localhost:8081,         http://localhost:8082/a",
            "http://localhost:8081,         http://127.0.0.1:8081/a",
            "https://api.example,           https://internal.api.example/a",
            "https://api.example,           https://api.example./a",
            "http://localhost:8081,         http://my_host:8081/a"
    })
    void givenAllowlistedOrigin_whenTargetHasAnotherOrigin_thenNoFieldIsPropagated(String entry, String target) {
        // given
        FieldPropagation propagation = FieldPropagation.of(Map.of("order-id", "X-Order-Id"), List.of(destination(entry)));
        ExecutionContext context = ExecutionContext.empty().withField("order-id", protect(FieldPolicy.ALLOW, "ORD-42"));

        // when
        Map<String, String> headers = propagation.headersFor(context, URI.create(target));

        // then
        assertThat(headers).isEmpty();
    }

    // CA-03: cada entrada inválida é recusada com o motivo
    @ParameterizedTest(name = "\"{0}\" é recusada: {1}")
    @CsvSource(delimiter = '|', ignoreLeadingAndTrailingWhitespace = false, value = {
            "//localhost:8080|MISSING_SCHEME",
            "ftp://files.example|UNSUPPORTED_SCHEME",
            "http:///|MISSING_HOST",
            "http://my_host:8080|UNRECOGNIZED_HOST",
            "http://localhost:8080/api|HAS_PATH",
            "http://localhost:8080?tenant=1|HAS_QUERY",
            "http://localhost:8080#top|HAS_FRAGMENT",
            "http://user:secret@localhost:8080|HAS_CREDENTIALS",
            "http://user:secret@my_host:8080|HAS_CREDENTIALS",
            "http://localhost:0|INVALID_PORT",
            "http://localhost:65536|INVALID_PORT",
            "http://localhost:99999999999|INVALID_PORT",
            "http://localhost:-5|INVALID_PORT",
            "http://localhost:abc|INVALID_PORT",
            "http://localhost:|INVALID_PORT",
            "http://my_host:abc|INVALID_PORT",
            "http://[fe80::1%25eth0]:8080|UNRECOGNIZED_HOST",
            "http://local host:8080|MALFORMED",
            "''|BLANK",
            "'   '|BLANK"
    })
    void givenInvalidEntry_whenItIsParsed_thenItIsRejectedWithTheReason(String entry, DestinationRejectionReason reason) {
        // given: a entrada e o motivo esperado, pelos parâmetros

        // when
        DestinationParsing parsing = PropagationDestination.parse(entry);

        // then
        assertThat(parsing).isEqualTo(new DestinationParsing.Invalid(reason));
    }

    // CA-03: o caminho "/", um IPv6 literal entre colchetes e as portas nos limites da faixa são aceitos
    @ParameterizedTest(name = "\"{0}\" é aceita")
    @CsvSource({"https://host/", "http://[::1]:8080", "http://[::1]", "http://localhost:1", "http://localhost:65535"})
    void givenValidOriginAtTheEdgeOfTheRules_whenItIsParsed_thenItIsAccepted(String entry) {
        // given: a entrada, pelo parâmetro (caminho "/", IPv6 literal, portas 1 e 65535)

        // when
        DestinationParsing parsing = PropagationDestination.parse(entry);

        // then
        assertThat(parsing).isInstanceOf(DestinationParsing.Valid.class);
    }

    private ProtectedValue protect(FieldPolicy policy, String raw) {
        return ((FieldProtection.Protected) protector.protect(policy, raw)).value();
    }

    private static PropagationDestination destination(String entry) {
        return ((DestinationParsing.Valid) PropagationDestination.parse(entry)).destination();
    }
}
