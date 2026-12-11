package io.github.fcamargosribeiro.observability.security.api;

/**
 * Resultado da aplicação de uma {@link FieldPolicy} a um valor bruto.
 */
public sealed interface FieldProtection {

    /** O valor passou pela validação, e a política produziu o valor protegido. */
    record Protected(ProtectedValue value) implements FieldProtection {
    }

    /**
     * Não há valor a registrar, e não há o que diagnosticar: a política é {@link FieldPolicy#DROP}, ou o valor é
     * vazio ou só tem espaços.
     */
    record Absent() implements FieldProtection {
    }

    /** O valor foi recusado pela validação. O motivo nunca traz o valor. */
    record Rejected(FieldRejectionReason reason) implements FieldProtection {
    }
}
