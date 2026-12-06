package io.github.fcamargosribeiro.observability.mdc;

import io.github.fcamargosribeiro.observability.context.api.ContextActivationListener;
import io.github.fcamargosribeiro.observability.context.api.ExecutionContext;
import org.slf4j.MDC;

/**
 * Projeta o Correlation ID do contexto ativo na chave própria do MDC e, ao fechar o escopo, restaura o valor que a
 * chave tinha antes, ou a remove se estava ausente. Só altera a chave própria; nunca chama {@code MDC.clear()}
 * (ADR-0001).
 */
final class MdcProjection implements ContextActivationListener {

    static final String KEY = "correlationId";

    @Override
    public Runnable onActivation(ExecutionContext activated) {
        String previous = MDC.get(KEY);
        activated.correlationId().ifPresentOrElse(id -> MDC.put(KEY, id), () -> MDC.remove(KEY));
        return () -> {
            if (previous == null) {
                MDC.remove(KEY);
            } else {
                MDC.put(KEY, previous);
            }
        };
    }
}
