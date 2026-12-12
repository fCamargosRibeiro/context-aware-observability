package io.github.fcamargosribeiro.observability.integration.restclient;

import io.github.fcamargosribeiro.observability.autoconfigure.api.ContextAwareProperties;
import io.github.fcamargosribeiro.observability.propagation.api.DestinationParsing;
import io.github.fcamargosribeiro.observability.propagation.api.FieldPropagation;
import io.github.fcamargosribeiro.observability.propagation.api.PropagationDestination;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.restclient.RestClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.core.env.Environment;
import org.springframework.core.type.AnnotatedTypeMetadata;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Instala o interceptor de propagação do Correlation ID em cada {@code RestClient.Builder} auto-configurado pelo
 * Spring Boot. Só vale com o {@link RestClientCustomizer} no classpath, porque o cliente HTTP vem da aplicação.
 * Pública apenas porque o Spring exige; não faz parte da API suportada.
 */
@AutoConfiguration
@Conditional({RestClientCorrelationAutoConfiguration.StarterEnabled.class,
        RestClientCorrelationAutoConfiguration.PropagationEnabled.class})
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass(RestClientCustomizer.class)
@EnableConfigurationProperties(ContextAwareProperties.class)
public class RestClientCorrelationAutoConfiguration {

    /** Campos de baggage do tracing que não podem repetir o nome do header de correlação (ADR-0009). */
    private static final List<String> BAGGAGE_FIELD_PROPERTIES = List.of(
            "management.tracing.baggage.remote-fields",
            "management.tracing.baggage.correlation.fields");

    /** O Boot aplica os customizadores uma vez a cada builder, que é de escopo protótipo. */
    @Bean
    RestClientCustomizer contextAwareCorrelationRestClientCustomizer(ContextAwareProperties properties) {
        var interceptor = new CorrelationPropagationInterceptor(properties.correlation().header(),
                fieldPropagation(properties));
        return builder -> builder.requestInterceptor(interceptor);
    }

    /**
     * Os campos com {@code outbound-header} e a allowlist de destinos (SPEC-004). As validações de configuração com
     * mensagem própria ficam no bind (ticket 06 da SPEC-004).
     */
    private static FieldPropagation fieldPropagation(ContextAwareProperties properties) {
        Map<String, String> outboundHeaders = new HashMap<>();
        properties.fields().forEach((name, field) -> {
            if (field.outboundHeader() != null) {
                outboundHeaders.put(name, field.outboundHeader());
            }
        });
        List<PropagationDestination> destinations = properties.propagation().fieldDestinations().stream()
                .map(entry -> switch (PropagationDestination.parse(entry)) {
                    case DestinationParsing.Valid valid -> valid.destination();
                    case DestinationParsing.Invalid invalid -> throw new IllegalStateException(
                            "context-aware.propagation.field-destinations has an invalid origin: " + invalid.reason());
                })
                .toList();
        return FieldPropagation.of(outboundHeaders, destinations);
    }

    /**
     * Recusa a inicialização se o header de correlação também for um campo de baggage: o ID teria dois caminhos, e
     * o do baggage não passa pela política de confiança. Como {@link SmartInitializingSingleton}, roda ao fim da
     * subida mesmo com inicialização preguiçosa, sem esperar que algum {@code RestClient.Builder} seja criado.
     */
    @Bean
    SmartInitializingSingleton contextAwareBaggageCollisionCheck(ContextAwareProperties properties,
                                                                 Environment environment) {
        return () -> rejectBaggageFieldNamedAs(properties.correlation().header(), Binder.get(environment));
    }

    /**
     * Lê as listas pelo {@link Binder}, sem depender das classes do Micrometer, e compara sem distinguir caixa e sem
     * os espaços em volta, que um valor indexado no {@code .properties} preserva.
     */
    private static void rejectBaggageFieldNamedAs(String header, Binder binder) {
        for (String property : BAGGAGE_FIELD_PROPERTIES) {
            List<String> fields = binder.bind(property, Bindable.listOf(String.class)).orElse(List.of());
            if (fields.stream().anyMatch(field -> field.strip().equalsIgnoreCase(header))) {
                throw new IllegalStateException("context-aware.correlation.header (" + header
                        + ") must not be listed in " + property
                        + ": the Correlation ID is propagated only by the starter interceptor (ADR-0009)."
                        + " Remove it from " + property + ".");
            }
        }
    }

    /**
     * {@code context-aware.propagation.enabled}, convertido como o binder. Desligada, nem o interceptor nem a
     * verificação de colisão são registrados; a configuração de tracing fica com a aplicação (RF-07).
     */
    static final class PropagationEnabled implements Condition {
        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            return Binder.get(context.getEnvironment()).bind("context-aware.propagation.enabled", Boolean.class)
                    .orElse(true);
        }
    }

    /** Igual à de {@code MdcAutoConfiguration}: {@code context-aware.enabled} convertido como o binder. */
    static final class StarterEnabled implements Condition {
        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            return Binder.get(context.getEnvironment()).bind("context-aware.enabled", Boolean.class).orElse(true);
        }
    }
}
