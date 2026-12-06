package io.github.fcamargosribeiro.observability.context;

import io.github.fcamargosribeiro.observability.context.api.ContextScope;
import io.github.fcamargosribeiro.observability.context.api.ExecutionContext;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ExecutionContextTest {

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

    @Test
    void givenNoOpenScope_whenCurrentContextIsRead_thenHasNoCorrelationId() {
        // given: nenhuma abertura de escopo nesta thread

        // when
        var current = ExecutionContext.current();

        // then
        assertThat(current.correlationId()).isEmpty();
    }
}
