package io.github.fcamargosribeiro.observability.integration.restclient;

import io.github.fcamargosribeiro.observability.autoconfigure.api.ContextAwareProperties;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.restclient.RestClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.core.type.AnnotatedTypeMetadata;

/**
 * Instala o interceptor de propagação do Correlation ID em cada {@code RestClient.Builder} auto-configurado pelo
 * Spring Boot. Só vale com o {@link RestClientCustomizer} no classpath, porque o cliente HTTP vem da aplicação.
 * Pública apenas porque o Spring exige; não faz parte da API suportada.
 */
@AutoConfiguration
@Conditional(RestClientCorrelationAutoConfiguration.StarterEnabled.class)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass(RestClientCustomizer.class)
@EnableConfigurationProperties(ContextAwareProperties.class)
public class RestClientCorrelationAutoConfiguration {

    /** O Boot aplica os customizadores uma vez a cada builder, que é de escopo protótipo. */
    @Bean
    RestClientCustomizer contextAwareCorrelationRestClientCustomizer(ContextAwareProperties properties) {
        var interceptor = new CorrelationPropagationInterceptor(properties.correlation().header());
        return builder -> builder.requestInterceptor(interceptor);
    }

    /** Igual à de {@code MdcAutoConfiguration}: {@code context-aware.enabled} convertido como o binder. */
    static final class StarterEnabled implements Condition {
        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            return Binder.get(context.getEnvironment()).bind("context-aware.enabled", Boolean.class).orElse(true);
        }
    }
}
