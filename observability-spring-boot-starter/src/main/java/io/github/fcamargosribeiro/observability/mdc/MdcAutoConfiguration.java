package io.github.fcamargosribeiro.observability.mdc;

import io.github.fcamargosribeiro.observability.autoconfigure.api.ContextAwareProperties;
import io.github.fcamargosribeiro.observability.context.api.ContextActivationListener;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.core.type.AnnotatedTypeMetadata;

/**
 * Expõe a projeção no MDC como {@link ContextActivationListener}, um tipo do {@code api} do core, para que as
 * integrações a usem sem depender das classes internas deste componente.
 * Pública apenas porque o Spring exige; não faz parte da API suportada.
 */
@AutoConfiguration
@Conditional(MdcAutoConfiguration.StarterEnabled.class)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableConfigurationProperties(ContextAwareProperties.class)
public class MdcAutoConfiguration {

    /** O nome do bean é o contrato com as integrações, que o injetam por {@code @Qualifier}. */
    @Bean
    ContextActivationListener contextAwareMdcProjection(ContextAwareProperties properties) {
        return new MdcProjection(properties.correlation().mdcKey());
    }

    /**
     * {@code context-aware.enabled} convertido como o binder ({@code true/on/yes/1}, {@code false/off/no/0}), ao
     * contrário de {@code @ConditionalOnBooleanProperty}, que só aceita {@code true}. Repetida nas auto-configurações
     * de {@code integration.webmvc} e {@code integration.restclient} porque as fronteiras de componente não
     * permitem compartilhar uma classe interna. Uma mudança nesta regra vale para as três cópias.
     */
    static final class StarterEnabled implements Condition {
        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            return Binder.get(context.getEnvironment()).bind("context-aware.enabled", Boolean.class).orElse(true);
        }
    }
}
