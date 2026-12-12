package io.github.fcamargosribeiro.observability.propagation.api;

/**
 * Por que uma entrada da allowlist de destinos não é uma origem válida (RF-05 e RF-09 da SPEC-004).
 */
public enum DestinationRejectionReason {
    /** A entrada é vazia ou só tem espaços. */
    BLANK,
    /** A entrada não é uma URI válida. */
    MALFORMED,
    /** A entrada não tem esquema. */
    MISSING_SCHEME,
    /** O esquema não é {@code http} nem {@code https}. */
    UNSUPPORTED_SCHEME,
    /** A entrada não tem host. */
    MISSING_HOST,
    /** O host não é reconhecido pelo {@link java.net.URI}, por exemplo por ter {@code _}. */
    UNRECOGNIZED_HOST,
    /** A porta está fora de 1 a 65535. */
    INVALID_PORT,
    /** A entrada tem credenciais ({@code usuário:senha@}). */
    HAS_CREDENTIALS,
    /** A entrada tem caminho além de {@code /}. */
    HAS_PATH,
    /** A entrada tem query. */
    HAS_QUERY,
    /** A entrada tem fragmento. */
    HAS_FRAGMENT
}
