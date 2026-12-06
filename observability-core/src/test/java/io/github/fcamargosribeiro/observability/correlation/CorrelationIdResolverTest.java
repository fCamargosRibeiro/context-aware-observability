package io.github.fcamargosribeiro.observability.correlation;

import io.github.fcamargosribeiro.observability.correlation.api.CorrelationIdResolution;
import io.github.fcamargosribeiro.observability.correlation.api.CorrelationIdResolution.Outcome;
import io.github.fcamargosribeiro.observability.correlation.api.CorrelationIdResolution.RejectionReason;
import io.github.fcamargosribeiro.observability.correlation.api.CorrelationIdResolver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CorrelationIdResolverTest {

    private static final String UUID_V4 = "[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}";

    private final CorrelationIdResolver resolver = new CorrelationIdResolver();

    // CA-03 (seam 2)
    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidValues")
    void givenTrustInboundAndInvalidValue_whenResolved_thenGeneratesNewUuidWithRejectionReason(
            String description, String received, RejectionReason expectedReason) {
        // given: confiança ligada e um único valor inválido

        // when
        CorrelationIdResolution resolution = resolver.resolve(List.of(received), true);

        // then
        assertThat(resolution.outcome()).isEqualTo(Outcome.GENERATED_REJECTED);
        assertThat(resolution.rejectionReason()).contains(expectedReason);
        assertThat(resolution.correlationId()).matches(UUID_V4);
    }

    // CA-06: linha única com vírgula, como a de um intermediário que juntou linhas repetidas (RFC 9110 §5.3)
    @ParameterizedTest(name = "{0}")
    @MethodSource("commaSeparatedValues")
    void givenTrustInboundAndSingleCommaSeparatedValue_whenResolved_thenRejectsAsRepeated(
            String description, String received) {
        // given: confiança ligada e um único valor com vírgula

        // when
        CorrelationIdResolution resolution = resolver.resolve(List.of(received), true);

        // then
        assertThat(resolution.outcome()).isEqualTo(Outcome.GENERATED_REJECTED);
        assertThat(resolution.rejectionReason()).contains(RejectionReason.REPEATED);
        assertThat(resolution.correlationId()).matches(UUID_V4);
    }

    // CA-07 (seam 2): sem confiança, qualquer entrada é ignorada
    @ParameterizedTest(name = "{0}")
    @MethodSource("anyReceivedValues")
    void givenTrustInboundDisabled_whenResolved_thenGeneratesUntrustedUuidWithoutReason(
            String description, List<String> received) {
        // given: confiança desligada

        // when
        CorrelationIdResolution resolution = resolver.resolve(received, false);

        // then
        assertThat(resolution.outcome()).isEqualTo(Outcome.GENERATED_UNTRUSTED);
        assertThat(resolution.rejectionReason()).isEmpty();
        assertThat(resolution.correlationId()).matches(UUID_V4);
    }

    // CA-05 (seam 2): header ausente, vazio ou só com espaços ASCII
    @ParameterizedTest(name = "{0}")
    @MethodSource("absentValues")
    void givenTrustInboundAndNoUsableValue_whenResolved_thenGeneratesAbsentUuidWithoutReason(
            String description, List<String> received) {
        // given: confiança ligada e nenhum valor utilizável

        // when
        CorrelationIdResolution resolution = resolver.resolve(received, true);

        // then
        assertThat(resolution.outcome()).isEqualTo(Outcome.GENERATED_ABSENT);
        assertThat(resolution.rejectionReason()).isEmpty();
        assertThat(resolution.correlationId()).matches(UUID_V4);
    }

    // CA-06 (seam 2): duas linhas, verificadas antes do conteúdo (RF-04)
    @ParameterizedTest(name = "{0}")
    @MethodSource("repeatedValues")
    void givenTrustInboundAndTwoValues_whenResolved_thenRejectsAsRepeated(String description, List<String> received) {
        // given: confiança ligada e duas linhas do header

        // when
        CorrelationIdResolution resolution = resolver.resolve(received, true);

        // then
        assertThat(resolution.outcome()).isEqualTo(Outcome.GENERATED_REJECTED);
        assertThat(resolution.rejectionReason()).contains(RejectionReason.REPEATED);
        assertThat(resolution.correlationId()).matches(UUID_V4);
    }

    static Stream<Arguments> anyReceivedValues() {
        return Stream.of(
                Arguments.of("nenhum valor", List.of()),
                Arguments.of("valor válido", List.of("abc-123.X_9")),
                Arguments.of("valor inválido", List.of("abc\u0001")),
                Arguments.of("valor repetido", List.of("abc", "def")));
    }

    static Stream<Arguments> absentValues() {
        return Stream.of(
                Arguments.of("nenhum valor", List.of()),
                Arguments.of("valor vazio", List.of("")),
                Arguments.of("só espaços ASCII", List.of("   ")));
    }

    static Stream<Arguments> repeatedValues() {
        return Stream.of(
                Arguments.of("valores distintos", List.of("id-1", "id-2")),
                Arguments.of("valores iguais", List.of("id-1", "id-1")),
                Arguments.of("ambos vazios", List.of("", "")),
                Arguments.of("quantidade antes do conteúdo", List.of("abc\u0001", "def")));
    }

    // Achado 4 da revisão de 2026-12-04: entrada nula é erro de quem chama, com ou sem confiança
    @ParameterizedTest(name = "{0}")
    @MethodSource("nullInputs")
    void givenNullInput_whenResolved_thenIsRefusedRegardlessOfTrust(
            String description, List<String> received, boolean trustInbound) {
        // given: lista nula ou com elemento nulo

        // when / then
        assertThatThrownBy(() -> resolver.resolve(received, trustInbound)).isInstanceOf(NullPointerException.class);
    }

    static Stream<Arguments> nullInputs() {
        return Stream.of(
                Arguments.of("lista nula, com confiança", null, true),
                Arguments.of("lista nula, sem confiança", null, false),
                Arguments.of("elemento nulo, com confiança", Arrays.asList((String) null), true),
                Arguments.of("elemento nulo, sem confiança", Arrays.asList((String) null), false),
                Arguments.of("elemento nulo junto de um válido, sem confiança", Arrays.asList("abc", null), false));
    }

    // CA-04
    @Test
    void givenTrustInboundAndValidValueWith128Characters_whenResolved_thenAcceptsItExactly() {
        // given
        String received = "Ab0._-".repeat(21) + "Zz";

        // when
        CorrelationIdResolution resolution = resolver.resolve(List.of(received), true);

        // then
        assertThat(received).hasSize(128);
        assertThat(resolution.outcome()).isEqualTo(Outcome.ACCEPTED);
        assertThat(resolution.correlationId()).isEqualTo(received);
        assertThat(resolution.rejectionReason()).isEmpty();
    }

    static Stream<Arguments> commaSeparatedValues() {
        return Stream.of(
                Arguments.of("valores distintos com espaço", "id-1, id-2"),
                Arguments.of("valores distintos sem espaço", "id-1,id-2"),
                Arguments.of("valores iguais", "id-1, id-1"),
                Arguments.of("ambos vazios", ", "),
                Arguments.of("quantidade antes do conteúdo", "abc\u0001, def"));
    }

    static Stream<Arguments> invalidValues() {
        return Stream.of(
                Arguments.of("espaços nas extremidades", " AbC-9 ", RejectionReason.INVALID_FORMAT),
                Arguments.of("espaço interno", "abc def", RejectionReason.INVALID_FORMAT),
                Arguments.of("caractere não ASCII", "ação", RejectionReason.INVALID_FORMAT),
                Arguments.of("barra", "abc/def", RejectionReason.INVALID_FORMAT),
                Arguments.of("129 caracteres válidos", "a".repeat(129), RejectionReason.TOO_LONG),
                Arguments.of("caractere de controle", "abc\u0001def", RejectionReason.CONTROL_CHARACTER),
                Arguments.of("tabulação", "abc\tdef", RejectionReason.CONTROL_CHARACTER),
                Arguments.of("CR/LF", "abc\r\nX-Injected: 1", RejectionReason.CONTROL_CHARACTER));
    }
}
