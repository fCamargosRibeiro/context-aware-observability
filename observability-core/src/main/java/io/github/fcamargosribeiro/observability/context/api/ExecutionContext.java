package io.github.fcamargosribeiro.observability.context.api;

import io.github.fcamargosribeiro.observability.correlation.api.CorrelationIdFormat;
import io.github.fcamargosribeiro.observability.correlation.api.CorrelationIdResolution.RejectionReason;
import io.github.fcamargosribeiro.observability.security.api.ProtectedValue;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Contexto de execução: os valores que a biblioteca associa à unidade de trabalho em andamento.
 * É imutável e é a fonte de verdade; o MDC é apenas uma projeção dele (ADR-0001).
 */
public final class ExecutionContext {

    /** RF-02 da SPEC-003: kebab-case minúsculo, começando por letra. */
    private static final Pattern FIELD_NAME = Pattern.compile("[a-z][a-z0-9-]*");

    private static final ExecutionContext EMPTY = new ExecutionContext(null, Map.of());

    private final String correlationId;

    /** Campos de negócio já protegidos pela política (ADR-0011), pelo nome. */
    private final Map<String, String> fields;

    private ExecutionContext(String correlationId, Map<String, String> fields) {
        this.correlationId = correlationId;
        this.fields = fields;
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
        return new ExecutionContext(correlationId, fields);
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
     * Um contexto com o campo acrescentado, ou substituído se já existir, mantendo o Correlation ID e os demais
     * campos. Só aceita um valor que já passou pela política do campo (ADR-0011).
     *
     * @throws NullPointerException     se o nome ou o valor for nulo
     * @throws IllegalArgumentException se o nome sair do kebab-case minúsculo (RF-02 da SPEC-003); a mensagem não
     *                                  traz o nome nem o valor
     */
    public ExecutionContext withField(String name, ProtectedValue value) {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(value, "value");
        if (!FIELD_NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("field name must be lowercase kebab-case, starting with a letter");
        }
        Map<String, String> withField = new HashMap<>(fields);
        withField.put(name, value.value());
        return new ExecutionContext(correlationId, Map.copyOf(withField));
    }

    /** Os campos deste contexto, pelo nome, com os valores já protegidos. O mapa é imutável. */
    public Map<String, String> fields() {
        return fields;
    }

    /**
     * O valor protegido do campo neste contexto, se houver.
     *
     * @throws NullPointerException se o nome for nulo
     */
    public Optional<String> field(String name) {
        Objects.requireNonNull(name, "name");
        return Optional.ofNullable(fields.get(name));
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
