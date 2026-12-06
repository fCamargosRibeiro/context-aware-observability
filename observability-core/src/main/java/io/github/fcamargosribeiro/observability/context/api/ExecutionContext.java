package io.github.fcamargosribeiro.observability.context.api;

import java.util.Optional;

/**
 * Contexto de execução: os valores que a biblioteca associa à unidade de trabalho em andamento.
 * É imutável e é a fonte de verdade; o MDC é apenas uma projeção dele (ADR-0001).
 */
public final class ExecutionContext {

    private static final ExecutionContext EMPTY = new ExecutionContext(null);

    private final String correlationId;

    private ExecutionContext(String correlationId) {
        this.correlationId = correlationId;
    }

    public static ExecutionContext empty() {
        return EMPTY;
    }

    /**
     * O contexto ativo na thread atual, ou o contexto vazio fora de qualquer escopo.
     */
    public static ExecutionContext current() {
        return ContextStorage.get();
    }

    public ExecutionContext withCorrelationId(String correlationId) {
        return new ExecutionContext(correlationId);
    }

    public Optional<String> correlationId() {
        return Optional.ofNullable(correlationId);
    }

    /**
     * Torna este contexto o ativo na thread atual. Fechar o escopo devolvido restaura o contexto anterior.
     */
    public ContextScope open() {
        return ContextStorage.activate(this);
    }
}
