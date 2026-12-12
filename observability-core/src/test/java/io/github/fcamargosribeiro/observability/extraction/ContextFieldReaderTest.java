package io.github.fcamargosribeiro.observability.extraction;

import io.github.fcamargosribeiro.observability.extraction.api.ComponentIssue;
import io.github.fcamargosribeiro.observability.extraction.api.ContextField;
import io.github.fcamargosribeiro.observability.extraction.api.ContextFieldReader;
import io.github.fcamargosribeiro.observability.extraction.api.ContextFieldReading;
import io.github.fcamargosribeiro.observability.extraction.api.IssueReason;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ContextFieldReaderTest {

    private final ContextFieldReader reader = new ContextFieldReader(Set.of("end-to-end-id"), Set.of("channel-id"),
            Set.of());

    record TextBody(@ContextField("end-to-end-id") String endToEndId) {
    }

    // CA-05: texto canônico de String
    @Test
    void givenAnnotatedStringComponent_whenRecordIsRead_thenReturnsItsValueByFieldName() {
        // given
        var body = new TextBody("E2E-1");

        // when
        ContextFieldReading reading = reader.read(body);

        // then
        assertThat(reading.values()).isEqualTo(Map.of("end-to-end-id", "E2E-1"));
        assertThat(reading.issues()).isEmpty();
    }

    /** O {@code toString} difere do {@code name()}: o texto canônico é o {@code name()} (RF-08). */
    enum Channel {
        MOBILE;

        @Override
        public String toString() {
            return "canal móvel";
        }
    }

    record EveryAcceptedType(
            @ContextField("primitive-int") int primitiveInt,
            @ContextField("boxed-int") Integer boxedInt,
            @ContextField("primitive-long") long primitiveLong,
            @ContextField("boxed-long") Long boxedLong,
            @ContextField("big-integer") BigInteger bigInteger,
            @ContextField("uuid") UUID uuid,
            @ContextField("channel") Channel channel,
            @ContextField("missing") String missing) {
    }

    // CA-05: texto canônico de cada tipo aceito; null conta como ausente, sem motivo
    @Test
    void givenEveryAcceptedTypeAndANullComponent_whenRecordIsRead_thenReturnsTheCanonicalTextAndLeavesNullOut() {
        // given
        var everyType = new ContextFieldReader(Set.of("primitive-int", "boxed-int", "primitive-long", "boxed-long",
                "big-integer", "uuid", "channel", "missing"), Set.of(), Set.of());
        var body = new EveryAcceptedType(-7, 42, 9_000_000_000L, -1L, new BigInteger("123456789012345678901234567890"),
                UUID.fromString("0b3c2f9e-6d1a-4c8e-9f2b-7a5d4e3c2b1a"), Channel.MOBILE, null);

        // when
        ContextFieldReading reading = everyType.read(body);

        // then
        assertThat(reading.values()).isEqualTo(Map.of(
                "primitive-int", "-7",
                "boxed-int", "42",
                "primitive-long", "9000000000",
                "boxed-long", "-1",
                "big-integer", "123456789012345678901234567890",
                "uuid", "0b3c2f9e-6d1a-4c8e-9f2b-7a5d4e3c2b1a",
                "channel", "MOBILE"));
        assertThat(reading.issues()).isEmpty();
    }

    record Inner(@ContextField("inner-id") String innerId) {
    }

    record WithIssues(
            @ContextField("amount") BigDecimal amount,
            @ContextField("annotated-record") Inner annotatedRecord,
            Inner nested,
            @ContextField("pix-key") String first,
            @ContextField("pix-key") String second,
            @ContextField("channel-id") String channel,
            @ContextField("not-declared") String notDeclared,
            @ContextField("end-to-end-id") String endToEndId) {
    }

    // CA-05: cada situação é informada com o nome do componente e o motivo, sem valor; o record aninhado, anotado ou
    // não, é ignorado sem motivo (RF-08)
    @Test
    void givenComponentsThatCannotBeRead_whenRecordIsRead_thenReportsEachOneWithItsReasonAndReadsTheRest() {
        // given
        var withIssues = new ContextFieldReader(
                Set.of("amount", "annotated-record", "inner-id", "pix-key", "end-to-end-id"), Set.of("channel-id"),
                Set.of());
        var body = new WithIssues(new BigDecimal("10.50"), new Inner("INNER-1"), new Inner("INNER-2"), "PIX-1", "PIX-2",
                "mobile", "SECRETO-1", "E2E-1");

        // when
        ContextFieldReading reading = withIssues.read(body);

        // then
        assertThat(reading.values()).isEqualTo(Map.of("end-to-end-id", "E2E-1"));
        assertThat(reading.issues()).containsExactlyInAnyOrder(
                new ComponentIssue(List.of("amount"), IssueReason.UNSUPPORTED_TYPE),
                new ComponentIssue(List.of("first", "second"), IssueReason.DUPLICATE_NAME),
                new ComponentIssue(List.of("channel"), IssueReason.HEADER_FIELD),
                new ComponentIssue(List.of("notDeclared"), IssueReason.UNDECLARED));
        assertThat(reading.toString()).doesNotContain("E2E-1", "10.50", "PIX-1", "PIX-2", "mobile", "SECRETO-1", "INNER");
    }

    record WithDroppedFields(
            @ContextField("legacy-id") BigDecimal legacyAmount,
            @ContextField("legacy-id") String legacyCode,
            @ContextField("legacy-channel") String legacyChannel,
            @ContextField("legacy-code") String legacyText,
            @ContextField("end-to-end-id") String endToEndId) {
    }

    // RF-04 e RF-09: componentes de campos DROP, de body ou de header, não são lidos nem informados
    @Test
    void givenComponentsOfDroppedFields_whenRecordIsRead_thenTheyAreLeftOutWithoutIssues() {
        // given
        var withDropped = new ContextFieldReader(Set.of("legacy-id", "legacy-code", "end-to-end-id"),
                Set.of("legacy-channel"), Set.of("legacy-id", "legacy-channel", "legacy-code"));
        var body = new WithDroppedFields(new BigDecimal("10.50"), "LEGACY-1", "mobile", "LEGACY-2", "E2E-1");

        // when
        ContextFieldReading reading = withDropped.read(body);

        // then
        assertThat(reading.values()).isEqualTo(Map.of("end-to-end-id", "E2E-1"));
        assertThat(reading.issues()).isEmpty();
    }

    record WithThrowingAccessor(
            @ContextField("pix-key") String pixKey,
            @ContextField("end-to-end-id") String endToEndId) {

        @Override
        public String pixKey() {
            throw new IllegalStateException("cannot expose " + pixKey);
        }
    }

    // RF-09: um acessor que lança exceção não falha a leitura; o componente é informado sem o valor
    @Test
    void givenComponentWhoseAccessorThrows_whenRecordIsRead_thenReportsItAsUnreadableAndReadsTheRest() {
        // given
        var withThrowing = new ContextFieldReader(Set.of("pix-key", "end-to-end-id"), Set.of(), Set.of());
        var body = new WithThrowingAccessor("PIX-1", "E2E-1");

        // when
        ContextFieldReading reading = withThrowing.read(body);

        // then
        assertThat(reading.values()).isEqualTo(Map.of("end-to-end-id", "E2E-1"));
        assertThat(reading.issues()).containsExactly(new ComponentIssue(List.of("pixKey"), IssueReason.UNREADABLE));
    }
}
