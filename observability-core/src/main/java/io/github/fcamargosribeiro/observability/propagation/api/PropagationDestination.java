package io.github.fcamargosribeiro.observability.propagation.api;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Uma origem da allowlist de destinos dos campos de contexto: esquema, host e porta (RF-05 da SPEC-004).
 * <p>
 * O host é comparado sem distinguir caixa, e a porta padrão do esquema conta como explícita. Não há curinga, resolução
 * de DNS nem outra normalização do host.
 */
public final class PropagationDestination {

    /** Os esquemas aceitos e a porta padrão de cada um: a única fonte para a validação da entrada e para a origem. */
    private static final Map<String, Integer> DEFAULT_PORTS = Map.of("http", 80, "https", 443);

    private static final int MAX_PORT = 65535;

    /** Até 5 dígitos: o suficiente para 65535, sem estourar o {@code int} na conversão. */
    private static final Pattern PORT_DIGITS = Pattern.compile("[0-9]{1,5}");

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
        if (!DEFAULT_PORTS.containsKey(uri.getScheme().toLowerCase(Locale.ROOT))) {
            return Optional.of(DestinationRejectionReason.UNSUPPORTED_SCHEME);
        }
        // Pela autoridade, antes do host: com um host que o URI não reconhece, getRawUserInfo() é nulo, e as credenciais
        // ficariam sem menção no diagnóstico.
        if (uri.getRawAuthority() != null && uri.getRawAuthority().contains("@")) {
            return Optional.of(DestinationRejectionReason.HAS_CREDENTIALS);
        }
        // Pelo texto da autoridade, antes do host: uma porta negativa, não numérica ou grande demais faz o URI desistir do
        // host (getHost() nulo), e a porta vazia vira -1, como a omitida (R8, R9).
        if (uri.getRawAuthority() != null && rawPortOf(uri.getRawAuthority()).filter(port -> !isValidPort(port)).isPresent()) {
            return Optional.of(DestinationRejectionReason.INVALID_PORT);
        }
        if (uri.getHost() == null) {
            return Optional.of(uri.getRawAuthority() == null
                    ? DestinationRejectionReason.MISSING_HOST
                    : DestinationRejectionReason.UNRECOGNIZED_HOST);
        }
        // Um IPv6 com zone ID (%) só identifica a interface na máquina local, não um serviço (R9).
        if (uri.getHost().contains("%")) {
            return Optional.of(DestinationRejectionReason.UNRECOGNIZED_HOST);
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

    /** O texto depois do último {@code :} da autoridade, fora dos colchetes de um IPv6 literal; vazio se não houver. */
    private static Optional<String> rawPortOf(String authority) {
        int colon = authority.lastIndexOf(':');
        if (colon < 0 || colon < authority.lastIndexOf(']')) {
            return Optional.empty();
        }
        return Optional.of(authority.substring(colon + 1));
    }

    private static boolean isValidPort(String port) {
        if (!PORT_DIGITS.matcher(port).matches()) {
            return false;
        }
        int value = Integer.parseInt(port);
        return value >= 1 && value <= MAX_PORT;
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
            Integer defaultPort = DEFAULT_PORTS.get(scheme);
            if (defaultPort == null) {
                return Optional.empty();
            }
            int port = uri.getPort() < 0 ? defaultPort : uri.getPort();
            return Optional.of(new Origin(scheme, uri.getHost().toLowerCase(Locale.ROOT), port));
        }
    }
}
