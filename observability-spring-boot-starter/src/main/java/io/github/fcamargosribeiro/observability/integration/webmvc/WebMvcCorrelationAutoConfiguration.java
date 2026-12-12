package io.github.fcamargosribeiro.observability.integration.webmvc;

import io.github.fcamargosribeiro.observability.autoconfigure.api.ContextAwareProperties;
import io.github.fcamargosribeiro.observability.context.api.ContextActivationListener;
import io.github.fcamargosribeiro.observability.correlation.api.CorrelationIdResolver;
import io.github.fcamargosribeiro.observability.integration.webmvc.CorrelationFilter.HeaderField;
import io.github.fcamargosribeiro.observability.security.api.FieldPolicy;
import io.github.fcamargosribeiro.observability.security.api.FieldProtector;
import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.type.AnnotatedTypeMetadata;

import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Registra o filtro de correlação em aplicações web servlet.
 * Pública apenas porque o Spring exige; não faz parte da API suportada.
 */
@AutoConfiguration(afterName = "io.github.fcamargosribeiro.observability.mdc.MdcAutoConfiguration")
@Conditional(WebMvcCorrelationAutoConfiguration.StarterEnabled.class)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableConfigurationProperties(ContextAwareProperties.class)
public class WebMvcCorrelationAutoConfiguration {

    /**
     * Depois da observação HTTP do Micrometer ({@code HIGHEST_PRECEDENCE + 1}) e antes do Spring Security.
     */
    static final int FILTER_ORDER = Ordered.HIGHEST_PRECEDENCE + 2;

    @Bean
    FilterRegistrationBean<CorrelationFilter> contextAwareCorrelationFilter(
            ContextAwareProperties properties,
            // Pelo nome: ContextActivationListener é público, e a aplicação pode declarar os seus.
            @Qualifier("contextAwareMdcProjection") ContextActivationListener projection) {
        var correlation = properties.correlation();
        var filter = new CorrelationFilter(new CorrelationIdResolver(), projection, correlation.header(),
                correlation.returnInResponse(), correlation.trustInbound(), headerFields(properties),
                fieldProtector(properties));
        var registration = new FilterRegistrationBean<>(filter);
        registration.setOrder(FILTER_ORDER);
        // ERROR: o encaminhamento para a página de erro mantém o ID da requisição (CA-25). ASYNC fica fora (feature 5).
        registration.setDispatcherTypes(DispatcherType.REQUEST, DispatcherType.ERROR);
        return registration;
    }

    /**
     * O advice dos campos de body, só com o Spring MVC no classpath: o starter compila contra ele, mas não o exige.
     */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdvice")
    static class BodyFieldsConfiguration {

        @Bean
        ContextFieldBodyAdvice contextAwareBodyFieldAdvice(ContextAwareProperties properties) {
            Map<String, FieldPolicy> bodyFields = properties.fields().entrySet().stream()
                    .filter(field -> field.getValue().header() == null)
                    .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, field -> field.getValue().policy()));
            Set<String> droppedFields = properties.fields().entrySet().stream()
                    .filter(field -> field.getValue().policy() == FieldPolicy.DROP)
                    .map(Map.Entry::getKey)
                    .collect(Collectors.toUnmodifiableSet());
            return new ContextFieldBodyAdvice(bodyFields, headerFields(properties).keySet(), droppedFields,
                    fieldProtector(properties));
        }
    }

    /**
     * O protetor dos campos de header e de body, com a chave do HMAC configurada (RF-07 e RF-13 da SPEC-003). A regra
     * da chave é a de {@link ContextAwareProperties.Hmac#decodedKey()}, a mesma da verificação de inicialização. Não é
     * bean: {@code FieldProtector} é público, e um bean do starter tornaria ambígua a injeção por tipo na aplicação.
     */
    private static FieldProtector fieldProtector(ContextAwareProperties properties) {
        return properties.security().hmac().decodedKey()
                .map(FieldProtector::withHmacKey)
                .orElseGet(FieldProtector::withoutHmacKey);
    }

    /** Os campos declarados com {@code header}; os demais vêm do body. */
    private static Map<String, HeaderField> headerFields(ContextAwareProperties properties) {
        return properties.fields().entrySet().stream()
                .filter(field -> field.getValue().header() != null)
                .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey,
                        field -> new HeaderField(field.getValue().header(), field.getValue().policy())));
    }

    /** Igual à de {@code MdcAutoConfiguration}: {@code context-aware.enabled} convertido como o binder. */
    static final class StarterEnabled implements Condition {
        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            return Binder.get(context.getEnvironment()).bind("context-aware.enabled", Boolean.class).orElse(true);
        }
    }
}
