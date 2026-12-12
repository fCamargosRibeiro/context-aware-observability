package io.github.fcamargosribeiro.observability.extraction.api;

import java.util.List;
import java.util.Map;

/**
 * Resultado da leitura de um record: os valores brutos, ainda sem política, e os componentes que não foram lidos.
 *
 * @param values os valores pelo nome do campo, em texto canônico; um componente {@code null} fica fora
 * @param issues os componentes anotados que não foram lidos, com o motivo
 */
public record ContextFieldReading(Map<String, String> values, List<ComponentIssue> issues) {

    /** Só os nomes dos campos lidos: os valores ainda são brutos (RNF-04). */
    @Override
    public String toString() {
        return "ContextFieldReading[fields=" + values.keySet() + ", issues=" + issues + "]";
    }
}
