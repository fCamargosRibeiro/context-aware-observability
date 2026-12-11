package io.github.fcamargosribeiro.observability.mdc;

import io.github.fcamargosribeiro.observability.context.api.ContextActivationListener;
import io.github.fcamargosribeiro.observability.context.api.ExecutionContext;
import org.slf4j.MDC;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Projeta o Correlation ID e os campos declarados do contexto ativo no MDC: grava os presentes e remove os ausentes.
 * Ao fechar o escopo, restaura o valor que cada uma dessas chaves tinha antes, ou a remove se estava ausente. Só
 * altera as chaves próprias (a do Correlation ID e as dos campos declarados); nunca chama {@code MDC.clear()}
 * (ADR-0001, RF-10 da SPEC-003).
 */
final class MdcProjection implements ContextActivationListener {

    private final String correlationKey;

    /** Os nomes dos campos declarados, que são também as chaves no MDC (RF-02 da SPEC-003). */
    private final Set<String> fieldKeys;

    MdcProjection(String correlationKey, Set<String> fieldKeys) {
        this.correlationKey = correlationKey;
        this.fieldKeys = Set.copyOf(fieldKeys);
    }

    @Override
    public Runnable onActivation(ExecutionContext activated) {
        Map<String, String> previous = new HashMap<>();
        project(correlationKey, activated.correlationId(), previous);
        for (String fieldKey : fieldKeys) {
            project(fieldKey, activated.field(fieldKey), previous);
        }
        return () -> previous.forEach(MdcProjection::restore);
    }

    private static void project(String key, Optional<String> value, Map<String, String> previous) {
        previous.put(key, MDC.get(key));
        value.ifPresentOrElse(present -> MDC.put(key, present), () -> MDC.remove(key));
    }

    private static void restore(String key, String previousValue) {
        if (previousValue == null) {
            MDC.remove(key);
        } else {
            MDC.put(key, previousValue);
        }
    }
}
