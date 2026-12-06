package io.github.fcamargosribeiro.observability.autoconfigure.api;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Propriedades {@code context-aware.*}: contrato público de configuração do starter.
 *
 * @param correlation configuração do Correlation ID
 */
@ConfigurationProperties("context-aware")
public record ContextAwareProperties(@DefaultValue Correlation correlation) {

    /**
     * @param returnInResponse devolve o Correlation ID no header de resposta (padrão {@code true})
     * @param trustInbound     preserva um Correlation ID válido recebido; desligado (padrão), o serviço se comporta
     *                         como serviço de borda e sempre gera um ID novo (ADR-0005)
     */
    public record Correlation(
            @DefaultValue("true") boolean returnInResponse,
            @DefaultValue("false") boolean trustInbound) {
    }
}
