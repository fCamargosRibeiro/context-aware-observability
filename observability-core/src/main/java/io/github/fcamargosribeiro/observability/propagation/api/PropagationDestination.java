package io.github.fcamargosribeiro.observability.propagation.api;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * Uma origem da allowlist de destinos dos campos de contexto: esquema, host e porta (RF-05 da SPEC-004).
 * <p>
 * O host é comparado sem distinguir caixa, e a porta padrão do esquema conta como explícita. Não há curinga, resolução
 * de DNS nem outra normalização do host.
 */
public final class PropagationDestination {

    private static final int MAX_PORT = 65535;

    private final Origin origin;

    private PropagationDestination(Origin origin) {
        this.origin = origin;
    }

    /**
     * Lê uma entrada da allowlist.
     */
    public static DestinationParsing parse(String entry) {
        Objects.requireNonNull(entry, "entry");
        if (entry.isBlank()) {
            return new DestinationParsing.Invalid(DestinationRejectionReason.BLANK);
        }
        URI uri;
        try {
            uri = new URI(entry);
        } catch (URISyntaxException malformed) {
            return new DestinationParsing.Invalid(DestinationRejectionReason.MALFORMED);
        }
        return rejectionOf(uri)
                .<DestinationParsing>map(DestinationParsing.Invalid::new)
                .orElseGet(() -> new DestinationParsing.Valid(new PropagationDestination(Origin.of(uri).orElseThrow())));
    }

    private static Optional<DestinationRejectionReason> rejectionOf(URI uri) {
        if (uri.getScheme() == null) {
            return Optional.of(DestinationRejectionReason.MISSING_SCHEME);
        }
        if (!uri.getScheme().equalsIgnoreCase("http") && !uri.getScheme().equalsIgnoreCase("https")) {
            return Optional.of(DestinationRejectionReason.UNSUPPORTED_SCHEME);
        }
        // Pela autoridade, antes do host: com um host que o URI não reconhece, getRawUserInfo() é nulo, e as credenciais
        // ficariam sem menção no diagnóstico.
        if (uri.getRawAuthority() != null && uri.getRawAuthority().contains("@")) {
            return Optional.of(DestinationRejectionReason.HAS_CREDENTIALS);
        }
        if (uri.getHost() == null) {
            return Optional.of(uri.getRawAuthority() == null
                    ? DestinationRejectionReason.MISSING_HOST
                    : DestinationRejectionReason.UNRECOGNIZED_HOST);
        }
        // O URI aceita qualquer sequência de dígitos como porta; -1 é a porta omitida (R8).
        if (uri.getPort() == 0 || uri.getPort() > MAX_PORT) {
            return Optional.of(DestinationRejectionReason.INVALID_PORT);
        }
        if (!uri.getRawPath().isEmpty() && !uri.getRawPath().equals("/")) {
            return Optional.of(DestinationRejectionReason.HAS_PATH);
        }
        if (uri.getRawQuery() != null) {
            return Optional.of(DestinationRejectionReason.HAS_QUERY);
        }
        if (uri.getRawFragment() != null) {
            return Optional.of(DestinationRejectionReason.HAS_FRAGMENT);
        }
        return Optional.empty();
    }

    boolean matches(URI target) {
        return Origin.of(target).filter(origin::equals).isPresent();
    }

    /** Esquema e host em minúsculas, e a porta efetiva. */
    private record Origin(String scheme, String host, int port) {

        static Optional<Origin> of(URI uri) {
            if (uri.getScheme() == null || uri.getHost() == null) {
                return Optional.empty();
            }
            String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
            int defaultPort = switch (scheme) {
                case "http" -> 80;
                case "https" -> 443;
                default -> -1;
            };
            if (defaultPort < 0) {
                return Optional.empty();
            }
            int port = uri.getPort() < 0 ? defaultPort : uri.getPort();
            return Optional.of(new Origin(scheme, uri.getHost().toLowerCase(Locale.ROOT), port));
        }
    }
}
