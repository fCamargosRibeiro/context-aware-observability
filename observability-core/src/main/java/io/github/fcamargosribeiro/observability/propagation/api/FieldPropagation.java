package io.github.fcamargosribeiro.observability.propagation.api;

import io.github.fcamargosribeiro.observability.context.api.ExecutionContext;

import java.net.URI;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Decide quais campos de contexto seguem numa chamada de saída e com qual header (SPEC-004, ADR-0012).
 */
public final class FieldPropagation {

    private final Map<String, String> outboundHeaders;

    private final List<PropagationDestination> destinations;

    private FieldPropagation(Map<String, String> outboundHeaders, List<PropagationDestination> destinations) {
        this.outboundHeaders = outboundHeaders;
        this.destinations = destinations;
    }

    /**
     * @param outboundHeaders o header de saída de cada campo propagado, pelo nome do campo
     * @param destinations    a allowlist de origens
     * @throws IllegalArgumentException se dois campos usarem o mesmo header de saída, sem distinguir caixa
     */
    public static FieldPropagation of(Map<String, String> outboundHeaders, List<PropagationDestination> destinations) {
        Map<String, String> fieldByHeader = new HashMap<>();
        outboundHeaders.forEach((field, header) -> {
            String previous = fieldByHeader.putIfAbsent(header.toLowerCase(Locale.ROOT), field);
            if (previous != null) {
                throw new IllegalArgumentException("fields " + previous + " and " + field
                        + " use the same outbound header (case-insensitive): " + header);
            }
        });
        return new FieldPropagation(Map.copyOf(outboundHeaders), List.copyOf(destinations));
    }

    /**
     * Os headers a gravar numa chamada para {@code target}: o valor protegido de cada campo com header de saída presente
     * no contexto, se a origem do destino está na allowlist.
     */
    public Map<String, String> headersFor(ExecutionContext context, URI target) {
        Map<String, String> headers = new HashMap<>();
        if (destinations.stream().anyMatch(destination -> destination.matches(target))) {
            outboundHeaders.forEach((field, header) -> context.field(field).ifPresent(value -> headers.put(header, value)));
        }
        return Map.copyOf(headers);
    }
}
