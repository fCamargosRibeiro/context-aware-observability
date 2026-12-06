package io.github.fcamargosribeiro.observability.correlation.api;

import io.github.fcamargosribeiro.observability.correlation.api.CorrelationIdResolution.Outcome;
import io.github.fcamargosribeiro.observability.correlation.api.CorrelationIdResolution.RejectionReason;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Resolve o Correlation ID de uma unidade de trabalho a partir dos valores recebidos no header de correlação,
 * aplicando a política de confiança do ADR-0005. Não conhece HTTP nem MDC.
 */
public final class CorrelationIdResolver {

    private static final int MAX_LENGTH = 128;
    private static final Pattern ALLOWED_FORMAT = Pattern.compile("[A-Za-z0-9._-]+");

    /**
     * @param receivedValues todos os valores recebidos no header de correlação (zero, um ou vários); nem a lista
     *                       nem seus elementos podem ser nulos, e um header ausente é uma lista vazia
     * @param trustInbound   se a configuração confia em IDs vindos de fora; com {@code false}, os valores
     *                       recebidos são ignorados
     * @return o Correlation ID e como ele foi obtido; um ID gerado é um UUID v4 em texto canônico minúsculo
     * @throws NullPointerException se a lista ou algum elemento for nulo, com ou sem confiança
     */
    public CorrelationIdResolution resolve(List<String> receivedValues, boolean trustInbound) {
        Objects.requireNonNull(receivedValues, "receivedValues");
        for (String value : receivedValues) {
            Objects.requireNonNull(value, "receivedValues must not contain null");
        }
        if (!trustInbound) {
            return generated(Outcome.GENERATED_UNTRUSTED);
        }
        // A quantidade de valores é verificada antes do conteúdo (RF-04).
        if (receivedValues.isEmpty()) {
            return generated(Outcome.GENERATED_ABSENT);
        }
        String received = receivedValues.getFirst();
        // Uma vírgula indica linhas repetidas que um intermediário juntou numa só (RFC 9110 §5.3).
        if (receivedValues.size() > 1 || received.indexOf(',') >= 0) {
            return rejected(RejectionReason.REPEATED);
        }
        if (isEmptyOrOnlyAsciiSpaces(received)) {
            return generated(Outcome.GENERATED_ABSENT);
        }
        return rejectionOf(received)
                .map(CorrelationIdResolver::rejected)
                .orElseGet(() -> CorrelationIdResolution.of(received, Outcome.ACCEPTED));
    }

    /** Só o espaço ASCII (U+0020): uma tabulação, por exemplo, é caractere de controle e leva à rejeição. */
    private static boolean isEmptyOrOnlyAsciiSpaces(String value) {
        return value.chars().allMatch(c -> c == ' ');
    }

    /** Caractere de controle primeiro, por ser o vetor de injeção em log; depois tamanho; depois formato. */
    private static Optional<RejectionReason> rejectionOf(String value) {
        if (value.chars().anyMatch(Character::isISOControl)) {
            return Optional.of(RejectionReason.CONTROL_CHARACTER);
        }
        if (value.length() > MAX_LENGTH) {
            return Optional.of(RejectionReason.TOO_LONG);
        }
        if (!ALLOWED_FORMAT.matcher(value).matches()) {
            return Optional.of(RejectionReason.INVALID_FORMAT);
        }
        return Optional.empty();
    }

    private static CorrelationIdResolution rejected(RejectionReason reason) {
        return new CorrelationIdResolution(newId(), Outcome.GENERATED_REJECTED, Optional.of(reason));
    }

    private static CorrelationIdResolution generated(Outcome outcome) {
        return CorrelationIdResolution.of(newId(), outcome);
    }

    private static String newId() {
        return UUID.randomUUID().toString();
    }
}
