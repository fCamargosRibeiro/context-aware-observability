package io.github.fcamargosribeiro.observability.correlation;

import io.github.fcamargosribeiro.observability.correlation.api.CorrelationIdResolution;
import io.github.fcamargosribeiro.observability.correlation.api.CorrelationIdResolution.Outcome;
import io.github.fcamargosribeiro.observability.correlation.api.CorrelationIdResolution.RejectionReason;
import io.github.fcamargosribeiro.observability.correlation.api.CorrelationIdResolver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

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
