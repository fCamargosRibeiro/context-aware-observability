package io.github.fcamargosribeiro.observability.security.api;

/**
 * Como um campo de contexto aparece nos logs (ADR-0004 e o acréscimo de 2026-12-10).
 */
public enum FieldPolicy {
    /** O valor como chegou. */
    ALLOW,
    /** {@code ***} seguido dos 4 últimos caracteres, ou só {@code ***} com menos de 8 caracteres. */
    MASK,
    /** Hexadecimal minúsculo dos 16 primeiros bytes do HMAC-SHA256 do valor. */
    HMAC,
    /** O campo não é extraído. */
    DROP
}
