package io.github.fcamargosribeiro.observability.mdc;

import io.github.fcamargosribeiro.observability.autoconfigure.api.ContextAwareProperties;
import io.github.fcamargosribeiro.observability.context.api.ContextActivationListener;
import io.github.fcamargosribeiro.observability.security.api.FieldPolicy;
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

import java.util.Base64;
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

    /** Chaves que o tracing grava no MDC. */
    private static final List<String> TRACING_MDC_KEYS = List.of("traceId", "spanId");

    private static final String HMAC_KEY = "context-aware.security.hmac.key";

    /** A mesma exigência do core ({@code FieldProtector}), verificada aqui para falhar na inicialização. */
    private static final int HMAC_MIN_KEY_BYTES = 32;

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
     * Recusa a inicialização se o nome de um campo declarado, inclusive {@code DROP}, for também outra chave do MDC:
     * a do Correlation ID, {@code traceId}, {@code spanId} ou um campo de correlação do baggage (F3.12 da SPEC-003).
     * Um valor substituiria o outro nos logs. Compara sem distinguir caixa, como a verificação acima, e roda ao fim
     * da subida mesmo com inicialização preguiçosa.
     */
    @Bean
    SmartInitializingSingleton contextAwareFieldNameCollisionCheck(ContextAwareProperties properties,
                                                                   Environment environment) {
        return () -> {
            String mdcKey = properties.correlation().mdcKey();
            List<String> correlationFields = Binder.get(environment)
                    .bind(CORRELATION_FIELDS, Bindable.listOf(String.class)).orElse(List.of());
            for (String name : properties.fields().keySet()) {
                String fieldProperty = "context-aware.fields." + name;
                if (name.equalsIgnoreCase(mdcKey)) {
                    throw new IllegalStateException(fieldProperty + " must not have the name of "
                            + "context-aware.correlation.mdc-key (" + mdcKey + "): the field would replace the"
                            + " Correlation ID in the logs. Rename the field.");
                }
                TRACING_MDC_KEYS.stream().filter(name::equalsIgnoreCase).findFirst().ifPresent(tracingKey -> {
                    throw new IllegalStateException(fieldProperty + " must not have the name of the tracing MDC key "
                            + tracingKey + ". Rename the field.");
                });
                if (correlationFields.stream().anyMatch(field -> field.strip().equalsIgnoreCase(name))) {
                    throw new IllegalStateException(fieldProperty + " must not be listed in " + CORRELATION_FIELDS
                            + ": the tracer would write the inbound baggage value into the same MDC key. Rename the"
                            + " field or remove it from " + CORRELATION_FIELDS + ".");
                }
            }
        };
    }

    /**
     * Recusa a inicialização se a chave do HMAC for exigida e estiver ausente, ou se estiver presente e não for Base64
     * padrão com pelo menos 32 bytes decodificados (RF-12 e RF-13 da SPEC-003). Uma chave presente é validada mesmo
     * sem campo {@code HMAC}. Uma chave vazia ou só com espaços conta como ausente, e os espaços nas pontas são
     * descartados antes de decodificar. A mensagem nunca traz a chave, e a falha não encadeia a exceção do
     * decodificador.
     */
    @Bean
    SmartInitializingSingleton contextAwareHmacKeyCheck(ContextAwareProperties properties) {
        return () -> {
            // Espaços e quebras de linha nas pontas não fazem parte do Base64 (um segredo gravado com echo sem -n), e
            // uma chave vazia ou só com espaços conta como ausente, como um valor vazio (RF-03).
            String rawKey = properties.security().hmac().key();
            String key = rawKey == null || rawKey.isBlank() ? null : rawKey.strip();
            boolean required = properties.fields().values().stream()
                    .anyMatch(field -> field.policy() == FieldPolicy.HMAC);
            if (key == null) {
                if (required) {
                    throw new IllegalStateException(HMAC_KEY + " is required because a field uses the HMAC policy."
                            + " Generate one with 'openssl rand -base64 32' and provide it through the environment.");
                }
                return;
            }
            byte[] decoded;
            try {
                decoded = Base64.getDecoder().decode(key);
            } catch (IllegalArgumentException notBase64) {
                throw new IllegalStateException(HMAC_KEY + " must be standard Base64");
            }
            if (decoded.length < HMAC_MIN_KEY_BYTES) {
                throw new IllegalStateException(HMAC_KEY + " must have at least " + HMAC_MIN_KEY_BYTES
                        + " bytes once decoded, but has " + decoded.length);
            }
        };
    }

    /**
     * {@code context-aware.enabled} convertido como o binder ({@code true/on/yes/1}, {@code false/off/no/0}), ao
     * contrário de {@code @ConditionalOnBooleanProperty}, que só aceita {@code true}. Repetida nas auto-configurações
     * de {@code autoconfigure}, {@code integration.webmvc} e {@code integration.restclient} porque as fronteiras de
     * componente não permitem compartilhar uma classe interna. Uma mudança nesta regra vale para as quatro cópias.
     */
    static final class StarterEnabled implements Condition {
        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            return Binder.get(context.getEnvironment()).bind("context-aware.enabled", Boolean.class).orElse(true);
        }
    }
}
