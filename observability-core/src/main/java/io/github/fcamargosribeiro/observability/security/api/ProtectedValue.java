package io.github.fcamargosribeiro.observability.security.api;

/**
 * Um valor de campo que já passou pela política (ADR-0011). Só {@link FieldProtector} o cria.
 */
public final class ProtectedValue {

    private final String value;

    ProtectedValue(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    /** Dois valores protegidos são iguais quando o resultado da política é o mesmo. */
    @Override
    public boolean equals(Object other) {
        return other instanceof ProtectedValue that && value.equals(that.value);
    }

    @Override
    public int hashCode() {
        return value.hashCode();
    }

    /** O valor já protegido; nunca o bruto. */
    @Override
    public String toString() {
        return value;
    }
}
