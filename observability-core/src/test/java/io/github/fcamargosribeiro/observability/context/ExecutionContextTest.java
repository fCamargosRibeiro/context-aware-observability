package io.github.fcamargosribeiro.observability.context;

import io.github.fcamargosribeiro.observability.context.api.ContextActivationListener;
import io.github.fcamargosribeiro.observability.context.api.ContextScope;
import io.github.fcamargosribeiro.observability.context.api.ExecutionContext;
import io.github.fcamargosribeiro.observability.security.api.FieldPolicy;
import io.github.fcamargosribeiro.observability.security.api.FieldProtection;
import io.github.fcamargosribeiro.observability.security.api.FieldProtector;
import io.github.fcamargosribeiro.observability.security.api.ProtectedValue;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ExecutionContextTest {

    // CA-19: dentro de um escopo, o ID é retornado
    @Test
    void givenOpenScopeWithCorrelationId_whenCurrentContextIsRead_thenReturnsCorrelationId() {
        // given
        var context = ExecutionContext.empty().withCorrelationId("abc-123");

        // when
        String read;
        try (ContextScope scope = context.open()) {
            read = ExecutionContext.current().correlationId().orElse(null);
        }

        // then
        assertThat(read).isEqualTo("abc-123");
    }

    // CA-17 (seam 2)
    @Test
    void givenOuterScopeA_whenNestedScopeBIsOpenedAndClosed_thenReadsAreABAAndClosingAReturnsToPreviousState() {
        // given
        var a = ExecutionContext.empty().withCorrelationId("A");
        var b = ExecutionContext.empty().withCorrelationId("B");
        var reads = new ArrayList<String>();

        // when
        ContextScope outer = a.open();
        reads.add(currentId());
        try (ContextScope nested = b.open()) {
            reads.add(currentId());
        }
        reads.add(currentId());
        outer.close();

        // then
        assertThat(reads).containsExactly("A", "B", "A");
        assertThat(ExecutionContext.current().correlationId()).isEmpty();
    }

    // CA-18
    @Test
    void givenOpenScope_whenCodeInsideThrows_thenPreviousContextIsRestored() {
        // given
        var a = ExecutionContext.empty().withCorrelationId("A");
        var b = ExecutionContext.empty().withCorrelationId("B");

        // when
        String afterException;
        try (ContextScope outer = a.open()) {
            assertThatThrownBy(() -> {
                try (ContextScope nested = b.open()) {
                    throw new IllegalArgumentException("falha planejada");
                }
            }).isInstanceOf(IllegalArgumentException.class);
            afterException = currentId();
        }

        // then
        assertThat(afterException).isEqualTo("A");
        assertThat(ExecutionContext.current().correlationId()).isEmpty();
    }

    // CA-26: fechar de novo não tem efeito (ADR-0010)
    @Test
    void givenClosedScope_whenClosedAgain_thenCurrentContextDoesNotChange() {
        // given
        ContextScope a = ExecutionContext.empty().withCorrelationId("A").open();
        ContextScope b = ExecutionContext.empty().withCorrelationId("B").open();
        b.close();
        ContextScope d = ExecutionContext.empty().withCorrelationId("D").open();

        // when
        b.close();

        // then
        assertThat(currentId()).isEqualTo("D");
        d.close();
        a.close();
        assertThat(ExecutionContext.current().correlationId()).isEmpty();
    }

    // CA-26: fechar um escopo com internos abertos encerra também os internos (ADR-0010)
    @Test
    void givenNestedScopesABC_whenBIsClosedWithCOpen_thenReturnsToAAndLaterClosingCChangesNothing() {
        // given
        ContextScope a = ExecutionContext.empty().withCorrelationId("A").open();
        ContextScope b = ExecutionContext.empty().withCorrelationId("B").open();
        ContextScope c = ExecutionContext.empty().withCorrelationId("C").open();

        // when
        b.close();
        String afterClosingB = currentId();
        c.close();
        String afterClosingC = currentId();

        // then
        assertThat(afterClosingB).isEqualTo("A");
        assertThat(afterClosingC).isEqualTo("A");
        a.close();
        assertThat(ExecutionContext.current().correlationId()).isEmpty();
    }

    // CA-26: fechar em outra thread lança IllegalStateException sem alterar nenhuma das threads (ADR-0010)
    @Test
    void givenScopeOpenedOnThisThread_whenClosedOnAnotherThread_thenThrowsAndNoThreadContextChanges() throws Exception {
        // given
        ContextScope a = ExecutionContext.empty().withCorrelationId("A").open();
        ContextScope b = ExecutionContext.empty().withCorrelationId("B").open();
        ExecutorService other = Executors.newSingleThreadExecutor();
        try {
            // when
            Future<Throwable> attempt = other.submit(() -> {
                try {
                    b.close();
                    return null;
                } catch (Throwable thrown) {
                    return thrown;
                }
            });
            Throwable thrown = attempt.get(5, TimeUnit.SECONDS);
            String otherThreadContext = other.submit(ExecutionContextTest::currentId).get(5, TimeUnit.SECONDS);

            // then
            assertThat(thrown).isInstanceOf(IllegalStateException.class);
            assertThat(currentId()).isEqualTo("B");
            assertThat(otherThreadContext).isNull();
        } finally {
            other.shutdownNow();
            b.close();
            a.close();
        }
        assertThat(ExecutionContext.current().correlationId()).isEmpty();
    }

    // RF-07 e ADR-0010: o listener do escopo externo acompanha os aninhados e é restaurado mesmo no desempilhamento
    @Test
    void givenListenerOnOuterScope_whenNestedScopeIsLeftOpenAndOuterCloses_thenEveryActivationIsRestoredInReverse() {
        // given
        var events = new ArrayList<String>();
        ContextActivationListener listener = activated -> {
            String id = activated.correlationId().orElseThrow();
            events.add("activate " + id);
            return () -> events.add("restore " + id);
        };
        ContextScope outer = ExecutionContext.empty().withCorrelationId("A").open(listener);
        ExecutionContext.empty().withCorrelationId("B").open();

        // when: o escopo B é esquecido aberto e o externo fecha
        outer.close();

        // then
        assertThat(events).containsExactly("activate A", "activate B", "restore B", "restore A");
        assertThat(ExecutionContext.current().correlationId()).isEmpty();
    }

    // ADR-0010: um listener que falha na ativação não deixa o escopo preso na thread
    @Test
    void givenListenerThatFailsOnActivation_whenNestedScopeIsOpened_thenOpenThrowsAndOuterContextIsIntact() {
        // given
        var events = new ArrayList<String>();
        ContextScope outer = ExecutionContext.empty().withCorrelationId("A").open(recording(events));
        ContextActivationListener failing = activated -> {
            throw new IllegalStateException("falha na ativação");
        };

        // when / then
        assertThatThrownBy(() -> ExecutionContext.empty().withCorrelationId("B").open(failing))
                .hasMessage("falha na ativação");
        assertThat(currentId()).isEqualTo("A");
        assertThat(events).containsExactly("activate A", "activate B", "restore B");

        outer.close();
        assertThat(events).containsExactly("activate A", "activate B", "restore B", "restore A");
        assertThat(ExecutionContext.current().correlationId()).isEmpty();
    }

    // ADR-0010: uma restauração que falha não impede as outras nem deixa o escopo fechado no topo
    @Test
    void givenRestorationThatFails_whenNestedScopeCloses_thenCloseThrowsOtherRestorationsRunAndOuterIsCurrent() {
        // given
        var events = new ArrayList<String>();
        ContextScope outer = ExecutionContext.empty().withCorrelationId("A").open(recording(events));
        ContextScope inner = ExecutionContext.empty().withCorrelationId("B").open(failingRestoration());

        // when / then
        assertThatThrownBy(inner::close).hasMessage("falha na restauração");
        assertThat(events).containsExactly("activate A", "activate B", "restore B");
        assertThat(currentId()).isEqualTo("A");

        outer.close();
        assertThat(events).containsExactly("activate A", "activate B", "restore B", "restore A");
        assertThat(ExecutionContext.current().correlationId()).isEmpty();
    }

    // ADR-0010: no desempilhamento, a falha de um interno não interrompe o fechamento do externo
    @Test
    void givenRestorationThatFailsInNestedScope_whenOuterClosesWithNestedOpen_thenCloseThrowsAndThreadReturnsToPreviousState() {
        // given
        var events = new ArrayList<String>();
        ContextScope outer = ExecutionContext.empty().withCorrelationId("A").open(recording(events));
        ExecutionContext.empty().withCorrelationId("B").open(failingRestoration());

        // when / then
        assertThatThrownBy(outer::close).hasMessage("falha na restauração");
        assertThat(events).containsExactly("activate A", "activate B", "restore B", "restore A");
        assertThat(ExecutionContext.current().correlationId()).isEmpty();

        outer.close();
        assertThat(events).containsExactly("activate A", "activate B", "restore B", "restore A");
    }

    // CA-19: fora de qualquer escopo, nenhum ID é retornado
    @Test
    void givenNoOpenScope_whenCurrentContextIsRead_thenHasNoCorrelationId() {
        // given: nenhuma abertura de escopo nesta thread

        // when
        var current = ExecutionContext.current();

        // then
        assertThat(current.correlationId()).isEmpty();
    }

    private static ContextActivationListener recording(java.util.List<String> events) {
        return activated -> {
            String id = activated.correlationId().orElseThrow();
            events.add("activate " + id);
            return () -> events.add("restore " + id);
        };
    }

    private static ContextActivationListener failingRestoration() {
        return activated -> () -> {
            throw new IllegalStateException("falha na restauração");
        };
    }

    private static String currentId() {
        return ExecutionContext.current().correlationId().orElse(null);
    }

    // CA-18 da SPEC-002: ID inválido definido pela API do core é recusado ao montar o contexto
    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidCorrelationIds")
    void givenInvalidCorrelationId_whenContextIsBuilt_thenItFailsNamingTheReasonWithoutTheValueAndKeepsTheActiveContext(
            String description, String invalidId, String reason) {
        // given
        var a = ExecutionContext.empty().withCorrelationId("A");

        try (ContextScope outer = a.open()) {
            // when / then
            assertThatThrownBy(() -> ExecutionContext.empty().withCorrelationId(invalidId))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining(reason)
                    .message().doesNotContain(invalidId);
            assertThat(currentId()).isEqualTo("A");
        }
    }

    // CA-18 da SPEC-002: vazio ou só espaços; não há valor a procurar na mensagem
    @ParameterizedTest(name = "''{0}''")
    @ValueSource(strings = {"", " "})
    void givenEmptyCorrelationId_whenContextIsBuilt_thenItFailsAsEmptyAndKeepsTheActiveContext(String emptyId) {
        // given
        var a = ExecutionContext.empty().withCorrelationId("A");

        try (ContextScope outer = a.open()) {
            // when / then
            assertThatThrownBy(() -> ExecutionContext.empty().withCorrelationId(emptyId))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("empty");
            assertThat(currentId()).isEqualTo("A");
        }
    }

    static Stream<Arguments> invalidCorrelationIds() {
        return Stream.of(
                Arguments.of("CR/LF", "job-1\r\nforjado", "control character"),
                Arguments.of("tabulação", "job-1\tforjado", "control character"),
                Arguments.of("129 caracteres", "a".repeat(129), "128 characters"),
                Arguments.of("fora do formato", "pedido 123", "format"));
    }

    // CA-18 da SPEC-002: nulo
    @Test
    void givenNullCorrelationId_whenContextIsBuilt_thenItThrowsNullPointerException() {
        // given
        String nullId = null;

        // when / then
        assertThatThrownBy(() -> ExecutionContext.empty().withCorrelationId(nullId))
                .isInstanceOf(NullPointerException.class);
    }

    // CA-18 da SPEC-002: IDs válidos, inclusive no limite de tamanho
    @ParameterizedTest
    @MethodSource("validCorrelationIds")
    void givenValidCorrelationId_whenContextIsBuilt_thenItCarriesTheId(String validId) {
        // given / when
        var context = ExecutionContext.empty().withCorrelationId(validId);

        // then
        assertThat(context.correlationId()).contains(validId);
    }

    static Stream<String> validCorrelationIds() {
        return Stream.of("job-1", "3f2b8c1e-9d4a-4e7b-a1c2-5d6e7f8a9b0c", "aZ0._-".repeat(21) + "ab");
    }

    // CA-04 da SPEC-003: um campo protegido entra no contexto e o Correlation ID é mantido, nos dois sentidos
    @Test
    void givenContextWithCorrelationId_whenProtectedFieldIsAdded_thenFieldIsReadAndCorrelationIdIsKept() {
        // given
        var withId = ExecutionContext.empty().withCorrelationId("A");

        // when
        var withField = withId.withField("end-to-end-id", allowed("E2E-1"));
        var withNewId = withField.withCorrelationId("B");

        // then
        assertThat(withField.field("end-to-end-id")).contains("E2E-1");
        assertThat(withField.correlationId()).contains("A");
        assertThat(withNewId.field("end-to-end-id")).contains("E2E-1");
        assertThat(withNewId.correlationId()).contains("B");
        assertThat(withId.field("end-to-end-id")).isEmpty();
    }

    // CA-04 da SPEC-003: os campos acompanham o escopo ativo, e o externo volta ao fechar, inclusive com exceção
    @ParameterizedTest(name = "exceção dentro do escopo aninhado: {0}")
    @ValueSource(booleans = {false, true})
    void givenOuterScopeWithAField_whenNestedScopeAddsAnotherAndCloses_thenFieldsFollowTheActiveScope(
            boolean failInsideNested) {
        // given
        var outer = ExecutionContext.empty().withCorrelationId("A").withField("channel-id", allowed("mobile"));
        Map<String, String> inside = null;
        Map<String, String> afterNested;

        // when
        try (ContextScope outerScope = outer.open()) {
            try (ContextScope nested = ExecutionContext.current().withField("end-to-end-id", allowed("E2E-1")).open()) {
                inside = ExecutionContext.current().fields();
                if (failInsideNested) {
                    throw new IllegalStateException("falha planejada");
                }
            } catch (IllegalStateException expected) {
                // capturada fora do escopo aninhado, que já fechou
            }
            afterNested = ExecutionContext.current().fields();
        }

        // then
        assertThat(inside).containsExactlyInAnyOrderEntriesOf(
                Map.of("channel-id", "mobile", "end-to-end-id", "E2E-1"));
        assertThat(afterNested).containsExactlyEntriesOf(Map.of("channel-id", "mobile"));
        assertThat(ExecutionContext.current().fields()).isEmpty();
    }

    // CA-04 da SPEC-003: o mapa de campos não pode ser alterado por quem o lê
    @Test
    void givenContextWithAField_whenFieldsMapIsModified_thenItIsRejected() {
        // given
        Map<String, String> fields = ExecutionContext.empty().withField("channel-id", allowed("mobile")).fields();

        // when / then
        assertThatThrownBy(() -> fields.put("channel-id", "forjado"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    // CA-04 da SPEC-003: um nome fora do kebab-case (RF-02) é recusado, sem o nome nem o valor na mensagem
    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {"endToEndId", "1-campo", "end_to_end", "-campo", "campo x", ""})
    void givenNameOutsideKebabCase_whenFieldIsAdded_thenItIsRejectedWithoutTheNameNorTheValue(String name) {
        // given
        var context = ExecutionContext.empty();
        ProtectedValue value = allowed("E2E-SECRETO-1");

        // when / then
        assertThatThrownBy(() -> context.withField(name, value))
                .isInstanceOf(IllegalArgumentException.class)
                .satisfies(thrown -> {
                    assertThat(thrown.getMessage()).doesNotContain("E2E-SECRETO-1");
                    if (!name.isEmpty()) {
                        assertThat(thrown.getMessage()).doesNotContain(name);
                    }
                });
    }

    // Nome nulo na leitura é erro de uso, com o mesmo contrato do withField
    @Test
    void givenNullName_whenFieldIsRead_thenItThrowsNullPointerExceptionNamingTheArgument() {
        // given
        var context = ExecutionContext.empty().withField("channel-id", allowed("mobile"));
        String nullName = null;

        // when / then
        assertThatThrownBy(() -> context.field(nullName))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("name");
    }

    // RF-02: kebab-case minúsculo, começando por letra
    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {"a", "end-to-end-id", "pix-key-2", "channel-id"})
    void givenKebabCaseName_whenFieldIsAdded_thenItIsAccepted(String name) {
        // given / when
        var context = ExecutionContext.empty().withField(name, allowed("valor-1"));

        // then
        assertThat(context.field(name)).contains("valor-1");
    }

    /** Um valor protegido pelo único caminho do `api`: a aplicação de uma política (ADR-0011). */
    private static ProtectedValue allowed(String value) {
        FieldProtection protection = FieldProtector.withoutHmacKey().protect(FieldPolicy.ALLOW, value);
        return ((FieldProtection.Protected) protection).value();
    }
}
