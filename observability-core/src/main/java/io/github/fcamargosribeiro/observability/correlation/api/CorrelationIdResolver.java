package io.github.fcamargosribeiro.observability.correlation.api;

import java.util.List;
import java.util.UUID;

/**
 * Resolve o Correlation ID de uma unidade de trabalho a partir dos valores recebidos no header de correlação.
 * Não conhece HTTP nem MDC.
 * <p>
 * Com a confiança em IDs externos desligada (padrão), os valores recebidos são ignorados e um UUID v4 é gerado.
 */
public final class CorrelationIdResolver {

    /**
     * @param receivedValues todos os valores recebidos no header de correlação (zero, um ou vários)
     * @return o Correlation ID resolvido, em texto canônico minúsculo quando gerado
     */
    public String resolve(List<String> receivedValues) {
        return UUID.randomUUID().toString();
    }
}
