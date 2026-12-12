package io.github.fcamargosribeiro.observability.propagation.api;

/**
 * Resultado da leitura de uma entrada da allowlist de destinos (RF-05 da SPEC-004).
 */
public sealed interface DestinationParsing {

    /** A entrada é uma origem válida. */
    record Valid(PropagationDestination destination) implements DestinationParsing {
    }

    /** A entrada foi recusada. O motivo nunca traz a entrada, que pode ter credenciais. */
    record Invalid(DestinationRejectionReason reason) implements DestinationParsing {
    }
}
