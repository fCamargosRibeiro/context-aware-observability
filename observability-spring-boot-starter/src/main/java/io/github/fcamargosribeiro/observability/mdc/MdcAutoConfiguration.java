package io.github.fcamargosribeiro.observability.mdc;

import io.github.fcamargosribeiro.observability.autoconfigure.api.ContextAwareProperties;
import io.github.fcamargosribeiro.observability.context.api.ContextActivationListener;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.core.env.Environment;
import org.springframework.core.type.AnnotatedTypeMetadata;

import java.util.List;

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

    /** Campos que o Micrometer grava no MDC com o valor recebido no baggage W3C (ADR-0009). */
    private static final String CORRELATION_FIELDS = "management.tracing.baggage.correlation.fields";

    /** O nome do bean é o contrato com as integrações, que o injetam por {@code @Qualifier}. */
    @Bean
    ContextActivationListener contextAwareMdcProjection(ContextAwareProperties properties) {
        return new MdcProjection(properties.correlation().mdcKey(), properties.fields().keySet());
    }

    /**
     * Recusa a inicialização se a chave do MDC também for um campo de correlação do baggage: o Micrometer gravaria
     * nela o valor recebido, que substituiria nos logs o Correlation ID sem passar pela política de confiança
     * (ADR-0005). Vale com a propagação ligada ou desligada. Como {@link SmartInitializingSingleton}, roda ao fim
     * da subida mesmo com inicialização preguiçosa. Lê a lista pelo {@link Binder}, sem classes do Micrometer, e
     * compara sem distinguir caixa e sem os espaços em volta, que um valor indexado no {@code .properties} preserva.
     */
    @Bean
    SmartInitializingSingleton contextAwareMdcKeyCollisionCheck(ContextAwareProperties properties,
                                                                Environment environment) {
        return () -> {
            String mdcKey = properties.correlation().mdcKey();
            List<String> fields = Binder.get(environment).bind(CORRELATION_FIELDS, Bindable.listOf(String.class))
                    .orElse(List.of());
            if (fields.stream().anyMatch(field -> field.strip().equalsIgnoreCase(mdcKey))) {
                throw new IllegalStateException("context-aware.correlation.mdc-key (" + mdcKey
                        + ") must not be listed in " + CORRELATION_FIELDS
                        + ": the tracer would write the inbound baggage value into it, bypassing the trust policy"
                        + " (ADR-0005, ADR-0009). Remove it from " + CORRELATION_FIELDS + ".");
            }
        };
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
