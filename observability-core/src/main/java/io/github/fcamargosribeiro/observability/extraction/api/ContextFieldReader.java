package io.github.fcamargosribeiro.observability.extraction.api;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Lê os componentes anotados com {@link ContextField} de um record do body (RF-08 da SPEC-003). Só os componentes do
 * próprio record valem: a leitura não desce em records aninhados, coleções nem mapas. Devolve o texto bruto: validar
 * e aplicar a política é do componente {@code security}.
 */
public final class ContextFieldReader {

    /** Tipos com uma única representação textual (F3.14); {@code enum} também vale, pelo {@code name()}. */
    private static final Set<Class<?>> ACCEPTED_TYPES = Set.of(String.class, int.class, Integer.class, long.class,
            Long.class, BigInteger.class, UUID.class);

    private final Set<String> bodyFields;
    private final Set<String> headerFields;
    private final Set<String> droppedFields;

    /**
     * @param bodyFields    os nomes dos campos declarados sem {@code header}
     * @param headerFields  os nomes dos campos declarados com {@code header}
     * @param droppedFields os nomes dos campos com a política {@code DROP}, de body ou de header: seus componentes não
     *                      são lidos nem informados (RF-04 e RF-09)
     */
    public ContextFieldReader(Set<String> bodyFields, Set<String> headerFields, Set<String> droppedFields) {
        this.bodyFields = Set.copyOf(bodyFields);
        this.headerFields = Set.copyOf(headerFields);
        this.droppedFields = Set.copyOf(droppedFields);
    }

    /**
     * Nenhuma situação falha a leitura: cada componente que não pode ser lido vira um {@link ComponentIssue}.
     */
    public ContextFieldReading read(Record body) {
        List<RecordComponent> annotated = Arrays.stream(body.getClass().getRecordComponents())
                .filter(component -> component.isAnnotationPresent(ContextField.class))
                // Records aninhados ficam fora, mesmo anotados, e sem diagnóstico (RF-08 e CA-05).
                .filter(component -> !component.getType().isRecord())
                // Campos DROP ficam fora antes de qualquer verificação: DROP não gera diagnóstico (RF-04 e RF-09).
                .filter(component -> !droppedFields.contains(fieldOf(component)))
                .toList();
        Map<String, List<String>> componentsPerField = annotated.stream().collect(Collectors.groupingBy(
                ContextFieldReader::fieldOf, Collectors.mapping(RecordComponent::getName, Collectors.toList())));

        Map<String, String> values = new HashMap<>();
        List<ComponentIssue> issues = new ArrayList<>();
        for (RecordComponent component : annotated) {
            String field = fieldOf(component);
            List<String> sameField = componentsPerField.get(field);
            IssueReason issue = issueOf(component, field, sameField.size());
            if (issue == IssueReason.DUPLICATE_NAME) {
                // Uma situação, um motivo: só o primeiro componente do campo o registra, com todos (CA-09).
                if (sameField.getFirst().equals(component.getName())) {
                    issues.add(new ComponentIssue(sameField, issue));
                }
                continue;
            }
            if (issue != null) {
                issues.add(new ComponentIssue(List.of(component.getName()), issue));
                continue;
            }
            Object value;
            try {
                value = valueOf(component, body);
            } catch (IllegalAccessException | InvocationTargetException e) {
                issues.add(new ComponentIssue(List.of(component.getName()), IssueReason.UNREADABLE));
                continue;
            }
            if (value != null) {
                values.put(field, canonicalText(value));
            }
        }
        return new ContextFieldReading(Map.copyOf(values), List.copyOf(issues));
    }

    private IssueReason issueOf(RecordComponent component, String field, int componentsForTheField) {
        if (headerFields.contains(field)) {
            return IssueReason.HEADER_FIELD;
        }
        if (!bodyFields.contains(field)) {
            return IssueReason.UNDECLARED;
        }
        if (componentsForTheField > 1) {
            return IssueReason.DUPLICATE_NAME;
        }
        if (!isAccepted(component.getType())) {
            return IssueReason.UNSUPPORTED_TYPE;
        }
        return null;
    }

    private static String fieldOf(RecordComponent component) {
        return component.getAnnotation(ContextField.class).value();
    }

    private static boolean isAccepted(Class<?> type) {
        return ACCEPTED_TYPES.contains(type) || type.isEnum();
    }

    /**
     * O texto canônico de um tipo aceito (RF-08): o {@code toString} dos números, de {@code String} e de {@code UUID},
     * que têm uma única representação, e o {@code name()} de um {@code enum}.
     */
    private static String canonicalText(Object value) {
        return value instanceof Enum<?> constant ? constant.name() : value.toString();
    }

    /** Records de body costumam ser package-private, como o Jackson aceita: o acessor é aberto antes da leitura. */
    private static Object valueOf(RecordComponent component, Record body)
            throws IllegalAccessException, InvocationTargetException {
        Method accessor = component.getAccessor();
        accessor.trySetAccessible();
        return accessor.invoke(body);
    }
}
