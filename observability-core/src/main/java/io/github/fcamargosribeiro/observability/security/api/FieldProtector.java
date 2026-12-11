package io.github.fcamargosribeiro.observability.security.api;

import io.github.fcamargosribeiro.observability.correlation.api.CorrelationIdFormat;
import io.github.fcamargosribeiro.observability.correlation.api.CorrelationIdResolution.RejectionReason;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Optional;

/**
 * Valida um valor bruto e aplica a política do campo (RF-03, RF-04 da SPEC-003).
 */
public final class FieldProtector {

    private static final String MASK = "***";

    private static final int MASK_VISIBLE_CHARACTERS = 4;

    private static final int MASK_MIN_LENGTH_TO_SHOW = 8;

    private static final String HMAC_ALGORITHM = "HmacSHA256";

    private static final int HMAC_CODE_BYTES = 16;

    private static final int HMAC_MAX_LENGTH = 256;

    private static final int HMAC_MIN_KEY_BYTES = 32;

    /** Nula quando o protetor foi criado sem chave. */
    private final SecretKeySpec hmacKey;

    private FieldProtector(SecretKeySpec hmacKey) {
        this.hmacKey = hmacKey;
    }

    /**
     * Um protetor para configurações sem campo {@link FieldPolicy#HMAC}.
     */
    public static FieldProtector withoutHmacKey() {
        return new FieldProtector(null);
    }

    /**
     * @param key a chave do HMAC, já decodificada
     * @throws IllegalArgumentException se a chave tiver menos de 32 bytes; a mensagem não traz a chave
     */
    public static FieldProtector withHmacKey(byte[] key) {
        if (key.length < HMAC_MIN_KEY_BYTES) {
            throw new IllegalArgumentException(
                    "HMAC key must have at least " + HMAC_MIN_KEY_BYTES + " bytes, but has " + key.length);
        }
        return new FieldProtector(new SecretKeySpec(Arrays.copyOf(key, key.length), HMAC_ALGORITHM));
    }

    /**
     * Valida o valor bruto e aplica a política. Nenhum resultado, exceção ou {@code toString} contém o valor bruto.
     *
     * @throws NullPointerException  se algum argumento for nulo
     * @throws IllegalStateException se a política for {@link FieldPolicy#HMAC} e o protetor não tiver chave
     */
    public FieldProtection protect(FieldPolicy policy, String rawValue) {
        Objects.requireNonNull(policy, "policy");
        Objects.requireNonNull(rawValue, "rawValue");
        if (policy == FieldPolicy.HMAC && hmacKey == null) {
            // Antes da validação: o erro de uso aparece com qualquer valor, e não só com um valor válido.
            throw new IllegalStateException("HMAC policy requires a protector created with an HMAC key");
        }
        if (policy == FieldPolicy.DROP || CorrelationIdFormat.isEmpty(rawValue)) {
            return new FieldProtection.Absent();
        }
        Optional<FieldRejectionReason> violation = violationOf(policy, rawValue);
        if (violation.isPresent()) {
            return new FieldProtection.Rejected(violation.get());
        }
        String protectedValue = switch (policy) {
            case ALLOW -> rawValue;
            case MASK -> mask(rawValue);
            case HMAC -> hmac(rawValue);
            // Sem default: uma política nova não compila sem decidir aqui como protegê-la.
            case DROP -> throw new IllegalStateException("DROP never produces a value");
        };
        return new FieldProtection.Protected(new ProtectedValue(protectedValue));
    }

    private static Optional<FieldRejectionReason> violationOf(FieldPolicy policy, String value) {
        if (policy == FieldPolicy.HMAC) {
            return hmacViolationOf(value);
        }
        // ALLOW e MASK seguem a regra do ADR-0005, a mesma do Correlation ID.
        return CorrelationIdFormat.violationOf(value).map(FieldProtector::toFieldRejectionReason);
    }

    /**
     * HMAC aceita qualquer caractere que não seja de controle, porque o log só recebe o código. O limite conta
     * caracteres (code points), e não unidades UTF-16. Um surrogate sem par é recusado: nos bytes UTF-8 ele viraria
     * {@code ?}, e dois valores diferentes teriam o mesmo código.
     */
    private static Optional<FieldRejectionReason> hmacViolationOf(String value) {
        if (value.chars().anyMatch(Character::isISOControl)) {
            return Optional.of(FieldRejectionReason.CONTROL_CHARACTER);
        }
        // Um par válido vira um único code point fora do BMP; só um surrogate sem par continua com esse tipo.
        if (value.codePoints().anyMatch(codePoint -> Character.getType(codePoint) == Character.SURROGATE)) {
            return Optional.of(FieldRejectionReason.INVALID_FORMAT);
        }
        if (value.codePointCount(0, value.length()) > HMAC_MAX_LENGTH) {
            return Optional.of(FieldRejectionReason.TOO_LONG);
        }
        return Optional.empty();
    }

    private static FieldRejectionReason toFieldRejectionReason(RejectionReason reason) {
        return switch (reason) {
            case CONTROL_CHARACTER -> FieldRejectionReason.CONTROL_CHARACTER;
            case TOO_LONG -> FieldRejectionReason.TOO_LONG;
            case INVALID_FORMAT -> FieldRejectionReason.INVALID_FORMAT;
            case REPEATED -> throw new IllegalStateException("CorrelationIdFormat never reports " + reason);
        };
    }

    private static String mask(String value) {
        if (value.length() < MASK_MIN_LENGTH_TO_SHOW) {
            return MASK;
        }
        return MASK + value.substring(value.length() - MASK_VISIBLE_CHARACTERS);
    }

    private String hmac(String value) {
        byte[] code = newMac().doFinal(value.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(code, 0, HMAC_CODE_BYTES);
    }

    // Mac não é thread-safe: uma instância por cálculo. A ausência de chave já foi recusada em protect.
    private Mac newMac() {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(hmacKey);
            return mac;
        } catch (GeneralSecurityException e) {
            // HmacSHA256 é obrigatório em toda JVM; a mensagem do JDK não traz a chave.
            throw new IllegalStateException("HMAC-SHA256 is unavailable", e);
        }
    }
}
