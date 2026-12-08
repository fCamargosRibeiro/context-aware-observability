package io.github.fcamargosribeiro.observability.context.api;

import io.github.fcamargosribeiro.observability.correlation.api.CorrelationIdFormat;
import io.github.fcamargosribeiro.observability.correlation.api.CorrelationIdResolution.RejectionReason;

import java.util.Objects;
import java.util.Optional;

/**
 * Contexto de execução: os valores que a biblioteca associa à unidade de trabalho em andamento.
 * É imutável e é a fonte de verdade; o MDC é apenas uma projeção dele (ADR-0001).
 */
public final class ExecutionContext {

    private static final ExecutionContext EMPTY = new ExecutionContext(null);

    private final String correlationId;

    private ExecutionContext(String correlationId) {
        this.correlationId = correlationId;
    }

    public static ExecutionContext empty() {
        return EMPTY;
    }

    /**
     * O contexto ativo na thread atual, ou o contexto vazio fora de qualquer escopo.
     */
    public static ExecutionContext current() {
        return ContextStorage.get();
    }

    /**
     * Um contexto com o Correlation ID informado. O ID segue a mesma regra de formato de um ID recebido na entrada
     * (ADR-0005), para que um valor inválido nunca chegue ao MDC nem a um header de saída (RF-10 da SPEC-002).
     *
     * @throws NullPointerException     se o ID for nulo
     * @throws IllegalArgumentException se o ID for vazio, tiver caractere de controle, passar de 128 caracteres ou
     *                                  sair do formato; a mensagem nomeia o motivo sem repetir o valor
     */
    public ExecutionContext withCorrelationId(String correlationId) {
        Objects.requireNonNull(correlationId, "correlationId");
        if (CorrelationIdFormat.isEmpty(correlationId)) {
            throw new IllegalArgumentException("correlationId must not be empty");
        }
        CorrelationIdFormat.violationOf(correlationId).ifPresent(reason -> {
            throw new IllegalArgumentException(messageFor(reason));
        });
        return new ExecutionContext(correlationId);
    }

    private static String messageFor(RejectionReason reason) {
        return switch (reason) {
            case CONTROL_CHARACTER -> "correlationId must not contain a control character";
            case TOO_LONG -> "correlationId must not be longer than 128 characters";
            case INVALID_FORMAT -> "correlationId must match the format [A-Za-z0-9._-]";
            case REPEATED -> throw new IllegalStateException("CorrelationIdFormat never reports " + reason);
        };
    }

    public Optional<String> correlationId() {
        return Optional.ofNullable(correlationId);
    }

    /**
     * Torna este contexto o ativo na thread atual. Fechar o escopo devolvido restaura o contexto anterior.
     */
    public ContextScope open() {
        return ContextStorage.activate(this, null);
    }

    /**
     * Como {@link #open()}, registrando um listener que é avisado desta ativação e de toda ativação de escopo aberto
     * dentro deste, na mesma thread.
     */
    public ContextScope open(ContextActivationListener listener) {
        return ContextStorage.activate(this, Objects.requireNonNull(listener, "listener"));
    }
}
