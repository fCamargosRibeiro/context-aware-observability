package io.github.fcamargosribeiro.observability.context;

import io.github.fcamargosribeiro.observability.context.api.ContextActivationListener;
import io.github.fcamargosribeiro.observability.context.api.ContextScope;
import io.github.fcamargosribeiro.observability.context.api.ExecutionContext;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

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
}
