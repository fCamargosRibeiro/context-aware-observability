package io.github.fcamargosribeiro.observability.mdc;

import io.github.fcamargosribeiro.observability.context.api.ContextActivationListener;
import io.github.fcamargosribeiro.observability.context.api.ExecutionContext;
import org.slf4j.MDC;

/**
 * Projeta o Correlation ID do contexto ativo na chave configurada do MDC e, ao fechar o escopo, restaura o valor que a
 * chave tinha antes, ou a remove se estava ausente. Só altera a chave própria; nunca chama {@code MDC.clear()}
 * (ADR-0001).
 */
final class MdcProjection implements ContextActivationListener {

    private final String key;

    MdcProjection(String key) {
        this.key = key;
    }

    @Override
    public Runnable onActivation(ExecutionContext activated) {
        String previous = MDC.get(key);
        activated.correlationId().ifPresentOrElse(id -> MDC.put(key, id), () -> MDC.remove(key));
        return () -> {
            if (previous == null) {
                MDC.remove(key);
            } else {
                MDC.put(key, previous);
            }
        };
    }
}
