package io.github.fcamargosribeiro.observability.autoconfigure;

import io.github.fcamargosribeiro.observability.security.api.FieldPolicy;
import org.springframework.core.convert.converter.Converter;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Converte {@code context-aware.fields.<nome>.policy} sem distinguir caixa, como o Boot faz com enumerações, mas,
 * para um valor desconhecido, a falha lista as políticas aceitas (RF-12 da SPEC-003). A falha de bind do Boot já
 * nomeia a propriedade.
 */
final class FieldPolicyConverter implements Converter<String, FieldPolicy> {

    private static final String ACCEPTED = Arrays.stream(FieldPolicy.values())
            .map(FieldPolicy::name)
            .collect(Collectors.joining(", "));

    @Override
    public FieldPolicy convert(String source) {
        String normalized = source.strip().toUpperCase(Locale.ROOT);
        return Arrays.stream(FieldPolicy.values())
                .filter(policy -> policy.name().equals(normalized))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "unknown field policy; the accepted policies are " + ACCEPTED));
    }
}
