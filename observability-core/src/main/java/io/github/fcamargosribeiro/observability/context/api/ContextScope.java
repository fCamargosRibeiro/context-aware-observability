package io.github.fcamargosribeiro.observability.context.api;

/**
 * Intervalo em que um {@link ExecutionContext} está ativo na thread atual.
 * Ao fechar, restaura o contexto que estava ativo antes da abertura.
 */
public interface ContextScope extends AutoCloseable {

    @Override
    void close();
}
