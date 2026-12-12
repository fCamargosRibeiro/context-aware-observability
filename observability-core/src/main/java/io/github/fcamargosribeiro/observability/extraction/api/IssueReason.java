package io.github.fcamargosribeiro.observability.extraction.api;

/**
 * Por que um componente anotado com {@link ContextField} não foi lido (RF-09 da SPEC-003).
 */
public enum IssueReason {
    /** O tipo do componente não está entre os aceitos (RF-08). */
    UNSUPPORTED_TYPE,
    /** Outro componente do mesmo record aponta para o mesmo campo; o campo é omitido. */
    DUPLICATE_NAME,
    /** O campo é de header: a fonte de cada campo é a configuração (F3.15). */
    HEADER_FIELD,
    /** O campo não está declarado na configuração. */
    UNDECLARED,
    /** O acessor do componente lançou exceção ou não pôde ser chamado; a causa não é informada, pode trazer o valor. */
    UNREADABLE
}
