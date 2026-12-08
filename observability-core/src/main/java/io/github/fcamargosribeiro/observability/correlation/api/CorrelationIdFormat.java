package io.github.fcamargosribeiro.observability.correlation.api;

import io.github.fcamargosribeiro.observability.correlation.api.CorrelationIdResolution.RejectionReason;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * A regra de formato do Correlation ID (ADR-0005), a mesma para um ID recebido na entrada e para um ID definido
 * pela aplicação na API do core.
 */
public final class CorrelationIdFormat {

    private static final int MAX_LENGTH = 128;

    private static final Pattern ALLOWED_FORMAT = Pattern.compile("[A-Za-z0-9._-]+");

    private CorrelationIdFormat() {
    }

    /**
     * Vazio ou só com o espaço ASCII (U+0020). Uma tabulação, por exemplo, não conta: é caractere de controle.
     *
     * @throws NullPointerException se {@code value} for nulo
     */
    public static boolean isEmpty(String value) {
        return value.chars().allMatch(c -> c == ' ');
    }

    /**
     * Por que um valor não vazio viola a regra: caractere de controle primeiro, por ser o vetor de injeção em log;
     * depois tamanho; depois formato. Nunca devolve {@link RejectionReason#REPEATED}, que é da leitura do header.
     * O chamador verifica {@link #isEmpty(String)} antes: um valor vazio ou só com espaços não é distinguido aqui e
     * resulta em {@link RejectionReason#INVALID_FORMAT}.
     *
     * @return vazio se o valor respeita a regra
     * @throws NullPointerException se {@code value} for nulo
     */
    public static Optional<RejectionReason> violationOf(String value) {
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
}
