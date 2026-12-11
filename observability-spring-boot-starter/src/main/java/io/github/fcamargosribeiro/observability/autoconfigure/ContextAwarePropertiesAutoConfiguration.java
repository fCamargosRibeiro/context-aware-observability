package io.github.fcamargosribeiro.observability.autoconfigure;

import io.github.fcamargosribeiro.observability.security.api.FieldPolicy;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesBinding;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.core.convert.converter.Converter;
import org.springframework.core.type.AnnotatedTypeMetadata;

/**
 * Registra a conversão própria das propriedades {@code context-aware.*} usada no bind.
 * Pública apenas porque o Spring exige; não faz parte da API suportada.
 */
@AutoConfiguration
@Conditional(ContextAwarePropertiesAutoConfiguration.StarterEnabled.class)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class ContextAwarePropertiesAutoConfiguration {

    /** Estático: o binder procura os conversores antes de criar os beans de propriedades. */
    @Bean
    @ConfigurationPropertiesBinding
    static Converter<String, FieldPolicy> contextAwareFieldPolicyConverter() {
        return new FieldPolicyConverter();
    }

    /** Igual à de {@code MdcAutoConfiguration}: {@code context-aware.enabled} convertido como o binder. */
    static final class StarterEnabled implements Condition {
        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            return Binder.get(context.getEnvironment()).bind("context-aware.enabled", Boolean.class).orElse(true);
        }
    }
}
