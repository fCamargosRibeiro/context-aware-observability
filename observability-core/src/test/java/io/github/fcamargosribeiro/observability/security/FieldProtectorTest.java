package io.github.fcamargosribeiro.observability.security;

import io.github.fcamargosribeiro.observability.security.api.FieldPolicy;
import io.github.fcamargosribeiro.observability.security.api.FieldProtection;
import io.github.fcamargosribeiro.observability.security.api.FieldProtector;
import io.github.fcamargosribeiro.observability.security.api.FieldRejectionReason;
import io.github.fcamargosribeiro.observability.security.api.ProtectedValue;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FieldProtectorTest {

    /** Chave fictícia de teste, com 32 bytes. Os códigos de referência foram calculados com {@code openssl dgst -sha256 -hmac}. */
    private static final byte[] TEST_KEY = "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.US_ASCII);

    private static final byte[] OTHER_TEST_KEY = "fedcba9876543210fedcba9876543210".getBytes(StandardCharsets.US_ASCII);

    private final FieldProtector protector = FieldProtector.withHmacKey(TEST_KEY);

    // CA-01
    @Test
    void givenAllowPolicy_whenValidValueIsProtected_thenReturnsTheValueAsReceived() {
        // given
        String received = "E12345678202612111200abcdefghijk";

        // when
        FieldProtection protection = protector.protect(FieldPolicy.ALLOW, received);

        // then
        assertThat(protection).isInstanceOfSatisfying(FieldProtection.Protected.class,
                p -> assertThat(p.value().value()).isEqualTo("E12345678202612111200abcdefghijk"));
    }

    // CA-01: limites de 7 e 8 caracteres
    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
            "1,           ***",
            "1234567,     ***",
            "12345678,    ***5678",
            "12345678901, ***8901"
    })
    void givenMaskPolicy_whenValidValueIsProtected_thenKeepsOnlyTheLastFourCharactersFromEightOn(
            String received, String expected) {
        // given: um valor válido

        // when
        FieldProtection protection = protector.protect(FieldPolicy.MASK, received);

        // then
        assertThat(protection).isInstanceOfSatisfying(FieldProtection.Protected.class,
                p -> assertThat(p.value().value()).isEqualTo(expected));
    }

    // CA-01: o código é o de referência, e o mesmo valor gera o mesmo código com a mesma chave
    @Test
    void givenHmacPolicy_whenValidValueIsProtected_thenReturnsTheReferenceCode() {
        // given
        String received = "12345678901";

        // when
        FieldProtection first = protector.protect(FieldPolicy.HMAC, received);
        FieldProtection second = FieldProtector.withHmacKey(TEST_KEY).protect(FieldPolicy.HMAC, received);

        // then
        assertThat(first).isInstanceOfSatisfying(FieldProtection.Protected.class,
                p -> assertThat(p.value().value()).isEqualTo("09a2fc99613b0664f447bf48aeb37f33"));
        assertThat(second).isInstanceOfSatisfying(FieldProtection.Protected.class,
                p -> assertThat(p.value().value()).isEqualTo("09a2fc99613b0664f447bf48aeb37f33"));
    }

    // CA-01: chaves diferentes geram códigos diferentes
    @Test
    void givenHmacPolicyWithAnotherKey_whenSameValueIsProtected_thenReturnsAnotherReferenceCode() {
        // given
        FieldProtector otherProtector = FieldProtector.withHmacKey(OTHER_TEST_KEY);

        // when
        FieldProtection protection = otherProtector.protect(FieldPolicy.HMAC, "12345678901");

        // then
        assertThat(protection).isInstanceOfSatisfying(FieldProtection.Protected.class,
                p -> assertThat(p.value().value()).isEqualTo("6abca5cdad044af9c0a667c6eab76189"));
    }

    // CA-01
    @Test
    void givenDropPolicy_whenValueIsProtected_thenProducesNoValue() {
        // given
        String received = "12345678901";

        // when
        FieldProtection protection = protector.protect(FieldPolicy.DROP, received);

        // then
        assertThat(protection).isInstanceOf(FieldProtection.Absent.class);
    }

    // CA-02: ALLOW e MASK exigem o formato do ADR-0005
    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("invalidValuesForAllowAndMask")
    void givenAllowOrMaskPolicy_whenInvalidValueIsProtected_thenRejectsWithReasonAndWithoutTheValue(
            FieldPolicy policy, String description, String received, FieldRejectionReason expectedReason) {
        // given: um valor inválido para a política

        // when
        FieldProtection protection = protector.protect(policy, received);

        // then
        assertThat(protection).isInstanceOfSatisfying(FieldProtection.Rejected.class,
                r -> assertThat(r.reason()).isEqualTo(expectedReason));
        assertThat(protection.toString()).doesNotContain(received);
    }

    // CA-02: HMAC aceita espaço, @ e até 256 caracteres, porque o log só recebe o código
    @Test
    void givenHmacPolicy_whenValueOutsideTheCorrelationFormatIsProtected_thenReturnsTheReferenceCode() {
        // given
        String received = "a b@c.com";

        // when
        FieldProtection protection = protector.protect(FieldPolicy.HMAC, received);

        // then
        assertThat(protection).isInstanceOfSatisfying(FieldProtection.Protected.class,
                p -> assertThat(p.value().value()).isEqualTo("1914910051e67956b4e3f396c73b15cc"));
    }

    // CA-02
    @Test
    void givenHmacPolicy_whenValueWith256CharactersIsProtected_thenProducesA32CharacterLowercaseHexCode() {
        // given
        String received = "a".repeat(256);

        // when
        FieldProtection protection = protector.protect(FieldPolicy.HMAC, received);

        // then
        assertThat(protection).isInstanceOfSatisfying(FieldProtection.Protected.class,
                p -> assertThat(p.value().value()).matches("[0-9a-f]{32}"));
    }

    // CA-02
    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidValuesForHmac")
    void givenHmacPolicy_whenInvalidValueIsProtected_thenRejectsWithReasonAndWithoutTheValue(
            String description, String received, FieldRejectionReason expectedReason) {
        // given: um valor inválido para HMAC

        // when
        FieldProtection protection = protector.protect(FieldPolicy.HMAC, received);

        // then
        assertThat(protection).isInstanceOfSatisfying(FieldProtection.Rejected.class,
                r -> assertThat(r.reason()).isEqualTo(expectedReason));
        assertThat(protection.toString()).doesNotContain(received);
    }

    // CA-02: vazio e só espaços contam como ausentes, como no ADR-0005
    @ParameterizedTest(name = "{0} \"{1}\"")
    @MethodSource("emptyValues")
    void givenAnyPolicy_whenEmptyOrBlankValueIsProtected_thenProducesNoValue(FieldPolicy policy, String received) {
        // given: um valor vazio ou só com espaços

        // when
        FieldProtection protection = protector.protect(policy, received);

        // then
        assertThat(protection).isInstanceOf(FieldProtection.Absent.class);
    }

    // CA-03: o único caminho para um ProtectedValue é a aplicação de uma política
    @Test
    void givenSecurityApi_whenProtectedValueIsInspected_thenItHasNoPublicConstructorNorPublicFactory() {
        // given
        Class<ProtectedValue> type = ProtectedValue.class;

        // when
        Constructor<?>[] publicConstructors = type.getConstructors();
        List<Method> publicFactories = Arrays.stream(type.getMethods())
                .filter(method -> Modifier.isStatic(method.getModifiers()))
                .filter(method -> method.getReturnType() == ProtectedValue.class)
                .toList();

        // then
        assertThat(publicConstructors).isEmpty();
        assertThat(publicFactories).isEmpty();
    }

    // RF-13: a chave tem pelo menos 32 bytes, e a recusa não a expõe
    @Test
    void givenKeyWith31Bytes_whenProtectorIsCreated_thenFailsWithoutTheKeyInTheMessage() {
        // given
        String keyText = "0123456789abcdef0123456789abcde";
        byte[] shortKey = keyText.getBytes(StandardCharsets.US_ASCII);

        // when / then
        assertThatThrownBy(() -> FieldProtector.withHmacKey(shortKey))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("32 bytes")
                .hasMessageNotContaining(keyText);
    }

    // Sem chave, as políticas que não usam HMAC funcionam
    @Test
    void givenProtectorWithoutKey_whenAllowValueIsProtected_thenReturnsTheValue() {
        // given
        FieldProtector withoutKey = FieldProtector.withoutHmacKey();

        // when
        FieldProtection protection = withoutKey.protect(FieldPolicy.ALLOW, "abc-123");

        // then
        assertThat(protection).isInstanceOfSatisfying(FieldProtection.Protected.class,
                p -> assertThat(p.value().value()).isEqualTo("abc-123"));
    }

    // Sem chave, HMAC é erro de uso: a configuração exige a chave antes (RF-12)
    @Test
    void givenProtectorWithoutKey_whenHmacValueIsProtected_thenFailsWithoutTheValueInTheMessage() {
        // given
        FieldProtector withoutKey = FieldProtector.withoutHmacKey();

        // when / then
        assertThatThrownBy(() -> withoutKey.protect(FieldPolicy.HMAC, "12345678901"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageNotContaining("12345678901");
    }

    // O toString mostra só o valor protegido, nunca o bruto
    @Test
    void givenMaskedValue_whenProtectedValueIsPrinted_thenShowsOnlyTheMask() {
        // given
        FieldProtection protection = protector.protect(FieldPolicy.MASK, "12345678901");

        // when / then
        assertThat(protection).isInstanceOfSatisfying(FieldProtection.Protected.class,
                p -> assertThat(p.value()).hasToString("***8901"));
    }

    // RF-03: o limite do HMAC conta caracteres, inclusive os de fora do BMP, e não unidades UTF-16
    @Test
    void givenHmacPolicy_whenValueWith256SupplementaryCharactersIsProtected_thenProducesACode() {
        // given: 256 caracteres, 512 unidades UTF-16
        String received = "😀".repeat(256);

        // when
        FieldProtection protection = protector.protect(FieldPolicy.HMAC, received);

        // then
        assertThat(protection).isInstanceOfSatisfying(FieldProtection.Protected.class,
                p -> assertThat(p.value().value()).matches("[0-9a-f]{32}"));
    }

    // Argumentos nulos são erro de uso, qualquer que seja o outro argumento
    @ParameterizedTest(name = "{0}")
    @MethodSource("nullArguments")
    void givenNullArgument_whenValueIsProtected_thenThrowsNullPointerException(
            String description, FieldPolicy policy, String received) {
        // given: um argumento nulo

        // when / then
        assertThatThrownBy(() -> protector.protect(policy, received)).isInstanceOf(NullPointerException.class);
    }

    // Sem chave, HMAC é erro de uso antes de qualquer validação do valor
    @ParameterizedTest(name = "\"{0}\"")
    @MethodSource("valuesThatSkipTheCodeCalculation")
    void givenProtectorWithoutKey_whenEmptyOrInvalidHmacValueIsProtected_thenFailsAsWell(String received) {
        // given
        FieldProtector withoutKey = FieldProtector.withoutHmacKey();

        // when / then
        assertThatThrownBy(() -> withoutKey.protect(FieldPolicy.HMAC, received))
                .isInstanceOf(IllegalStateException.class);
    }

    // Valores protegidos iguais são iguais
    @Test
    void givenSameValueAndPolicy_whenProtectedTwice_thenTheProtectedValuesAreEqual() {
        // given / when
        FieldProtection first = protector.protect(FieldPolicy.ALLOW, "abc-123");
        FieldProtection second = protector.protect(FieldPolicy.ALLOW, "abc-123");
        FieldProtection other = protector.protect(FieldPolicy.ALLOW, "abc-124");

        // then
        assertThat(first).isEqualTo(second).hasSameHashCodeAs(second).isNotEqualTo(other);
    }

    static Stream<Arguments> nullArguments() {
        return Stream.of(
                Arguments.of("política nula, valor inválido", null, "a b"),
                Arguments.of("política nula, valor válido", null, "abc"),
                Arguments.of("política nula, valor vazio", null, ""),
                Arguments.of("valor nulo com DROP", FieldPolicy.DROP, null),
                Arguments.of("valor nulo com ALLOW", FieldPolicy.ALLOW, null));
    }

    static Stream<String> valuesThatSkipTheCodeCalculation() {
        return Stream.of("", "   ", "a\tb", "a".repeat(257));
    }

    static Stream<Arguments> emptyValues() {
        return Stream.of(FieldPolicy.ALLOW, FieldPolicy.MASK, FieldPolicy.HMAC).flatMap(policy -> Stream.of(
                Arguments.of(policy, ""),
                Arguments.of(policy, "   ")));
    }

    static Stream<Arguments> invalidValuesForHmac() {
        return Stream.of(
                Arguments.of("257 caracteres", "a".repeat(257), FieldRejectionReason.TOO_LONG),
                Arguments.of("257 caracteres fora do BMP", "😀".repeat(257), FieldRejectionReason.TOO_LONG),
                // Um surrogate sem par viraria "?" nos bytes UTF-8, e "ab\uD800" teria o mesmo código de "ab?".
                Arguments.of("surrogate alto sem par", "ab\uD800", FieldRejectionReason.INVALID_FORMAT),
                Arguments.of("surrogate baixo sem par", "\uDC00ab", FieldRejectionReason.INVALID_FORMAT),
                Arguments.of("CR/LF", "a b\r\nc", FieldRejectionReason.CONTROL_CHARACTER),
                Arguments.of("tabulação", "a b\tc", FieldRejectionReason.CONTROL_CHARACTER));
    }

    static Stream<Arguments> invalidValuesForAllowAndMask() {
        return Stream.of(FieldPolicy.ALLOW, FieldPolicy.MASK).flatMap(policy -> Stream.of(
                Arguments.of(policy, "espaço interno", "abc def", FieldRejectionReason.INVALID_FORMAT),
                Arguments.of(policy, "arroba", "abc@def", FieldRejectionReason.INVALID_FORMAT),
                Arguments.of(policy, "129 caracteres", "a".repeat(129), FieldRejectionReason.TOO_LONG),
                Arguments.of(policy, "CR/LF", "abc\r\ndef", FieldRejectionReason.CONTROL_CHARACTER),
                Arguments.of(policy, "tabulação", "abc\tdef", FieldRejectionReason.CONTROL_CHARACTER)));
    }
}
