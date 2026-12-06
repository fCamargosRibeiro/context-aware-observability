package io.github.fcamargosribeiro.observability.correlation.api;

import java.util.Objects;
import java.util.Optional;

/**
 * Resultado da resolução do Correlation ID.
 *
 * @param correlationId   o Correlation ID a usar na unidade de trabalho
 * @param outcome         como o ID foi obtido
 * @param rejectionReason por que o valor recebido foi rejeitado; presente só com {@link Outcome#GENERATED_REJECTED}
 */
public record CorrelationIdResolution(String correlationId, Outcome outcome, Optional<RejectionReason> rejectionReason) {

    /**
     * @throws NullPointerException     se algum componente for nulo
     * @throws IllegalArgumentException se o motivo não estiver presente exatamente quando o resultado for
     *                                  {@link Outcome#GENERATED_REJECTED}
     */
    public CorrelationIdResolution {
        Objects.requireNonNull(correlationId, "correlationId");
        Objects.requireNonNull(outcome, "outcome");
        Objects.requireNonNull(rejectionReason, "rejectionReason");
        if ((outcome == Outcome.GENERATED_REJECTED) != rejectionReason.isPresent()) {
            throw new IllegalArgumentException(
                    "rejectionReason must be present exactly when outcome is GENERATED_REJECTED, but outcome is "
                            + outcome + " and rejectionReason is " + rejectionReason);
        }
    }

    public enum Outcome {
        /** O valor recebido foi aceito como chegou. */
        ACCEPTED,
        /** Nenhum valor utilizável foi recebido (ausente, vazio ou só espaços); um ID foi gerado. */
        GENERATED_ABSENT,
        /** O valor recebido foi rejeitado pela política de confiança (ADR-0005); um ID foi gerado. */
        GENERATED_REJECTED,
        /** A confiança em IDs externos está desligada; qualquer valor recebido foi ignorado e um ID foi gerado. */
        GENERATED_UNTRUSTED
    }

    public enum RejectionReason {
        /** O header de correlação chegou com mais de um valor. */
        REPEATED,
        /** O valor tem caractere de controle (inclusive tabulação, CR e LF). */
        CONTROL_CHARACTER,
        /** O valor tem mais de 128 caracteres. */
        TOO_LONG,
        /** O valor tem caracteres fora de {@code [A-Za-z0-9._-]}. */
        INVALID_FORMAT
    }

    static CorrelationIdResolution of(String correlationId, Outcome outcome) {
        return new CorrelationIdResolution(correlationId, outcome, Optional.empty());
    }
}
