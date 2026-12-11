package io.github.fcamargosribeiro.observability.security.api;

/**
 * Por que um valor bruto foi recusado antes da política (RF-03 da SPEC-003).
 */
public enum FieldRejectionReason {
    /** O valor tem caractere de controle (inclusive tabulação, CR e LF). */
    CONTROL_CHARACTER,
    /** O valor passa do tamanho máximo da política: 128 caracteres em {@code ALLOW} e {@code MASK}, 256 em {@code HMAC}. */
    TOO_LONG,
    /** Em {@code ALLOW} e {@code MASK}, o valor tem caracteres fora de {@code [A-Za-z0-9._-]}. */
    INVALID_FORMAT
}
