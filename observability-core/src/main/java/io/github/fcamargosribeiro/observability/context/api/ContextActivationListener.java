package io.github.fcamargosribeiro.observability.context.api;

/**
 * Observa a ativação de contextos de execução numa thread, por exemplo para projetá-los no MDC (ADR-0001).
 * <p>
 * Registrado ao abrir um escopo com {@link ExecutionContext#open(ContextActivationListener)}, vale para esse escopo
 * e para todos os escopos abertos dentro dele na mesma thread.
 */
@FunctionalInterface
public interface ContextActivationListener {

    /**
     * Chamado na thread do escopo, logo depois de {@code activated} se tornar o contexto atual.
     *
     * @return a restauração, executada quando o escopo fecha (inclusive quando ele é encerrado por um escopo externo,
     *         ADR-0010); as restaurações rodam na ordem inversa das ativações
     */
    Runnable onActivation(ExecutionContext activated);
}
