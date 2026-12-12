package io.github.fcamargosribeiro.observability.extraction.api;

import java.util.List;

/**
 * Componentes anotados que não foram lidos, e o motivo. Nunca traz o valor dos componentes.
 *
 * @param components os nomes dos componentes no record, na ordem de declaração: um só, exceto em
 *                   {@link IssueReason#DUPLICATE_NAME}, que reúne todos os que apontam para o mesmo campo
 * @param reason     por que eles não foram lidos
 */
public record ComponentIssue(List<String> components, IssueReason reason) {

    public ComponentIssue {
        components = List.copyOf(components);
    }
}
