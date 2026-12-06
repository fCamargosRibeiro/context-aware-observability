package io.github.fcamargosribeiro.observability.correlation;

import io.github.fcamargosribeiro.observability.correlation.api.CorrelationIdResolution;
import io.github.fcamargosribeiro.observability.correlation.api.CorrelationIdResolution.Outcome;
import io.github.fcamargosribeiro.observability.correlation.api.CorrelationIdResolution.RejectionReason;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Optional;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Achado 3 da revisão de 2026-12-04: o record é público, e o filtro confia na coerência entre resultado e motivo
class CorrelationIdResolutionTest {

    @ParameterizedTest(name = "{0}")
    @MethodSource("inconsistentStates")
    void givenInconsistentState_whenResolutionIsCreated_thenItIsRefused(
            String description, String correlationId, Outcome outcome, Optional<RejectionReason> reason,
            Class<? extends RuntimeException> expected) {
        // given: um estado que nenhuma resolução válida produz

        // when / then
        assertThatThrownBy(() -> new CorrelationIdResolution(correlationId, outcome, reason))
                .isInstanceOf(expected);
    }

    static Stream<Arguments> inconsistentStates() {
        return Stream.of(
                Arguments.of("ID nulo", null, Outcome.ACCEPTED, Optional.empty(), NullPointerException.class),
                Arguments.of("resultado nulo", "abc", null, Optional.empty(), NullPointerException.class),
                Arguments.of("motivo nulo", "abc", Outcome.ACCEPTED, null, NullPointerException.class),
                Arguments.of("aceito com motivo", "abc", Outcome.ACCEPTED,
                        Optional.of(RejectionReason.INVALID_FORMAT), IllegalArgumentException.class),
                Arguments.of("gerado por ausência com motivo", "abc", Outcome.GENERATED_ABSENT,
                        Optional.of(RejectionReason.REPEATED), IllegalArgumentException.class),
                Arguments.of("rejeitado sem motivo", "abc", Outcome.GENERATED_REJECTED,
                        Optional.empty(), IllegalArgumentException.class));
    }
}
