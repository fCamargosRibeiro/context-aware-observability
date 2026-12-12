package io.github.fcamargosribeiro.observability.propagation.api;

import io.github.fcamargosribeiro.observability.context.api.ExecutionContext;

import java.net.URI;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Decide quais campos de contexto seguem numa chamada de saída e com qual header (SPEC-004, ADR-0012).
 */
public final class FieldPropagation {

    /** A regra de nome do {@link ExecutionContext} (RF-02 da SPEC-003): outro nome nunca casaria com um campo. */
    private static final Pattern FIELD_NAME = Pattern.compile("[a-z][a-z0-9-]*");

    private final Map<String, String> outboundHeaders;

    private final List<PropagationDestination> destinations;

    private FieldPropagation(Map<String, String> outboundHeaders, List<PropagationDestination> destinations) {
        this.outboundHeaders = outboundHeaders;
        this.destinations = destinations;
    }

    /**
     * @param outboundHeaders o header de saída de cada campo propagado, pelo nome do campo
     * @param destinations    a allowlist de origens
     * @throws NullPointerException     se algum argumento ou header for nulo
     * @throws IllegalArgumentException se um nome de campo sair do kebab-case minúsculo, ou se dois campos usarem o
     *                                  mesmo header de saída, sem distinguir caixa
     */
    public static FieldPropagation of(Map<String, String> outboundHeaders, List<PropagationDestination> destinations) {
        Objects.requireNonNull(outboundHeaders, "outboundHeaders");
        Objects.requireNonNull(destinations, "destinations");
        Map<String, String> fieldByHeader = new HashMap<>();
        outboundHeaders.forEach((field, header) -> {
            Objects.requireNonNull(header, () -> "outbound header of " + field);
            if (!FIELD_NAME.matcher(field).matches()) {
                throw new IllegalArgumentException("field " + field
                        + " must be lowercase kebab-case, starting with a letter (e.g. order-id)");
            }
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
     *
     * @throws NullPointerException se algum argumento for nulo
     */
    public Map<String, String> headersFor(ExecutionContext context, URI target) {
        Objects.requireNonNull(context, "context");
        Objects.requireNonNull(target, "target");
        Map<String, String> headers = new HashMap<>();
        if (destinations.stream().anyMatch(destination -> destination.matches(target))) {
            outboundHeaders.forEach((field, header) -> context.field(field).ifPresent(value -> headers.put(header, value)));
        }
        return Map.copyOf(headers);
    }
}
